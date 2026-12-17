package org.sgaa.article.rule;

import java.util.regex.Pattern;

import org.sgaa.common.text.TextRules;

/**
 * 文章相关的计算规则（docs/spec/SPEC.md 4.3 节）。
 */
public final class ArticleRules {

    /** 公众号文章链接必须以此开头。 */
    public static final String WECHAT_URL_PREFIX = "https://mp.weixin.qq.com/";
    /** 与 article.wechat_url 列长度一致。 */
    public static final int WECHAT_URL_MAX = 500;

    /** 阅读速度：每分钟 400 字。原型的阅读时长是手填的，正式版改为保存时估算。 */
    public static final int CHARS_PER_MINUTE = 400;

    private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern HTML_ENTITY = Pattern.compile("&(#\\d+|#x[0-9a-fA-F]+|[a-zA-Z]+);");

    private ArticleRules() {
    }

    /** 公众号文章链接：去掉首尾空白后以 https://mp.weixin.qq.com/ 开头，且不超过 500 字符。移植自原型 isWechatArticleUrl。 */
    public static boolean isWechatArticleUrl(String url) {
        String s = TextRules.trim(url);
        return s.startsWith(WECHAT_URL_PREFIX) && s.length() <= WECHAT_URL_MAX;
    }

    /**
     * 热度 = 浏览 × 1 + 点赞 × 5 + 收藏 × 8 + 公开评论 × 10。移植自原型 computeHotScore。
     */
    public static long hotScore(long views, long likes, long favorites, long publicComments) {
        return Math.max(0, views) + Math.max(0, likes) * 5 + Math.max(0, favorites) * 8 + Math.max(0, publicComments) * 10;
    }

    /**
     * 估算阅读时长（分钟）：去掉 HTML 标签，把实体字符记为 1 个字，统计非空白字符数，每 400 字 1 分钟，向上取整，至少 1 分钟。
     */
    public static int estimateReadMinutes(String html) {
        if (html == null || html.isEmpty()) {
            return 1;
        }
        String text = HTML_TAG.matcher(html).replaceAll(" ");
        text = HTML_ENTITY.matcher(text).replaceAll("x");
        int chars = TextRules.length(TextRules.removeWhitespace(text));
        return Math.max(1, (chars + CHARS_PER_MINUTE - 1) / CHARS_PER_MINUTE);
    }
}
