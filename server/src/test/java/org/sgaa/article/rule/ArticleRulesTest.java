package org.sgaa.article.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
        assertFalse(ArticleRules.isWechatArticleUrl("https://example.com/abc"), "走查第八幕：非公众号链接");
        assertFalse(ArticleRules.isWechatArticleUrl("https://mp.weixin.qq.com/s/a b"), "链接中间不能有空白");
        assertFalse(ArticleRules.isWechatArticleUrl("javascript:alert(1)//https://mp.weixin.qq.com/"));
    }

    @Test
    void wechatUrlIsOnlyRequiredForWechatType() {
        assertEquals(ArticleRules.WECHAT_URL_ERROR, ArticleRules.checkWechatUrl("wechat", "https://example.com/abc"));
        assertEquals(ArticleRules.WECHAT_URL_ERROR, ArticleRules.checkWechatUrl("wechat", null));
        assertNull(ArticleRules.checkWechatUrl("wechat", "https://mp.weixin.qq.com/s/abc"));
        assertNull(ArticleRules.checkWechatUrl("rich", null), "站内富文本不看链接");
    }

    @Test
    void typeTitleSummaryAuthor() {
        assertNull(ArticleRules.checkType("rich"));
        assertNull(ArticleRules.checkType(" wechat "));
        assertNotNull(ArticleRules.checkType("video"));
        assertNotNull(ArticleRules.checkType(null));

        assertEquals("请填写文章标题", ArticleRules.checkTitle("  "));
        assertNull(ArticleRules.checkTitle("字".repeat(100)));
        assertNotNull(ArticleRules.checkTitle("字".repeat(101)));
        assertNull(ArticleRules.checkTitle("😀".repeat(100)), "按字数而不是 UTF-16 单元计");

        assertNull(ArticleRules.checkSummary(null));
        assertNull(ArticleRules.checkSummary("摘".repeat(300)));
        assertNotNull(ArticleRules.checkSummary("摘".repeat(301)));

        assertNull(ArticleRules.checkAuthor("秘书处"));
        assertNotNull(ArticleRules.checkAuthor("作".repeat(33)));
    }

    @Test
    void richContentMustBeReadable() {
        assertEquals("请填写正文", ArticleRules.checkContent("rich", ""));
        assertEquals("请填写正文", ArticleRules.checkContent("rich", "<p></p><p>&nbsp;</p><p><br></p>"));
        assertNull(ArticleRules.checkContent("rich", "<p>正文</p>"));
        assertNull(ArticleRules.checkContent("rich", "<p><img src=\"sgaa-file:article_content/a.jpg\"></p>"), "只有图片也算有内容");
        assertNotNull(ArticleRules.checkContent("rich", "<p>" + "字".repeat(ArticleRules.CONTENT_MAX) + "</p>"));
        assertNull(ArticleRules.checkContent("wechat", ""), "公众号类型不看正文");
    }

    @Test
    void keywordIsTrimmedAndCapped() {
        assertEquals("", ArticleRules.normalizeKeyword(null));
        assertEquals("返校", ArticleRules.normalizeKeyword("  返校 "));
        assertEquals(50, ArticleRules.normalizeKeyword("字".repeat(80)).length());
        assertEquals(50, ArticleRules.normalizeKeyword("😀".repeat(80)).codePointCount(0, 100));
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
        assertEquals(2, ArticleRules.estimateReadMinutes("<p>" + "&amp;".repeat(401) + "</p>"), "实体按 1 个字计");
    }
}
