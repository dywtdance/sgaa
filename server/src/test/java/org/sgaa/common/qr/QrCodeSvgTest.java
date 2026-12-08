package org.sgaa.common.qr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class QrCodeSvgTest {

    private static final Pattern VIEW_BOX = Pattern.compile("viewBox=\"0 0 (\\d+) (\\d+)\"");

    @Test
    void rendersSquareSvgWithQuietZone() {
        String svg = QrCodeSvg.render("http://203.0.113.10/articles/12");
        assertTrue(svg.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\""));
        assertTrue(svg.endsWith("</svg>"));
        Matcher m = VIEW_BOX.matcher(svg);
        assertTrue(m.find());
        int size = Integer.parseInt(m.group(1));
        assertEquals(size, Integer.parseInt(m.group(2)));
        // 最小的二维码是 21×21 模块（版本 1），加两侧各 4 个留白
        assertTrue(size >= 21 + 2 * QrCodeSvg.QUIET_ZONE, "size=" + size);
        assertEquals(0, (size - 2 * QrCodeSvg.QUIET_ZONE - 17) % 4, "二维码边长为 17 + 4×版本号");
    }

    /** 原型 Property 8：分享二维码确定性。同一内容总是相同输出，不同内容输出不同。 */
    @Test
    void deterministicProperty() {
        Random random = new Random(8L);
        for (int i = 0; i < 100; i++) {
            String url = "https://sgaa.example/articles/" + random.nextInt(100000) + "?from=share";
            String a = QrCodeSvg.render(url);
            assertEquals(a, QrCodeSvg.render(url));
            assertNotEquals(a, QrCodeSvg.render(url + "x"));
        }
    }

    @Test
    void supportsChineseAndRejectsBadInput() {
        assertTrue(QrCodeSvg.render("https://sgaa.example/活动/返校").contains("<path"));
        assertThrows(IllegalArgumentException.class, () -> QrCodeSvg.render(""));
        assertThrows(IllegalArgumentException.class, () -> QrCodeSvg.render(null));
        assertThrows(IllegalArgumentException.class, () -> QrCodeSvg.render("a".repeat(QrCodeSvg.MAX_CONTENT_LENGTH + 1)));
    }
}
