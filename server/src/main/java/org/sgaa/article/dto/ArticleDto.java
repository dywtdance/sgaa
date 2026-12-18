package org.sgaa.article.dto;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.Size;

/**
 * 前台文章接口的响应与请求（article.controller.ArticleController）。只含已上架文章；
 * 标题、摘要、作者等纯文本原样返回，由前端按文本输出（Vue 插值自动转义），正文 HTML 已在后端清洗。
 */
public final class ArticleDto {

    private ArticleDto() {
    }

    /** 列表、相关文章共用的卡片。 */
    public record Card(long id, String type, String title, String summary, Long categoryId, String categoryName,
            String authorName, String coverUrl, String coverThumbUrl, LocalDateTime publishedAt, Integer readMinutes,
            boolean pinned, int viewCount, int likeCount, int favoriteCount, int commentCount) {
    }

    /** 上一篇 / 下一篇。 */
    public record Neighbor(long id, String title) {
    }

    /** 当前会员对这篇文章的状态；游客、未认证会员都为 false。 */
    public record Viewer(boolean liked, boolean favorited) {
    }

    /**
     * 详情。站内富文本有 contentHtml（输出前清洗、图片换回完整地址），公众号文章有 wechatUrl。
     *
     * @param prev        发布时间更早的一篇；没有时为 null
     * @param next        发布时间更晚的一篇；没有时为 null
     * @param related     相关文章，最多 3 篇，同分类优先，不足按热度补足
     * @param wechatQrUrl 站点设置里的公众号二维码；未设置时为 null
     */
    public record Detail(Card article, String contentHtml, String wechatUrl, Viewer viewer, Neighbor prev,
            Neighbor next, List<Card> related, String wechatQrUrl) {
    }

    public record Category(long id, String name) {
    }

    /** 阅读计数请求：游客带上前端为本标签页生成的访问标识。 */
    public record ViewRequest(@Size(max = 64) String visitorId) {
    }

    /** @param counted 本次是否计入阅读量 */
    public record ViewResult(boolean counted, int viewCount) {
    }

    /** 点赞或收藏后的状态与最新计数。 */
    public record Reaction(boolean active, int count) {
    }
}
