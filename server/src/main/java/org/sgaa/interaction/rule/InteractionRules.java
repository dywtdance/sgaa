package org.sgaa.interaction.rule;

import org.sgaa.common.text.TextRules;

/**
 * 文章评论、留言板主留言与留言评论的内容规则（docs/spec/SPEC.md 4.6 节：单条不超过 500 字）。
 */
public final class InteractionRules {

    /** 与 comment.content、guestbook_post.content 列长度一致。 */
    public static final int CONTENT_MAX = 500;
    /** 与 guestbook_post.hide_reason、comment.hide_reason 列长度一致。 */
    public static final int HIDE_REASON_MAX = 255;

    /** comment.target_type：文章评论。 */
    public static final String TARGET_ARTICLE = "article";
    /** comment.target_type：留言评论。 */
    public static final String TARGET_GUESTBOOK_POST = "guestbook_post";

    /** 后台治理条目的物理类型（区分表 guestbook_post 与 comment）。 */
    public static final String ITEM_TYPE_POST = "guestbook_post";
    public static final String ITEM_TYPE_COMMENT = "comment";

    /** 后台治理条目的来源维度：留言板主留言、留言板回复、文章评论。 */
    public static final String SOURCE_GUESTBOOK_POST = "guestbook_post";
    public static final String SOURCE_GUESTBOOK_COMMENT = "guestbook_comment";
    public static final String SOURCE_ARTICLE_COMMENT = "article_comment";

    /** 公开展示。第一期认证即发、先发后管（AGENTS.md 3.2）：新内容一律是 approved。 */
    public static final String STATUS_APPROVED = "approved";
    /** 管理员下架。 */
    public static final String STATUS_HIDDEN = "hidden";
    /** 待复核：新内容进入复核队列。 */
    public static final String REVIEW_PENDING = "pending";
    public static final String REVIEW_REVIEWED = "reviewed";

    private InteractionRules() {
    }

    /**
     * @return 不通过时的提示文字；通过时返回 null
     */
    public static String checkContent(String content) {
        String s = TextRules.trim(content);
        if (s.isEmpty()) {
            return "内容不能为空";
        }
        if (TextRules.length(s) > CONTENT_MAX) {
            return "内容不能超过 " + CONTENT_MAX + " 字";
        }
        return null;
    }

    /** 下架原因选填，最长 255 字。 */
    public static String checkHideReason(String reason) {
        String s = TextRules.trim(reason);
        if (TextRules.length(s) > HIDE_REASON_MAX) {
            return "下架原因不能超过 " + HIDE_REASON_MAX + " 字";
        }
        return null;
    }

    /** 截取内容摘要用于通知与操作日志（按 Unicode 码点截取，不会截断代理对）。 */
    public static String excerpt(String content, int maxChars) {
        String s = TextRules.trim(content).replaceAll("[\\r\\n]+", " ");
        if (TextRules.length(s) <= maxChars) {
            return s;
        }
        int end = s.offsetByCodePoints(0, maxChars);
        return s.substring(0, end) + "…";
    }
}
