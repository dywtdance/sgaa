package org.sgaa.interaction.rule;

import org.sgaa.common.text.TextRules;

/**
 * 文章评论、留言板主留言与留言评论的内容规则（docs/spec/SPEC.md 4.6 节：单条不超过 500 字）。
 */
public final class InteractionRules {

    /** 与 comment.content、guestbook_post.content 列长度一致。 */
    public static final int CONTENT_MAX = 500;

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
