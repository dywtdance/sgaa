package org.sgaa.common.file;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.Set;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.springframework.web.multipart.MultipartFile;

/** 读取受限的原文件，按内容识别图片，在任何写入前完成解码和缩图。 */
final class ImageProcessor {
    static final int DEFAULT_MAX_BYTES = 10 * 1024 * 1024;
    static final Set<String> DEFAULT_MIMES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final int THUMB_EDGE = 480;
    private static final float JPEG_QUALITY = 0.90f;

    record Image(String name, String mimeType, int width, int height, byte[] original, byte[] thumbnail) {}

    private ImageProcessor() {}

    static Image prepare(MultipartFile file) throws IOException {
        return prepare(file, DEFAULT_MAX_BYTES, DEFAULT_MIMES);
    }

    static Image prepare(MultipartFile file, int maxBytes, Set<String> allowedMimes) throws IOException {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择非空图片");
        }
        checkSize(file.getSize(), maxBytes);
        String name = file.getOriginalFilename();
        name = name == null ? "" : name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        if (name.length() > 255 || name.lastIndexOf('.') <= 0 || name.chars().anyMatch(Character::isISOControl)) {
            throw BizException.badRequest("请检查图片文件名和扩展名");
        }
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if ("jpeg".equals(extension)) {
            extension = "jpg";
        }
        if (!extension.equals(StoragePaths.imageExtension(file.getContentType()).orElse("")) || extension.isEmpty()) {
            throw invalid(allowedMimes);
        }

        String mime = "image/" + ("jpg".equals(extension) ? "jpeg" : extension);
        if (!allowedMimes.contains(mime)) {
            throw invalid(allowedMimes);
        }

        byte[] bytes;
        try (var input = file.getInputStream()) {
            bytes = input.readNBytes(maxBytes + 1);
        }
        checkSize(bytes.length, maxBytes);
        BufferedImage decoded = decode(bytes, mime, allowedMimes);
        int orientation = ExifMetadata.readOrientation(bytes, mime);
        boolean preserveAlpha = !"image/jpeg".equals(mime);
        BufferedImage oriented = ExifMetadata.applyOrientation(decoded, orientation, preserveAlpha);
        if ("image/webp".equals(mime) && orientation != ExifMetadata.ORIENTATION_NORMAL) {
            // 依赖中只有 WebP 解码器、没有编码器：需要回正的 WebP 改存为无损 PNG，名称后缀与类型同步改为 png，
            // 保证原图、缩略图和入库宽高的方向一致。
            name = name.substring(0, name.lastIndexOf('.')) + ".png";
            return new Image(name, "image/png", oriented.getWidth(), oriented.getHeight(), encodePng(oriented),
                    thumbnail(oriented));
        }
        byte[] cleaned = sanitizeOriginal(bytes, mime, orientation, oriented);
        return new Image(name, mime, oriented.getWidth(), oriented.getHeight(), cleaned, thumbnail(oriented));
    }

    /** 矫正方向后重编码或无损剥离 EXIF/GPS/XMP/IPTC/注释，避免泄露拍摄定位等敏感元数据。 */
    private static byte[] sanitizeOriginal(byte[] bytes, String mime, int orientation, BufferedImage oriented)
            throws IOException {
        return switch (mime) {
            case "image/jpeg" -> orientation != ExifMetadata.ORIENTATION_NORMAL
                    ? encodeJpeg(oriented)
                    : ExifMetadata.stripJpegMetadata(bytes);
            case "image/png" -> orientation != ExifMetadata.ORIENTATION_NORMAL
                    ? encodePng(oriented)
                    : ExifMetadata.stripPngMetadata(bytes);
            // 非 1 方向的 WebP 已在 prepare 中转为 PNG，这里只剩无需回正的情况。
            case "image/webp" -> ExifMetadata.stripWebpMetadata(bytes);
            default -> bytes;
        };
    }

    private static byte[] encodeJpeg(BufferedImage image) throws IOException {
        BufferedImage rgb = image.getType() == BufferedImage.TYPE_INT_RGB ? image : toRgb(image);
        var writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IOException("缺少 JPEG 编码器");
        }
        ImageWriter writer = writers.next();
        var output = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(output)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        return output.toByteArray();
    }

    private static BufferedImage toRgb(BufferedImage source) {
        var rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        var g = rgb.createGraphics();
        try {
            g.drawImage(source, 0, 0, null);
        } finally {
            g.dispose();
        }
        return rgb;
    }

    private static byte[] encodePng(BufferedImage image) throws IOException {
        var output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", output)) {
            throw new IOException("缺少 PNG 编码器");
        }
        return output.toByteArray();
    }

    private static void checkSize(long size, int maxBytes) {
        if (size > maxBytes) {
            int maxMb = Math.max(1, maxBytes / (1024 * 1024));
            throw new BizException(ErrorCode.FILE_TOO_LARGE, "单张图片不能超过 " + maxMb + " MB");
        }
    }

    private static BizException invalid(Set<String> allowedMimes) {
        if (allowedMimes.contains("image/gif")) {
            return BizException.badRequest("图片格式无效或与扩展名不符，请选择 JPEG、PNG、GIF 或 WebP 图片");
        }
        return BizException.badRequest("图片格式无效或与扩展名不符，请选择 JPEG、PNG 或 WebP 图片");
    }

    private static BufferedImage decode(byte[] bytes, String mime, Set<String> allowedMimes) {
        // ImageIO 可容忍部分截断，先核对文件结束标记或 RIFF 容器长度。
        if (bytes.length < 12 || !complete(bytes, mime)) {
            throw invalid(allowedMimes);
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            // getImageReaders 根据输入流的魔数选择解码器，不依赖客户端的 MIME 和文件名。
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw invalid(allowedMimes);
            }
            ImageReader reader = readers.next();
            try {
                if (!mime.equals("image/" + reader.getFormatName().toLowerCase(Locale.ROOT))) {
                    throw invalid(allowedMimes);
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                // 小文件也可能解压出巨幅位图，必须在分配像素缓冲前限制。
                if (width <= 0 || height <= 0 || width > 12000 || height > 12000 || (long) width * height > 16_000_000) {
                    throw BizException.badRequest("图片尺寸过大，请将长边缩至 12000 像素以内且总像素不超过 1600 万");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (BizException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw invalid(allowedMimes);
        }
    }

    private static boolean complete(byte[] bytes, String mime) {
        var buffer = ByteBuffer.wrap(bytes);
        int end = bytes.length;
        return switch (mime) {
            case "image/png" -> buffer.getLong(end - 8) == 0x49454e44ae426082L;
            case "image/jpeg" -> buffer.getShort(end - 2) == (short) 0xffd9;
            case "image/gif" -> bytes[end - 1] == 0x3b;
            case "image/webp" -> buffer.order(ByteOrder.LITTLE_ENDIAN).getInt(4) == end - 8;
            default -> false;
        };
    }

    private static byte[] thumbnail(BufferedImage source) throws IOException {
        double scale = Math.min(1, (double) THUMB_EDGE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        var thumb = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = thumb.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        var output = new ByteArrayOutputStream();
        if (!ImageIO.write(thumb, "png", output)) {
            throw new IOException("缺少 PNG 编码器");
        }
        return output.toByteArray();
    }
}
