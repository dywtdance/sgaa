package org.sgaa.interaction.rule;

import org.sgaa.common.text.TextRules;

/**
 * 文章评论、留言板主留言与留言评论的内容规则（docs/spec/SPEC.md 4.6 节：单条不超过 500 字）。
 */
public final class InteractionRules {

    /** 与 comment.content、guestbook_post.content 列长度一致。 */
    public static final int CONTENT_MAX = 500;

    /** comment.target_type：文章评论。 */
    public static final String TARGET_ARTICLE = "article";
    /** comment.target_type：留言评论。 */
    public static final String TARGET_GUESTBOOK_POST = "guestbook_post";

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
}
