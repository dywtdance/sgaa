package org.sgaa.common.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TextRulesTest {

    @Test
    void trimRemovesFullWidthAndNoBreakSpaces() {
        assertEquals("张三", TextRules.trim("　 张三 \t\n"));
        assertEquals("", TextRules.trim(null));
        assertEquals("a b", TextRules.trim("  a b  "));
    }

    @Test
    void lengthCountsCodePoints() {
        assertEquals(2, TextRules.length("张三"));
        assertEquals(1, TextRules.length("😀"));
        assertEquals(0, TextRules.length(null));
    }

    @Test
    void removeWhitespaceRemovesAllKinds() {
        assertEquals("代开发票", TextRules.removeWhitespace("代 开　发\t票\n"));
    }

    @Test
    void blank() {
        assertTrue(TextRules.isBlank(" 　 "));
        assertTrue(TextRules.isBlank(null));
        assertFalse(TextRules.isBlank(" x "));
    }
}
