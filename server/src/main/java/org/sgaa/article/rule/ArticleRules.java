package org.sgaa.article.rule;

import java.util.Set;
import java.util.regex.Pattern;

import org.sgaa.common.text.TextRules;

/**
 * 文章相关的计算与校验规则（docs/spec/SPEC.md 4.3 节）。不依赖 Spring、数据库和当前时间。
 */
public final class ArticleRules {

    /** 站内富文本。 */
    public static final String TYPE_RICH = "rich";
    /** 公众号文章链接。 */
    public static final String TYPE_WECHAT = "wechat";
    public static final Set<String> TYPES = Set.of(TYPE_RICH, TYPE_WECHAT);

    public static final String STATUS_PUBLISHED = "published";
    public static final String STATUS_UNPUBLISHED = "unpublished";
    public static final Set<String> STATUSES = Set.of(STATUS_PUBLISHED, STATUS_UNPUBLISHED);

    /** 公众号文章链接必须以此开头。 */
    public static final String WECHAT_URL_PREFIX = "https://mp.weixin.qq.com/";
    /** 与 article.wechat_url 列长度一致。 */
    public static final int WECHAT_URL_MAX = 500;
    /** 与 article.title 列长度一致。 */
    public static final int TITLE_MAX = 100;
    /** 与 article.summary 列长度一致。 */
    public static final int SUMMARY_MAX = 300;
    /** 与 article.author_name 列长度一致。 */
    public static final int AUTHOR_MAX = 32;
    /**
     * 清洗后正文的字符上限。列是 MEDIUMTEXT（16 MB），图片只存占位符，正文一般不过几万字；
     * 设上限是为了挡住异常大的请求，不是排版限制。
     */
    public static final int CONTENT_MAX = 200_000;
    /** 前台搜索关键词最多取前 50 个字。 */
    public static final int KEYWORD_MAX = 50;

    public static final String WECHAT_URL_ERROR = "请填写以 https://mp.weixin.qq.com/ 开头的公众号文章链接";

    /** 阅读速度：每分钟 400 字。原型的阅读时长是手填的，正式版改为保存时估算。 */
    public static final int CHARS_PER_MINUTE = 400;

    private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern HTML_ENTITY = Pattern.compile("&(#\\d+|#x[0-9a-fA-F]+|[a-zA-Z]+);");
    private static final Pattern IMG_TAG = Pattern.compile("<img\\b", Pattern.CASE_INSENSITIVE);

    private ArticleRules() {
    }

    /** 公众号文章链接：去掉首尾空白后以 https://mp.weixin.qq.com/ 开头，且不超过 500 字符。移植自原型 isWechatArticleUrl。 */
    public static boolean isWechatArticleUrl(String url) {
        String s = TextRules.trim(url);
        return s.startsWith(WECHAT_URL_PREFIX) && s.length() <= WECHAT_URL_MAX && !containsWhitespace(s);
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
        int chars = TextRules.length(visibleText(html));
        return Math.max(1, (chars + CHARS_PER_MINUTE - 1) / CHARS_PER_MINUTE);
    }

    /** 正文是否有可读内容：有文字或至少一张图片。只有空段落、空格、换行的正文视为空。 */
    public static boolean hasReadableContent(String html) {
        if (html == null || html.isEmpty()) {
            return false;
        }
        return !visibleText(html).isEmpty() || IMG_TAG.matcher(html).find();
    }

    public static String checkType(String type) {
        return TYPES.contains(TextRules.trim(type)) ? null : "请选择文章类型（站内富文本或公众号文章链接）";
    }

    public static String checkTitle(String title) {
        int len = TextRules.length(TextRules.trim(title));
        if (len == 0) {
            return "请填写文章标题";
        }
        return len > TITLE_MAX ? "标题最多 " + TITLE_MAX + " 个字" : null;
    }

    public static String checkSummary(String summary) {
        return TextRules.length(TextRules.trim(summary)) > SUMMARY_MAX ? "摘要最多 " + SUMMARY_MAX + " 个字" : null;
    }

    public static String checkAuthor(String author) {
        return TextRules.length(TextRules.trim(author)) > AUTHOR_MAX ? "作者最多 " + AUTHOR_MAX + " 个字" : null;
    }

    /** 公众号类型必须有合法链接；站内富文本不看链接。 */
    public static String checkWechatUrl(String type, String url) {
        if (!TYPE_WECHAT.equals(type)) {
            return null;
        }
        return isWechatArticleUrl(url) ? null : WECHAT_URL_ERROR;
    }

    /**
     * 站内富文本的正文（已清洗）必须有可读内容且不超过上限；公众号类型不看正文。
     */
    public static String checkContent(String type, String sanitizedHtml) {
        if (!TYPE_RICH.equals(type)) {
            return null;
        }
        if (!hasReadableContent(sanitizedHtml)) {
            return "请填写正文";
        }
        return sanitizedHtml.length() > CONTENT_MAX ? "正文过长，请拆分为多篇文章" : null;
    }

    /** 搜索关键词：去掉首尾空白，最多取前 50 个字；空白返回空串。 */
    public static String normalizeKeyword(String keyword) {
        String s = TextRules.trim(keyword);
        int len = s.codePointCount(0, s.length());
        return len <= KEYWORD_MAX ? s : s.substring(0, s.offsetByCodePoints(0, KEYWORD_MAX));
    }

    private static String visibleText(String html) {
        String text = HTML_TAG.matcher(html).replaceAll(" ");
        text = HTML_ENTITY.matcher(text).replaceAll(m -> "&nbsp;".equals(m.group()) ? " " : "x");
        return TextRules.removeWhitespace(text);
    }

    private static boolean containsWhitespace(String s) {
        return s.codePoints().anyMatch(TextRules::isWhitespace);
    }
}
