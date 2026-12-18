package org.sgaa.common.file;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.springframework.mock.web.MockMultipartFile;

class ImageProcessorTest {

    static byte[] picture(String format, int width, int height) throws IOException {
        var output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, output));
        return output.toByteArray();
    }

    @ParameterizedTest
    @CsvSource({"photo.JPG,image/jpeg,300,600,240,480", "photo.jpeg,image/jpeg,24,12,24,12",
            "a.png,image/png,800,400,480,240", "b.gif,image/gif,32,32,32,32", "c.webp,image/webp,4,3,4,3"})
    void checksFormatAndPreservesAspectRatio(String name, String mime, int w, int h, int tw, int th) throws IOException {
        // 4×3 纯色 WebP；JDK 没有 WebP 编码器。
        byte[] original = mime.equals("image/webp") ? Base64.getDecoder().decode("UklGRh4AAABXRUJQVlA4TBEAAAAvA4AAAAdQm872o/+BiOh/AAA=")
                : picture(mime.substring(6), w, h);
        var image = ImageProcessor.prepare(new MockMultipartFile("file", name, mime, original));
        assertArrayEquals(original, image.original());
        assertEquals(mime, image.mimeType());
        assertEquals(w, image.width());
        assertEquals(h, image.height());
        var thumb = ImageIO.read(new ByteArrayInputStream(image.thumbnail()));
        assertEquals(tw, thumb.getWidth());
        assertEquals(th, thumb.getHeight());
    }

    @Test
    void rejectsEmptyMismatchedCorruptAndTruncatedImages() throws IOException {
        byte[] png = picture("png", 12, 8);
        reject("fake.jpg", "image/png", png);
        reject("fake.png", "image/jpeg", png);
        reject("fake.jpg", "image/jpeg", png);
        reject("fake.png", "image/png", "<svg/>".getBytes());
        reject("fake.png", "image/png", Arrays.copyOf(png, png.length - 1));
        reject("fake.png", "image/png", new byte[0]);
        reject("no-extension", "image/png", png);
        reject("fake.svg", "image/svg+xml", png);
        reject("null.png", null, png);
        png[12] = 0; // 保留魔数和结尾，破坏 IHDR。
        reject("broken.png", "image/png", png);
    }

    @Test
    void rejectsExcessiveDimensionsBeforeDecoding() throws IOException {
        reject("wide.png", "image/png", picture("png", 20000, 1));
    }

    @Test
    void enforcesBothDeclaredAndActualByteCount() {
        byte[] bytes = new byte[10 * 1024 * 1024 + 1];
        for (long reported : new long[] {bytes.length, 1}) {
            var file = new MockMultipartFile("file", "large.png", "image/png", bytes) {
                @Override public long getSize() { return reported; }
            };
            assertEquals(ErrorCode.FILE_TOO_LARGE,
                    assertThrows(BizException.class, () -> ImageProcessor.prepare(file)).getErrorCode());
        }
    }

    @Test
    void rotatesPortraitJpegByExifOrientationAndStripsGpsMetadata() throws IOException {
        // 60×30 横向像素，左上角染红色，写入手机竖拍常见 EXIF Orientation=6（顺时针 90°）与敏感 GPS/注释。
        byte[] rawJpeg = cornerMarkedImage("jpeg", 60, 30);
        byte[] tiffLe = buildExifTiff(6, true, "GPSLatitude=31.2304N,121.4737E");
        byte[] withExif = injectJpegSegments(rawJpeg, tiffLe, "CAMERA_SERIAL_SECRET");

        assertEquals(6, ExifMetadata.readOrientation(withExif, "image/jpeg"));
        assertTrue(containsAscii(withExif, "GPSLatitude"));
        assertTrue(containsAscii(withExif, "CAMERA_SERIAL_SECRET"));

        var processed = ImageProcessor.prepare(new MockMultipartFile("file", "portrait.jpg", "image/jpeg", withExif));
        assertEquals(30, processed.width());
        assertEquals(60, processed.height());
        assertEquals(1, ExifMetadata.readOrientation(processed.original(), "image/jpeg"));
        assertFalse(containsAscii(processed.original(), "Exif"));
        assertFalse(containsAscii(processed.original(), "GPSLatitude"));
        assertFalse(containsAscii(processed.original(), "CAMERA_SERIAL_SECRET"));
        assertFalse(containsJpegMarker(processed.original(), 0xE1));
        assertFalse(containsJpegMarker(processed.original(), 0xFE));

        BufferedImage out = ImageIO.read(new ByteArrayInputStream(processed.original()));
        assertEquals(30, out.getWidth());
        assertEquals(60, out.getHeight());
        // 顺时针 90° 后，原左上角红色块旋转到右上角
        assertReddish(out.getRGB(25, 4));
        assertBluish(out.getRGB(4, 4));

        BufferedImage thumb = ImageIO.read(new ByteArrayInputStream(processed.thumbnail()));
        assertEquals(30, thumb.getWidth());
        assertEquals(60, thumb.getHeight());
    }

    @Test
    void handlesBigEndianExifOrientation8AndOrientation3() throws IOException {
        byte[] rawJpeg = cornerMarkedImage("jpeg", 60, 30);

        // Orientation=8（逆时针 90°）：60×30 -> 30×60，原左上角红色转到左下角
        byte[] jpeg8 = injectJpegSegments(rawJpeg, buildExifTiff(8, false, "GPS_TEST_8"), null);
        var p8 = ImageProcessor.prepare(new MockMultipartFile("file", "rot8.jpg", "image/jpeg", jpeg8));
        assertEquals(30, p8.width());
        assertEquals(60, p8.height());
        assertFalse(containsAscii(p8.original(), "GPS_TEST_8"));
        BufferedImage img8 = ImageIO.read(new ByteArrayInputStream(p8.original()));
        assertReddish(img8.getRGB(4, 55));
        assertBluish(img8.getRGB(25, 4));

        // Orientation=3（180°）：尺寸仍为 60×30，原左上角红色转到右下角
        byte[] jpeg3 = injectJpegSegments(rawJpeg, buildExifTiff(3, true, "GPS_TEST_3"), null);
        var p3 = ImageProcessor.prepare(new MockMultipartFile("file", "rot3.jpg", "image/jpeg", jpeg3));
        assertEquals(60, p3.width());
        assertEquals(30, p3.height());
        assertFalse(containsAscii(p3.original(), "GPS_TEST_3"));
        BufferedImage img3 = ImageIO.read(new ByteArrayInputStream(p3.original()));
        assertReddish(img3.getRGB(55, 25));
        assertBluish(img3.getRGB(4, 4));
    }

    @Test
    void stripsSensitiveExifAndCommentsFromUprightJpegWithoutChangingDimensions() throws IOException {
        byte[] rawJpeg = cornerMarkedImage("jpeg", 40, 24);
        byte[] withGps = injectJpegSegments(rawJpeg, buildExifTiff(1, true, "GPSLongitude=116.4074E"), "PRIVATE_NOTE");

        var processed = ImageProcessor.prepare(new MockMultipartFile("file", "gps.jpg", "image/jpeg", withGps));
        assertEquals(40, processed.width());
        assertEquals(24, processed.height());
        assertFalse(containsAscii(processed.original(), "GPSLongitude"));
        assertFalse(containsAscii(processed.original(), "PRIVATE_NOTE"));
        assertFalse(containsJpegMarker(processed.original(), 0xE1));
        assertFalse(containsJpegMarker(processed.original(), 0xFE));

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(processed.original()));
        assertEquals(40, decoded.getWidth());
        assertEquals(24, decoded.getHeight());
        assertReddish(decoded.getRGB(4, 4));
    }

    @Test
    void correctsPngExifOrientationAndStripsTextAndExifChunks() throws IOException {
        byte[] rawPng = cornerMarkedImage("png", 60, 30);
        byte[] tiff = buildExifTiff(6, true, "PNG_GPS_SECRET");
        byte[] withChunks = injectPngChunks(rawPng, tiff, "Location\0GPS_PNG_TEXT");

        assertEquals(6, ExifMetadata.readOrientation(withChunks, "image/png"));
        var processed = ImageProcessor.prepare(new MockMultipartFile("file", "portrait.png", "image/png", withChunks));
        assertEquals(30, processed.width());
        assertEquals(60, processed.height());
        assertFalse(containsAscii(processed.original(), "eXIf"));
        assertFalse(containsAscii(processed.original(), "PNG_GPS_SECRET"));
        assertFalse(containsAscii(processed.original(), "GPS_PNG_TEXT"));

        BufferedImage out = ImageIO.read(new ByteArrayInputStream(processed.original()));
        assertEquals(30, out.getWidth());
        assertEquals(60, out.getHeight());
        assertReddish(out.getRGB(25, 4));

        // 方向为 1 时也应剥离 tEXt 元数据块
        byte[] uprightWithText = injectPngChunks(rawPng, null, "Author\0HIDDEN_META");
        var pUpright = ImageProcessor.prepare(new MockMultipartFile("file", "upright.png", "image/png", uprightWithText));
        assertEquals(60, pUpright.width());
        assertEquals(30, pUpright.height());
        assertFalse(containsAscii(pUpright.original(), "HIDDEN_META"));
        assertNotNull(ImageIO.read(new ByteArrayInputStream(pUpright.original())));
    }

    @Test
    void stripsExifAndXmpChunksFromWebp() throws IOException {
        byte[] baseWebp = Base64.getDecoder().decode("UklGRh4AAABXRUJQVlA4TBEAAAAvA4AAAAdQm872o/+BiOh/AAA=");
        byte[] withMeta = wrapWebpWithMetadata(baseWebp, buildExifTiff(1, true, "WEBP_GPS_SECRET"),
                "<x:xmpmeta>WEBP_XMP_SECRET</x:xmpmeta>".getBytes(StandardCharsets.UTF_8));

        assertTrue(containsAscii(withMeta, "WEBP_GPS_SECRET"));
        assertTrue(containsAscii(withMeta, "WEBP_XMP_SECRET"));

        byte[] stripped = ExifMetadata.stripWebpMetadata(withMeta);
        assertFalse(containsAscii(stripped, "WEBP_GPS_SECRET"));
        assertFalse(containsAscii(stripped, "WEBP_XMP_SECRET"));
        assertFalse(containsAscii(stripped, "EXIF"));
        assertFalse(containsAscii(stripped, "XMP "));
        assertEquals(0, (stripped[20] & 0x0C), "VP8X EXIF/XMP flags should be cleared");
    }

    @Test
    void reencodesRotatedWebpAsPngSoOriginalMatchesThumbnailAndDimensions() throws IOException {
        // 4×3 WebP 带 EXIF Orientation=6：原图、缩略图、入库宽高都应为 3×4，且不再含 EXIF。
        byte[] baseWebp = Base64.getDecoder().decode("UklGRh4AAABXRUJQVlA4TBEAAAAvA4AAAAdQm872o/+BiOh/AAA=");
        byte[] rotated = wrapWebpWithMetadata(baseWebp, buildExifTiff(6, true, "WEBP_ROTATE_GPS"),
                "<x:xmpmeta>WEBP_ROTATE_XMP</x:xmpmeta>".getBytes(StandardCharsets.UTF_8));
        assertEquals(6, ExifMetadata.readOrientation(rotated, "image/webp"));

        var processed = ImageProcessor.prepare(new MockMultipartFile("file", "portrait.webp", "image/webp", rotated));
        assertEquals("image/png", processed.mimeType());
        assertEquals("portrait.png", processed.name());
        assertEquals(3, processed.width());
        assertEquals(4, processed.height());
        assertFalse(containsAscii(processed.original(), "WEBP_ROTATE_GPS"));
        assertFalse(containsAscii(processed.original(), "WEBP_ROTATE_XMP"));

        BufferedImage original = ImageIO.read(new ByteArrayInputStream(processed.original()));
        assertEquals(3, original.getWidth());
        assertEquals(4, original.getHeight());
        BufferedImage thumb = ImageIO.read(new ByteArrayInputStream(processed.thumbnail()));
        assertEquals(3, thumb.getWidth());
        assertEquals(4, thumb.getHeight());

        // 方向为 1 的 WebP 仍保持 WebP，只剥离元数据。
        byte[] upright = wrapWebpWithMetadata(baseWebp, buildExifTiff(1, true, "WEBP_UPRIGHT_GPS"),
                "<x:xmpmeta/>".getBytes(StandardCharsets.UTF_8));
        var kept = ImageProcessor.prepare(new MockMultipartFile("file", "upright.webp", "image/webp", upright));
        assertEquals("image/webp", kept.mimeType());
        assertEquals("upright.webp", kept.name());
        assertFalse(containsAscii(kept.original(), "WEBP_UPRIGHT_GPS"));
    }

    @Test
    void webpChunkLengthNearIntMaxDoesNotOverflowBoundsCheck() {
        // 块长 0x7FFFFFFF：按 int 计算补齐长度会溢出为负数，绕过上界校验后越界读写或死循环。
        ByteBuffer webp = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN);
        webp.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(20).put("WEBP".getBytes(StandardCharsets.US_ASCII));
        webp.put("EXIF".getBytes(StandardCharsets.US_ASCII)).putInt(Integer.MAX_VALUE).putLong(0);
        byte[] bytes = webp.array();

        assertSame(bytes, ExifMetadata.stripWebpMetadata(bytes));
        assertEquals(ExifMetadata.ORIENTATION_NORMAL, ExifMetadata.readOrientation(bytes, "image/webp"));
    }

    private static byte[] cornerMarkedImage(String format, int width, int height) throws IOException {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(new Color(20, 60, 220));
            g.fillRect(0, 0, width, height);
            g.setColor(new Color(230, 30, 30));
            g.fillRect(0, 0, Math.min(16, width / 2), Math.min(16, height / 2));
        } finally {
            g.dispose();
        }
        var out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(img, format, out));
        return out.toByteArray();
    }

    private static byte[] buildExifTiff(int orientation, boolean littleEndian, String sensitivePayload) {
        byte[] secret = sensitivePayload.getBytes(StandardCharsets.US_ASCII);
        ByteBuffer buf = ByteBuffer.allocate(26 + secret.length);
        buf.order(littleEndian ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        buf.put(littleEndian ? new byte[] {'I', 'I'} : new byte[] {'M', 'M'});
        buf.putShort((short) 42);
        buf.putInt(8); // IFD0 offset
        buf.putShort((short) 1); // 1 entry
        buf.putShort((short) 0x0112); // Orientation tag
        buf.putShort((short) 3); // SHORT
        buf.putInt(1); // count
        buf.putShort((short) orientation);
        buf.putShort((short) 0);
        buf.putInt(0); // next IFD
        buf.put(secret);
        return buf.array();
    }

    private static byte[] injectJpegSegments(byte[] jpeg, byte[] tiff, String comment) {
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2); // SOI
        if (tiff != null) {
            int len = 2 + 6 + tiff.length;
            out.write(0xFF);
            out.write(0xE1);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
            out.writeBytes(new byte[] {'E', 'x', 'i', 'f', 0, 0});
            out.writeBytes(tiff);
        }
        if (comment != null) {
            byte[] c = comment.getBytes(StandardCharsets.UTF_8);
            int len = 2 + c.length;
            out.write(0xFF);
            out.write(0xFE);
            out.write((len >> 8) & 0xFF);
            out.write(len & 0xFF);
            out.writeBytes(c);
        }
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static byte[] injectPngChunks(byte[] png, byte[] exifTiff, String textData) {
        // IHDR 位于前 33 字节（8 签名 + 25 IHDR），之后插入 eXIf / tEXt 块
        var out = new ByteArrayOutputStream();
        out.write(png, 0, 33);
        if (exifTiff != null) {
            writePngChunk(out, "eXIf", exifTiff);
        }
        if (textData != null) {
            writePngChunk(out, "tEXt", textData.getBytes(StandardCharsets.ISO_8859_1));
        }
        out.write(png, 33, png.length - 33);
        return out.toByteArray();
    }

    private static void writePngChunk(ByteArrayOutputStream out, String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        ByteBuffer lenBuf = ByteBuffer.allocate(4).putInt(data.length);
        out.writeBytes(lenBuf.array());
        out.writeBytes(typeBytes);
        out.writeBytes(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        ByteBuffer crcBuf = ByteBuffer.allocate(4).putInt((int) crc.getValue());
        out.writeBytes(crcBuf.array());
    }

    private static byte[] wrapWebpWithMetadata(byte[] simpleWebp, byte[] exif, byte[] xmp) {
        var chunks = new ByteArrayOutputStream();
        // VP8X chunk (10 bytes): flags bit 3 (EXIF=0x08) + bit 2 (XMP=0x04), 4x3 canvas
        byte[] vp8x = new byte[] {0x0C, 0, 0, 0, 3, 0, 0, 2, 0, 0};
        writeRiffChunk(chunks, "VP8X", vp8x);
        // Copy existing VP8 chunk from baseWebp (starts at offset 12)
        chunks.write(simpleWebp, 12, simpleWebp.length - 12);
        writeRiffChunk(chunks, "EXIF", exif);
        writeRiffChunk(chunks, "XMP ", xmp);

        byte[] body = chunks.toByteArray();
        ByteBuffer header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        header.putInt(4 + body.length);
        header.put("WEBP".getBytes(StandardCharsets.US_ASCII));

        var out = new ByteArrayOutputStream();
        out.writeBytes(header.array());
        out.writeBytes(body);
        return out.toByteArray();
    }

    private static void writeRiffChunk(ByteArrayOutputStream out, String fourcc, byte[] payload) {
        out.writeBytes(fourcc.getBytes(StandardCharsets.US_ASCII));
        ByteBuffer len = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(payload.length);
        out.writeBytes(len.array());
        out.writeBytes(payload);
        if ((payload.length & 1) == 1) {
            out.write(0);
        }
    }

    private static boolean containsAscii(byte[] data, String needle) {
        return new String(data, StandardCharsets.ISO_8859_1).contains(needle);
    }

    private static boolean containsJpegMarker(byte[] jpeg, int marker) {
        int pos = 2;
        while (pos + 4 <= jpeg.length && (jpeg[pos] & 0xFF) == 0xFF) {
            while (pos < jpeg.length && (jpeg[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= jpeg.length) {
                break;
            }
            int m = jpeg[pos++] & 0xFF;
            if (m == marker) {
                return true;
            }
            if (m == 0xDA || m == 0xD9) {
                break;
            }
            if (pos + 2 > jpeg.length) {
                break;
            }
            int len = ((jpeg[pos] & 0xFF) << 8) | (jpeg[pos + 1] & 0xFF);
            if (len < 2 || pos + len > jpeg.length) {
                break;
            }
            pos += len;
        }
        return false;
    }

    private static void assertReddish(int rgb) {
        Color c = new Color(rgb);
        assertTrue(c.getRed() > 160 && c.getBlue() < 100, "Expected red pixel, got " + c);
    }

    private static void assertBluish(int rgb) {
        Color c = new Color(rgb);
        assertTrue(c.getBlue() > 160 && c.getRed() < 100, "Expected blue pixel, got " + c);
    }

    private static void reject(String name, String type, byte[] data) {
        var file = new MockMultipartFile("file", name, type, data);
        assertEquals(ErrorCode.BAD_REQUEST,
                assertThrows(BizException.class, () -> ImageProcessor.prepare(file)).getErrorCode());
    }
}
