package org.sgaa.moderation.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Random;

import org.junit.jupiter.api.Test;

class SensitiveWordMatcherTest {

    private static final List<String> WORDS = List.of("代开发票", "刷单", "加微信返现", "Spam");

    @Test
    void normalize() {
        assertEquals("spam", SensitiveWordMatcher.normalize(" S p　A m "));
        assertEquals("", SensitiveWordMatcher.normalize(null));
    }

    @Test
    void hitsKeepWordListOrderAndDeduplicate() {
        assertEquals(List.of("代开发票", "刷单"), SensitiveWordMatcher.findHits("刷单 代开发票 刷单", WORDS));
        assertEquals(List.of("Spam"), SensitiveWordMatcher.findHits("this is sPaM", WORDS));
        assertEquals(List.of(), SensitiveWordMatcher.findHits("正常留言", WORDS));
        assertEquals(List.of(), SensitiveWordMatcher.findHits("任何内容", List.of(" ", "")), "空词不命中");
        assertEquals(List.of(), SensitiveWordMatcher.findHits("任何内容", null));
    }

    /** 原型 Property 2：敏感词匹配忽略大小写与空白。随机插入各种空白、随机改变英文大小写后仍然命中。 */
    @Test
    void matchingIgnoresCaseAndWhitespaceProperty() {
        String[] spaces = {" ", "\t", "\n", "　", " "};
        Random random = new Random(2L);
        for (int i = 0; i < 1000; i++) {
            String word = WORDS.get(random.nextInt(WORDS.size()));
            StringBuilder disguised = new StringBuilder();
            for (int k = 0; k < word.length(); k++) {
                String ch = String.valueOf(word.charAt(k));
                disguised.append(random.nextBoolean() ? ch.toUpperCase(Locale.ROOT) : ch.toLowerCase(Locale.ROOT));
                if (random.nextInt(3) == 0) {
                    disguised.append(spaces[random.nextInt(spaces.length)]);
                }
            }
            String text = "前缀" + disguised + "后缀";
            assertTrue(SensitiveWordMatcher.findHits(text, WORDS).contains(word), text);
        }
    }
}
