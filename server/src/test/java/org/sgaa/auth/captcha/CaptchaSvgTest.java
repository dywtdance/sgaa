package org.sgaa.auth.captcha;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

class CaptchaSvgTest {

    @Test
    void everyAlphabetCharacterHasAGlyph() {
        for (char c : CaptchaCodes.ALPHABET.toCharArray()) {
            assertTrue(CaptchaSvg.GLYPHS.containsKey(c), "缺少字形：" + c);
        }
        assertEquals(CaptchaCodes.ALPHABET.length(), CaptchaSvg.GLYPHS.size());
    }

    @Test
    void glyphPointsStayInsideTheGrid() {
        CaptchaSvg.GLYPHS.forEach((c, strokes) -> {
            for (double[][] stroke : strokes) {
                assertTrue(stroke.length >= 2, "笔画至少两个点：" + c);
                for (double[] p : stroke) {
                    assertTrue(p[0] >= 0 && p[0] <= 10 && p[1] >= 0 && p[1] <= 16, "超出网格：" + c);
                }
            }
        });
    }

    @Test
    void rendersWellFormedSvgWithoutText() throws Exception {
        String svg = CaptchaSvg.render("A7K2", new Random(42));
        Document doc = parse(svg);
        assertEquals("svg", doc.getDocumentElement().getTagName());
        assertEquals("120", doc.getDocumentElement().getAttribute("width"));
        assertFalse(svg.contains("<text"), "不能用 text 元素，否则验证码可直接从源码读出");
        assertFalse(svg.contains("A7K2"));
        assertFalse(svg.contains("script"));
        // 背景 1 个矩形之外：4 条干扰曲线 + 4 个字符
        assertEquals(8, doc.getElementsByTagName("path").getLength());
    }

    @Test
    void sameSeedSameOutputDifferentSeedDifferentOutput() {
        assertEquals(CaptchaSvg.render("H8MN", new Random(7)), CaptchaSvg.render("H8MN", new Random(7)));
        assertNotEquals(CaptchaSvg.render("H8MN", new Random(7)), CaptchaSvg.render("H8MN", new Random(8)));
    }

    @Test
    void rejectsUnsupportedCharacters() {
        assertThrows(IllegalArgumentException.class, () -> CaptchaSvg.render("A0B1", new Random(1)));
    }

    @Test
    void codesUseOnlyTheAlphabet() {
        Random random = new Random(3);
        for (int i = 0; i < 200; i++) {
            String code = CaptchaCodes.random(random, 4);
            assertEquals(4, code.length());
            for (char c : code.toCharArray()) {
                assertTrue(CaptchaCodes.ALPHABET.indexOf(c) >= 0);
            }
        }
    }

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }
}
