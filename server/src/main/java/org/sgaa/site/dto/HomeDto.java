package org.sgaa.site.dto;

import java.time.LocalDateTime;
import java.util.List;

import org.sgaa.article.dto.ArticleDto;
import org.sgaa.event.dto.EventDto;
import org.sgaa.photo.dto.PhotoDto;

/**
 * 首页聚合接口响应（GET /api/home，SPEC 4.1、4.10）。
 *
 * <p>各模块仅返回公开 / 上架内容；未启用轮播时 {@code banner.items} 为空列表；
 * 后台关闭「显示侧边栏统计」时 {@code stats} 为 {@code null}。
 */
public final class HomeDto {

    private HomeDto() {
    }

    public record Profile(
            String siteName,
            String slogan,
            String intro,
            String secretaryEmail,
            String reviewEtaText,
            boolean showStats) {
    }

    /**
     * 当前访问者身份与首页状态卡片数据（SPEC 2.1、4.1）。
     * 仅返回与当前角色匹配的字段：pending 含提交时间与预计时长；rejected 含驳回原因；
     * disabled 含秘书处邮箱；guest 与 approved 不携带无关状态字段。
     */
    public record ViewerStatus(
            String role,
            String displayName,
            String nickname,
            Integer gradYear,
            String major,
            LocalDateTime submittedAt,
            String rejectReason,
            String reviewEtaText,
            String secretaryEmail) {

        public static ViewerStatus guest() {
            return new ViewerStatus("guest", null, null, null, null, null, null, null, null);
        }
    }

    public record BannerEvent(
            long id,
            String title,
            String categoryName,
            String bannerNotice,
            String location,
            LocalDateTime startTime,
            LocalDateTime endTime,
            LocalDateTime regDeadline,
            int capacity,
            int registeredCount,
            String coverUrl,
            String coverThumbUrl) {
    }

    public record Banner(
            boolean enabled,
            String style,
            int autoplaySeconds,
            String headlinePrefix,
            String defaultCoverUrl,
            List<BannerEvent> items) {
    }

    /** 全站系统公告（notification.audience = 'all'，所有角色可见）。 */
    public record Announcement(
            long id,
            String title,
            String content,
            String link,
            LocalDateTime createTime) {
    }

    /** 热门文章条目（SPEC 4.1：热度 = 阅读×1 + 点赞×5 + 收藏×8 + 公开评论×10）。 */
    public record HotArticle(
            ArticleDto.Card article,
            long hotScore) {
    }

    /** 最新公开留言摘录。 */
    public record GuestbookExcerpt(
            long id,
            String categoryName,
            String authorName,
            String authorAvatarUrl,
            boolean staff,
            String content,
            int commentCount,
            LocalDateTime createTime) {
    }

    /** 校友会实时统计（仅当 showStats = true 时返回，否则响应中为 null）。 */
    public record Stats(
            long approvedMembers,
            long publishedPhotos,
            long publishedArticles,
            long approvedGuestbookPosts) {
    }

    public record Response(
            Profile profile,
            ViewerStatus viewerStatus,
            Banner banner,
            List<Announcement> announcements,
            ArticleDto.Card pinnedArticle,
            List<ArticleDto.Category> articleCategories,
            List<ArticleDto.Card> articles,
            long articleTotal,
            List<HotArticle> hotArticles,
            List<EventDto.Item> upcomingEvents,
            List<PhotoDto.PublicItem> featuredPhotos,
            List<GuestbookExcerpt> latestGuestbook,
            Stats stats) {
    }
}
