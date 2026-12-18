package org.sgaa.common.file;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;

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

    private static void reject(String name, String type, byte[] data) {
        var file = new MockMultipartFile("file", name, type, data);
        assertEquals(ErrorCode.BAD_REQUEST,
                assertThrows(BizException.class, () -> ImageProcessor.prepare(file)).getErrorCode());
    }
}
