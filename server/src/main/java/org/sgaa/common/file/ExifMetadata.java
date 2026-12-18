package org.sgaa.common.file;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * EXIF 方向读取、像素旋转矫正与敏感元数据（EXIF/GPS/XMP/IPTC/注释）剥离。
 * 仅使用 JDK 标准库，按字节解析 JPEG 段、PNG 块与 WebP RIFF 块，边界严格校验避免畸形数据越界。
 */
final class ExifMetadata {

    static final int ORIENTATION_NORMAL = 1;
    private static final int TAG_ORIENTATION = 0x0112;
    private static final int TYPE_SHORT = 3;

    private ExifMetadata() {
    }

    /** 从原始图片字节中读取 EXIF Orientation（1–8）；缺失或畸形时返回 1（正常方向）。 */
    static int readOrientation(byte[] bytes, String mime) {
        if (bytes == null || bytes.length < 12) {
            return ORIENTATION_NORMAL;
        }
        return switch (mime) {
            case "image/jpeg" -> readJpegOrientation(bytes);
            case "image/png" -> readPngOrientation(bytes);
            case "image/webp" -> readWebpOrientation(bytes);
            default -> ORIENTATION_NORMAL;
        };
    }

    /** 按 EXIF Orientation（1–8）矫正像素方向；1 或超出范围时原样返回。 */
    static BufferedImage applyOrientation(BufferedImage source, int orientation, boolean preserveAlpha) {
        if (orientation < 2 || orientation > 8) {
            return source;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        boolean swap = orientation >= 5;
        int outW = swap ? h : w;
        int outH = swap ? w : h;

        AffineTransform tx = new AffineTransform();
        switch (orientation) {
            case 2 -> { // 水平翻转
                tx.translate(w, 0);
                tx.scale(-1, 1);
            }
            case 3 -> { // 旋转 180°
                tx.translate(w, h);
                tx.rotate(Math.PI);
            }
            case 4 -> { // 垂直翻转
                tx.translate(0, h);
                tx.scale(1, -1);
            }
            case 5 -> { // 顺时针 90° + 水平翻转（转置）
                tx.rotate(Math.PI / 2);
                tx.scale(1, -1);
            }
            case 6 -> { // 顺时针 90°（手机常见竖拍）
                tx.translate(h, 0);
                tx.rotate(Math.PI / 2);
            }
            case 7 -> { // 顺时针 270° + 水平翻转
                tx.translate(h, w);
                tx.rotate(-Math.PI / 2);
                tx.scale(1, -1);
            }
            case 8 -> { // 顺时针 270°（逆时针 90°）
                tx.translate(0, w);
                tx.rotate(-Math.PI / 2);
            }
            default -> {
                return source;
            }
        }

        int type = preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage out = new BufferedImage(outW, outH, type);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source, tx, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /**
     * 无损剥离 JPEG 的 EXIF/XMP(APP1)、IPTC(APP13)、APP12 与注释(COM)段；
     * 若原图不包含这些元数据段，直接返回原数组（不改变字节）。
     */
    static byte[] stripJpegMetadata(byte[] bytes) {
        if (bytes.length < 4 || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8) {
            return bytes;
        }
        boolean stripped = false;
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        out.write(0xFF);
        out.write(0xD8);

        int pos = 2;
        while (pos < bytes.length) {
            if ((bytes[pos] & 0xFF) != 0xFF) {
                return bytes; // 非预期结构，保守返回
            }
            while (pos < bytes.length && (bytes[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= bytes.length) {
                break;
            }
            int marker = bytes[pos++] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                // SOS 之后是压缩图像数据直到 EOI，整段原样复制
                out.write(0xFF);
                out.write(marker);
                out.write(bytes, pos, bytes.length - pos);
                return stripped ? out.toByteArray() : bytes;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD8)) {
                out.write(0xFF);
                out.write(marker);
                continue;
            }
            if (pos + 2 > bytes.length) {
                return bytes;
            }
            int segLen = u16BE(bytes, pos);
            if (segLen < 2 || pos + segLen > bytes.length) {
                return bytes;
            }
            if (isSensitiveJpegMarker(marker)) {
                stripped = true;
            } else {
                out.write(0xFF);
                out.write(marker);
                out.write(bytes, pos, segLen);
            }
            pos += segLen;
        }
        return stripped ? out.toByteArray() : bytes;
    }

    /** 无损剥离 PNG 的 eXIf、tEXt、iTXt、zTXt 元数据块；不含这些块时返回原数组。 */
    static byte[] stripPngMetadata(byte[] bytes) {
        if (bytes.length < 16) {
            return bytes;
        }
        boolean stripped = false;
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        out.write(bytes, 0, 8); // PNG 签名

        int pos = 8;
        while (pos + 12 <= bytes.length) {
            int len = i32BE(bytes, pos);
            if (len < 0 || (long) pos + 12L + len > bytes.length) {
                return bytes;
            }
            String type = ascii4(bytes, pos + 4);
            int total = 12 + len;
            if ("eXIf".equals(type) || "tEXt".equals(type) || "iTXt".equals(type) || "zTXt".equals(type)) {
                stripped = true;
            } else {
                out.write(bytes, pos, total);
            }
            pos += total;
            if ("IEND".equals(type)) {
                break;
            }
        }
        return stripped ? out.toByteArray() : bytes;
    }

    /** 剥离 WebP 容器中的 EXIF 与 XMP 块并更新 RIFF 长度和 VP8X 标志位；不含时返回原数组。 */
    static byte[] stripWebpMetadata(byte[] bytes) {
        if (bytes.length < 12 || !"RIFF".equals(ascii4(bytes, 0)) || !"WEBP".equals(ascii4(bytes, 8))) {
            return bytes;
        }
        boolean stripped = false;
        ByteArrayOutputStream body = new ByteArrayOutputStream(bytes.length);
        int pos = 12;
        int vp8xFlagsOffset = -1;

        while (pos + 8 <= bytes.length) {
            String fourCC = ascii4(bytes, pos);
            int chunkLen = i32LE(bytes, pos + 4);
            if (chunkLen < 0) {
                return bytes;
            }
            // 用 long 计算补齐长度：chunkLen 为 Integer.MAX_VALUE 时 int 相加会溢出成负数，绕过上界校验。
            long paddedLong = (long) chunkLen + (chunkLen & 1);
            if (pos + 8L + paddedLong > bytes.length) {
                return bytes;
            }
            int paddedLen = (int) paddedLong;
            if ("EXIF".equals(fourCC) || "XMP ".equals(fourCC)) {
                stripped = true;
            } else {
                if ("VP8X".equals(fourCC) && chunkLen >= 10) {
                    vp8xFlagsOffset = body.size() + 8;
                }
                body.write(bytes, pos, 8 + paddedLen);
            }
            pos += 8 + paddedLen;
        }
        if (!stripped) {
            return bytes;
        }
        byte[] chunks = body.toByteArray();
        if (vp8xFlagsOffset >= 0 && vp8xFlagsOffset < chunks.length) {
            // 清除 VP8X 中的 EXIF(0x08) 与 XMP(0x04) 标志位
            chunks[vp8xFlagsOffset] = (byte) (chunks[vp8xFlagsOffset] & ~0x0C);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(12 + chunks.length);
        try {
            out.write(bytes, 0, 4); // RIFF
            ByteBuffer sizeBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(4 + chunks.length);
            out.write(sizeBuf.array());
            out.write(bytes, 8, 4); // WEBP
            out.write(chunks);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    private static boolean isSensitiveJpegMarker(int marker) {
        return marker == 0xE1 // APP1: EXIF / GPS / XMP
                || marker == 0xEC // APP12: Picture Info / Ducky
                || marker == 0xED // APP13: Photoshop / IPTC
                || marker == 0xFE; // COM: 文本注释
    }

    private static int readJpegOrientation(byte[] bytes) {
        if ((bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8) {
            return ORIENTATION_NORMAL;
        }
        int pos = 2;
        while (pos < bytes.length) {
            if ((bytes[pos] & 0xFF) != 0xFF) {
                return ORIENTATION_NORMAL;
            }
            while (pos < bytes.length && (bytes[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= bytes.length) {
                return ORIENTATION_NORMAL;
            }
            int marker = bytes[pos++] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                return ORIENTATION_NORMAL;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD8)) {
                continue;
            }
            if (pos + 2 > bytes.length) {
                return ORIENTATION_NORMAL;
            }
            int segLen = u16BE(bytes, pos);
            if (segLen < 2 || pos + segLen > bytes.length) {
                return ORIENTATION_NORMAL;
            }
            int payloadStart = pos + 2;
            int payloadLen = segLen - 2;
            if (marker == 0xE1 && payloadLen >= 14
                    && bytes[payloadStart] == 'E' && bytes[payloadStart + 1] == 'x'
                    && bytes[payloadStart + 2] == 'i' && bytes[payloadStart + 3] == 'f'
                    && bytes[payloadStart + 4] == 0 && bytes[payloadStart + 5] == 0) {
                return parseTiffOrientation(bytes, payloadStart + 6, payloadLen - 6);
            }
            pos += segLen;
        }
        return ORIENTATION_NORMAL;
    }

    private static int readPngOrientation(byte[] bytes) {
        int pos = 8;
        while (pos + 12 <= bytes.length) {
            int len = i32BE(bytes, pos);
            if (len < 0 || (long) pos + 12L + len > bytes.length) {
                return ORIENTATION_NORMAL;
            }
            String type = ascii4(bytes, pos + 4);
            if ("eXIf".equals(type)) {
                return parseTiffOrientation(bytes, pos + 8, len);
            }
            pos += 12 + len;
            if ("IEND".equals(type)) {
                break;
            }
        }
        return ORIENTATION_NORMAL;
    }

    private static int readWebpOrientation(byte[] bytes) {
        if (!"RIFF".equals(ascii4(bytes, 0)) || !"WEBP".equals(ascii4(bytes, 8))) {
            return ORIENTATION_NORMAL;
        }
        int pos = 12;
        while (pos + 8 <= bytes.length) {
            String fourCC = ascii4(bytes, pos);
            int len = i32LE(bytes, pos + 4);
            if (len < 0) {
                return ORIENTATION_NORMAL;
            }
            long paddedLong = (long) len + (len & 1);
            if (pos + 8L + paddedLong > bytes.length) {
                return ORIENTATION_NORMAL;
            }
            int padded = (int) paddedLong;
            if ("EXIF".equals(fourCC)) {
                int start = pos + 8;
                int avail = len;
                if (avail >= 6 && bytes[start] == 'E' && bytes[start + 1] == 'x'
                        && bytes[start + 2] == 'i' && bytes[start + 3] == 'f'
                        && bytes[start + 4] == 0 && bytes[start + 5] == 0) {
                    start += 6;
                    avail -= 6;
                }
                return parseTiffOrientation(bytes, start, avail);
            }
            pos += 8 + padded;
        }
        return ORIENTATION_NORMAL;
    }

    private static int parseTiffOrientation(byte[] bytes, int tiffStart, int length) {
        if (length < 8 || tiffStart + length > bytes.length) {
            return ORIENTATION_NORMAL;
        }
        boolean littleEndian;
        if (bytes[tiffStart] == 'I' && bytes[tiffStart + 1] == 'I') {
            littleEndian = true;
        } else if (bytes[tiffStart] == 'M' && bytes[tiffStart + 1] == 'M') {
            littleEndian = false;
        } else {
            return ORIENTATION_NORMAL;
        }
        if (u16(bytes, tiffStart + 2, littleEndian) != 0x002A) {
            return ORIENTATION_NORMAL;
        }
        long ifdOffset = u32(bytes, tiffStart + 4, littleEndian);
        if (ifdOffset < 8 || ifdOffset + 2 > length) {
            return ORIENTATION_NORMAL;
        }
        int ifdPos = (int) (tiffStart + ifdOffset);
        int entries = u16(bytes, ifdPos, littleEndian);
        int entryPos = ifdPos + 2;
        int limit = tiffStart + length;
        for (int i = 0; i < entries && entryPos + 12 <= limit; i++, entryPos += 12) {
            int tag = u16(bytes, entryPos, littleEndian);
            if (tag == TAG_ORIENTATION) {
                int type = u16(bytes, entryPos + 2, littleEndian);
                long count = u32(bytes, entryPos + 4, littleEndian);
                if (type == TYPE_SHORT && count >= 1) {
                    int value = u16(bytes, entryPos + 8, littleEndian);
                    return value >= 1 && value <= 8 ? value : ORIENTATION_NORMAL;
                }
            }
        }
        return ORIENTATION_NORMAL;
    }

    private static int u16BE(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static int u16(byte[] b, int off, boolean le) {
        return le ? ((b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8)) : u16BE(b, off);
    }

    private static long u32(byte[] b, int off, boolean le) {
        int v = le ? i32LE(b, off) : i32BE(b, off);
        return Integer.toUnsignedLong(v);
    }

    private static int i32BE(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    private static int i32LE(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16) | ((b[off + 3] & 0xFF) << 24);
    }

    private static String ascii4(byte[] b, int off) {
        return new String(new char[] {
            (char) (b[off] & 0xFF), (char) (b[off + 1] & 0xFF),
            (char) (b[off + 2] & 0xFF), (char) (b[off + 3] & 0xFF)
        });
    }
}
