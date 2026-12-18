package org.sgaa.article.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ArticleViewRulesTest {

    private static final String VISITOR = "3f2b8c1d-4e5f-4a6b-9c7d-8e9f0a1b2c3d";

    @Test
    void memberIdWinsOverVisitorIdAndIp() {
        assertEquals("m:12", ArticleViewRules.readerKey(12L, VISITOR, "10.0.0.1"));
        assertEquals("v:" + VISITOR, ArticleViewRules.readerKey(null, VISITOR, "10.0.0.1"));
        assertEquals("ip:10.0.0.1", ArticleViewRules.readerKey(null, null, "10.0.0.1"));
        assertEquals("ip:10.0.0.1", ArticleViewRules.readerKey(null, "短", "10.0.0.1"), "非法访问标识退回按 IP");
        assertEquals("ip:", ArticleViewRules.readerKey(null, null, null));
    }

    @Test
    void visitorIdFormat() {
        assertTrue(ArticleViewRules.isValidVisitorId(VISITOR));
        assertTrue(ArticleViewRules.isValidVisitorId("a".repeat(16)));
        assertTrue(ArticleViewRules.isValidVisitorId("A_b-".repeat(16)));
        assertFalse(ArticleViewRules.isValidVisitorId("a".repeat(15)));
        assertFalse(ArticleViewRules.isValidVisitorId("a".repeat(65)));
        assertFalse(ArticleViewRules.isValidVisitorId("abc:def/ghij+klmnop"));
        assertFalse(ArticleViewRules.isValidVisitorId("sgaa:article:view:1:x"));
        assertFalse(ArticleViewRules.isValidVisitorId(null));
    }

    @Test
    void onlyNonMembersAreIpLimited() {
        assertFalse(ArticleViewRules.needsIpLimit("m:3"));
        assertTrue(ArticleViewRules.needsIpLimit("v:" + VISITOR));
        assertTrue(ArticleViewRules.needsIpLimit("ip:10.0.0.1"));
        assertTrue(ArticleViewRules.withinIpLimit(ArticleViewRules.IP_LIMIT));
        assertFalse(ArticleViewRules.withinIpLimit(ArticleViewRules.IP_LIMIT + 1L));
    }

    @Test
    void keysHashTheReaderAndSeparateArticles() {
        String key = ArticleViewRules.dedupeKey(7, "ip:10.0.0.1");
        assertTrue(key.startsWith("sgaa:article:view:7:"));
        assertFalse(key.contains("10.0.0.1"), "键里不放原始 IP");
        assertEquals(key, ArticleViewRules.dedupeKey(7, "ip:10.0.0.1"), "同一读者同一篇文章键相同");
        assertNotEquals(key, ArticleViewRules.dedupeKey(8, "ip:10.0.0.1"), "不同文章分开去重");
        assertNotEquals(key, ArticleViewRules.dedupeKey(7, "ip:10.0.0.2"));
        String ipKey = ArticleViewRules.ipKey(7, "10.0.0.1");
        assertTrue(ipKey.startsWith("sgaa:article:view-ip:7:"));
        assertFalse(ipKey.contains("10.0.0.1"));
    }

    @Test
    void randomReadersNeverCollide() {
        // 属性测试：固定种子的随机读者，键稳定且互不相同
        Random random = new Random(20261218L);
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            String reader = switch (i % 3) {
                case 0 -> ArticleViewRules.readerKey((long) random.nextInt(1_000_000), null, null);
                case 1 -> ArticleViewRules.readerKey(null, randomVisitor(random), "10.0.0.1");
                default -> ArticleViewRules.readerKey(null, null, "10." + random.nextInt(256) + "." + random.nextInt(256)
                        + "." + random.nextInt(256));
            };
            String key = ArticleViewRules.dedupeKey(1, reader);
            assertEquals(key, ArticleViewRules.dedupeKey(1, reader));
            keys.add(reader + "|" + key);
        }
        Set<String> distinctKeys = new HashSet<>();
        Set<String> distinctReaders = new HashSet<>();
        for (String entry : keys) {
            String[] parts = entry.split("\\|");
            distinctReaders.add(parts[0]);
            distinctKeys.add(parts[1]);
        }
        assertEquals(distinctReaders.size(), distinctKeys.size(), "不同读者的键不能相同");
    }

    private static String randomVisitor(Random random) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        StringBuilder sb = new StringBuilder();
        int len = 16 + random.nextInt(49);
        for (int i = 0; i < len; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }
}
