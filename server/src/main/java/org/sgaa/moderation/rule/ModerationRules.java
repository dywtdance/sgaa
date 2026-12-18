package org.sgaa.moderation.rule;

import java.util.Set;

import org.sgaa.common.text.TextRules;
import org.sgaa.interaction.rule.InteractionRules;

/**
 * 留言与评论治理的纯业务规则（docs/spec/SPEC.md 4.6、4.12 节）。
 * 负责校验筛选参数与物理类型、生成下架/恢复的站内通知文案。不依赖 Spring 与数据库。
 */
public final class ModerationRules {

    public static final Set<String> ITEM_TYPES = Set.of(
            InteractionRules.ITEM_TYPE_POST,
            InteractionRules.ITEM_TYPE_COMMENT);

    public static final Set<String> SOURCES = Set.of(
            InteractionRules.SOURCE_GUESTBOOK_POST,
            InteractionRules.SOURCE_GUESTBOOK_COMMENT,
            InteractionRules.SOURCE_ARTICLE_COMMENT);

    public static final Set<String> STATUSES = Set.of(
            InteractionRules.STATUS_APPROVED,
            InteractionRules.STATUS_HIDDEN);

    public static final Set<String> REVIEW_STATUSES = Set.of(
            InteractionRules.REVIEW_PENDING,
            InteractionRules.REVIEW_REVIEWED);

    /** 站内通知事件编码（V1 notification.type 注释约定）。 */
    public static final String NOTICE_CONTENT_HIDDEN = "content.hidden";
    public static final String NOTICE_CONTENT_RESTORED = "content.restored";

    private static final int EXCERPT_CHARS = 30;

    private ModerationRules() {
    }

    public static String checkItemType(String itemType) {
        String s = TextRules.trim(itemType);
        if (!ITEM_TYPES.contains(s)) {
            return "内容类型不支持，只能为留言或评论";
        }
        return null;
    }

    public static String checkSourceFilter(String source) {
        String s = TextRules.trim(source);
        if (!s.isEmpty() && !SOURCES.contains(s)) {
            return "来源筛选参数无效";
        }
        return null;
    }

    public static String checkStatusFilter(String status) {
        String s = TextRules.trim(status);
        if (!s.isEmpty() && !STATUSES.contains(s)) {
            return "状态筛选参数无效";
        }
        return null;
    }

    public static String checkReviewStatusFilter(String reviewStatus) {
        String s = TextRules.trim(reviewStatus);
        if (!s.isEmpty() && !REVIEW_STATUSES.contains(s)) {
            return "复核状态筛选参数无效";
        }
        return null;
    }

    public static String sourceLabel(String source) {
        return switch (source) {
            case InteractionRules.SOURCE_GUESTBOOK_POST -> "留言";
            case InteractionRules.SOURCE_GUESTBOOK_COMMENT -> "留言回复";
            case InteractionRules.SOURCE_ARTICLE_COMMENT -> "文章评论";
            default -> "内容";
        };
    }

    public static String contentLink(String source, Long targetId) {
        if (InteractionRules.SOURCE_ARTICLE_COMMENT.equals(source) && targetId != null) {
            return "/articles/" + targetId;
        }
        return "/guestbook";
    }

    public static String hideNoticeTitle(String source) {
        return "你的" + sourceLabel(source) + "已被下架";
    }

    public static String hideNoticeContent(String source, String rawContent, String hideReason) {
        String excerpt = InteractionRules.excerpt(rawContent, EXCERPT_CHARS);
        String reason = TextRules.trim(hideReason);
        String base = "你发表的" + sourceLabel(source) + "「" + excerpt + "」已被管理员下架。";
        return reason.isEmpty() ? base + "如有疑问请联系秘书处。" : base + "原因：" + reason;
    }

    public static String restoreNoticeTitle(String source) {
        return "你的" + sourceLabel(source) + "已恢复公开";
    }

    public static String restoreNoticeContent(String source, String rawContent) {
        String excerpt = InteractionRules.excerpt(rawContent, EXCERPT_CHARS);
        return "你发表的" + sourceLabel(source) + "「" + excerpt + "」已由管理员恢复公开展示。";
    }
}
