package org.sgaa.common.file;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.springframework.web.multipart.MultipartFile;

/** 读取受限的原文件，按内容识别图片，在任何写入前完成解码和缩图。 */
final class ImageProcessor {
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final int THUMB_EDGE = 480;

    record Image(String name, String mimeType, int width, int height, byte[] original, byte[] thumbnail) {}

    private ImageProcessor() {}

    static Image prepare(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择非空图片");
        }
        checkSize(file.getSize());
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
            throw invalid();
        }

        byte[] bytes;
        try (var input = file.getInputStream()) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        checkSize(bytes.length);
        String mime = "image/" + ("jpg".equals(extension) ? "jpeg" : extension);
        BufferedImage decoded = decode(bytes, mime);
        return new Image(name, mime, decoded.getWidth(), decoded.getHeight(), bytes, thumbnail(decoded));
    }

    private static void checkSize(long size) {
        if (size > MAX_BYTES) {
            throw new BizException(ErrorCode.FILE_TOO_LARGE, "单张图片不能超过 10 MB");
        }
    }

    private static BizException invalid() {
        return BizException.badRequest("图片格式无效或与扩展名不符，请选择 JPEG、PNG、GIF 或 WebP 图片");
    }

    private static BufferedImage decode(byte[] bytes, String mime) {
        // ImageIO 可容忍部分截断，先核对文件结束标记或 RIFF 容器长度。
        if (bytes.length < 12 || !complete(bytes, mime)) {
            throw invalid();
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            // getImageReaders 根据输入流的魔数选择解码器，不依赖客户端的 MIME 和文件名。
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw invalid();
            }
            ImageReader reader = readers.next();
            try {
                if (!mime.equals("image/" + reader.getFormatName().toLowerCase(Locale.ROOT))) {
                    throw invalid();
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
            throw invalid();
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
