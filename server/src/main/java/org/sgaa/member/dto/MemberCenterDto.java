package org.sgaa.member.dto;

import java.time.LocalDateTime;

/** 个人中心（我的报名、收藏、留言与评论、资料编辑）的返回体（member.controller.MemberCenterController）。 */
public final class MemberCenterDto {

    private MemberCenterDto() {
    }

    /** 个人中心数据概览（design/mobile/README.md 5.5：三格等分）。 */
    public record Summary(long registrationCount, long favoriteCount, long contentCount) {
    }

    /** 我的有效报名列表项（SPEC 4.8）。 */
    public record RegistrationItem(
            long registrationId,
            long eventId,
            String eventTitle,
            String categoryName,
            String location,
            LocalDateTime startTime,
            LocalDateTime endTime,
            int attendees,
            boolean checkedIn,
            String phase,
            String phaseText,
            boolean canCancel,
            LocalDateTime registeredAt) {
    }

    /**
     * 我的留言与评论列表项（SPEC 4.8）。
     *
     * @param kind        guestbook_post / guestbook_comment / article_comment
     * @param status      approved / hidden
     * @param statusText  公开中 / 已下架
     * @param targetTitle 所属文章标题或所属留言摘要；目标已下架时不泄露标题
     * @param targetLink  可跳转的前台站内路径；目标已下架或本条为已下架主留言时为 null
     */
    public record ContentItem(
            String kind,
            long id,
            String content,
            String status,
            String statusText,
            String hideReason,
            String categoryName,
            String targetTitle,
            String targetLink,
            LocalDateTime createTime) {
    }

    /** 个人资料（SPEC 4.8）：realName、gradYear、email、username 为只读展示字段。 */
    public record Profile(
            long id,
            String username,
            String nickname,
            String realName,
            int gradYear,
            String major,
            String phone,
            String email,
            boolean emailVerified,
            String bio,
            boolean wechatBound,
            String status,
            String avatarUrl) {
    }
}
