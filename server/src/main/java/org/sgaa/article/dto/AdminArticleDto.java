package org.sgaa.article.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 后台文章管理的请求与响应（article.controller.AdminArticleController）。 */
public final class AdminArticleDto {

    private AdminArticleDto() {
    }

    /** 列表行，不含正文。 */
    public record Item(long id, String type, String title, Long categoryId, String categoryName, String authorName,
            String coverThumbUrl, boolean pinned, String status, LocalDateTime publishedAt, int viewCount,
            int likeCount, int favoriteCount, int commentCount, LocalDateTime createTime, LocalDateTime updateTime) {
    }

    /** 已上传图片，字段与 common.file.ImageUploadService.Result 一致，供 ImageUpload 组件回显。 */
    public record Image(long id, String url, String thumbUrl, int width, int height, long sizeBytes, String mimeType) {
    }

    /** 编辑用的完整内容。contentHtml 已把占位符换回完整地址并清洗，可直接放进编辑器。 */
    public record Detail(long id, String type, String title, String summary, Long categoryId, String categoryName,
            Image cover, String authorName, String wechatUrl, String contentHtml, Integer readMinutes, boolean pinned,
            String status, LocalDateTime publishedAt, int viewCount, int likeCount, int favoriteCount, int commentCount,
            LocalDateTime createTime, LocalDateTime updateTime) {
    }

    /**
     * 新建与编辑共用。保存只改内容，上下架与置顶另走接口（权限 article:publish）。
     * 公众号类型忽略 contentHtml，站内富文本忽略 wechatUrl。
     */
    public record SaveRequest(
            @NotBlank(message = "请选择文章类型") String type,
            @NotBlank(message = "请填写文章标题") String title,
            String summary,
            Long categoryId,
            Long coverFileId,
            String authorName,
            String wechatUrl,
            @Size(max = 500_000, message = "正文过长，请拆分为多篇文章") String contentHtml) {
    }

    public record PinRequest(@NotNull(message = "请选择是否置顶") Boolean pinned) {
    }

    public record PreviewRequest(@Size(max = 500_000, message = "正文过长，请拆分为多篇文章") String contentHtml) {
    }

    /** 预览：与前台输出完全相同的清洗结果，以及按它估算的阅读时长。 */
    public record PreviewResult(String html, int readMinutes) {
    }
}
