package org.sgaa.article.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ArticleRulesTest {

    @Test
    void wechatUrl() {
        assertTrue(ArticleRules.isWechatArticleUrl("https://mp.weixin.qq.com/s/abc"));
        assertTrue(ArticleRules.isWechatArticleUrl("  https://mp.weixin.qq.com/s?__biz=x  "));
        assertFalse(ArticleRules.isWechatArticleUrl("http://mp.weixin.qq.com/s/abc"), "必须 https");
        assertFalse(ArticleRules.isWechatArticleUrl("https://mp.weixin.qq.com.evil.com/s"));
        assertFalse(ArticleRules.isWechatArticleUrl(""));
        assertFalse(ArticleRules.isWechatArticleUrl(null));
        assertFalse(ArticleRules.isWechatArticleUrl("https://mp.weixin.qq.com/" + "a".repeat(500)), "超过 500 字符");
    }

    @Test
    void hotScoreWeights() {
        assertEquals(0, ArticleRules.hotScore(0, 0, 0, 0));
        assertEquals(100 + 5 * 2 + 8 * 3 + 10 * 4, ArticleRules.hotScore(100, 2, 3, 4));
        assertEquals(0, ArticleRules.hotScore(-5, -1, 0, 0), "负数按 0 计");
    }

    @Test
    void readMinutes() {
        assertEquals(1, ArticleRules.estimateReadMinutes(null));
        assertEquals(1, ArticleRules.estimateReadMinutes("<p>短文</p>"));
        assertEquals(1, ArticleRules.estimateReadMinutes("<p>" + "字".repeat(400) + "</p>"));
        assertEquals(2, ArticleRules.estimateReadMinutes("<p>" + "字".repeat(401) + "</p>"));
        assertEquals(3, ArticleRules.estimateReadMinutes("<h2>标题</h2><p>" + "字 ".repeat(1000) + "</p><img src=\"sgaa-file:a.jpg\">"));
        assertEquals(1, ArticleRules.estimateReadMinutes("<p>&nbsp;&lt;&#20013;</p>"), "实体按 1 个字计");
    }
}
