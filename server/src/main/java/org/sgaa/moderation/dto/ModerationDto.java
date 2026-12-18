package org.sgaa.moderation.dto;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.Size;

/** 后台留言与评论复核（moderation.controller.AdminModerationController）。 */
public final class ModerationDto {

    private ModerationDto() {
    }

    /**
     * 汇总后的单条待治理内容（留言板主留言 / 留言板回复 / 文章评论）。
     *
     * @param itemType          guestbook_post / comment
     * @param source            guestbook_post / guestbook_comment / article_comment
     * @param targetTitle       文章评论为文章标题；留言回复为所属留言摘录；主留言为 null
     * @param targetStatus      所属文章或主留言的当前状态（published/unpublished 或 approved/hidden），供后台参考
     * @param targetLink        前台定位路径（如 /articles/3 或 /guestbook）
     * @param authorRealName    后台显示真名（docs/database.md 4.1）
     * @param authorDisplayName 前台显示的「昵称 · 届别」
     */
    public record Item(
            String itemType,
            long id,
            String source,
            Long targetId,
            String targetTitle,
            String targetStatus,
            String targetLink,
            Long categoryId,
            String categoryName,
            long memberId,
            String authorRealName,
            String authorDisplayName,
            String content,
            String status,
            String reviewStatus,
            LocalDateTime reviewedAt,
            String reviewerName,
            String hideReason,
            LocalDateTime createTime) {
    }

    public record QueuePage(List<Item> records, long total, long page, long size, long pendingCount) {
    }

    public record HideRequest(@Size(max = 500, message = "下架原因不能超过 255 字") String reason) {
    }
}
