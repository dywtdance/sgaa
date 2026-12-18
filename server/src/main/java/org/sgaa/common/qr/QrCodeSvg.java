package org.sgaa.common.qr;

import java.util.Map;

import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.encoder.ByteMatrix;
import com.google.zxing.qrcode.encoder.Encoder;
import com.google.zxing.qrcode.encoder.QRCode;

/**
 * 生成可扫码的二维码 SVG（分享面板，docs/spec/SPEC.md 4.7 节；原型是示意图案，正式版改为真实二维码）。
 *
 * <p>只用 ZXing core 做编码，自己输出 SVG：体积小、任意缩放不糊、不依赖图形库。
 * 同一内容总是生成相同的 SVG（原型 Property 8：分享二维码确定性），可以放心缓存。
 */
public final class QrCodeSvg {

    /** 四周留白的模块数（二维码标准要求至少 4）。 */
    public static final int QUIET_ZONE = 4;
    /** 内容长度上限，避免生成过密、难以扫描的二维码。 */
    public static final int MAX_CONTENT_LENGTH = 512;

    private static final Map<EncodeHintType, Object> HINTS = Map.of(EncodeHintType.CHARACTER_SET, "UTF-8");

    private QrCodeSvg() {
    }

    /**
     * @param content 要编码的内容，通常是页面完整地址
     * @return SVG 文本，viewBox 以模块为单位，显示尺寸由前端 CSS 决定
     * @throws IllegalArgumentException 内容为空或过长
     */
    public static String render(String content) {
        if (content == null || content.isEmpty() || content.length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException("二维码内容为空或过长");
        }
        ByteMatrix matrix;
        try {
            QRCode code = Encoder.encode(content, ErrorCorrectionLevel.M, HINTS);
            matrix = code.getMatrix();
        } catch (WriterException e) {
            throw new IllegalArgumentException("二维码生成失败", e);
        }
        int size = matrix.getWidth() + QUIET_ZONE * 2;
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < matrix.getHeight(); y++) {
            int x = 0;
            while (x < matrix.getWidth()) {
                if (matrix.get(x, y) != 1) {
                    x++;
                    continue;
                }
                int start = x;
                while (x < matrix.getWidth() && matrix.get(x, y) == 1) {
                    x++;
                }
                // 一段连续的深色模块画成一个矩形：M 起点 h 宽度 v 高 1 h 回退 z
                path.append('M').append(start + QUIET_ZONE).append(',').append(y + QUIET_ZONE)
                        .append('h').append(x - start).append("v1h-").append(x - start).append('z');
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + size + " " + size
                + "\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>"
                + "<path fill=\"#000\" d=\"" + path + "\"/></svg>";
    }
}
