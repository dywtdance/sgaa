package org.sgaa.interaction.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class InteractionRulesTest {

    @Test
    void content() {
        assertEquals("内容不能为空", InteractionRules.checkContent(" 　 "));
        assertEquals("内容不能为空", InteractionRules.checkContent(null));
        assertNull(InteractionRules.checkContent("母校的银杏又黄了"));
        assertNull(InteractionRules.checkContent("字".repeat(500)));
        assertEquals("内容不能超过 500 字", InteractionRules.checkContent("字".repeat(501)));
        assertNull(InteractionRules.checkContent("😀".repeat(500)), "表情符号按 1 个字计");
    }
}
