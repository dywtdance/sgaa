package org.sgaa.photo.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 后台照片管理请求与返回结构（菜单 PhotoList，权限 photo:view / photo:edit / photo:publish）。
 */
public final class AdminPhotoDto {

    private AdminPhotoDto() {
    }

    /** 与管理后台 ImageUpload 组件的 UploadedImage 结构一致。 */
    public record ImageView(
            long id,
            String url,
            String thumbUrl,
            int width,
            int height,
            long sizeBytes,
            String mimeType) {
    }

    public record CategoryOption(long id, String name, String status) {
    }

    public record Item(
            long id,
            String title,
            Long categoryId,
            String categoryName,
            String categoryStatus,
            long fileId,
            ImageView image,
            String aspect,
            LocalDate takenDate,
            String location,
            String description,
            String status,
            int sort,
            LocalDateTime createTime,
            LocalDateTime updateTime) {
    }

    public record SaveRequest(
            @NotBlank(message = "请填写照片标题") String title,
            @NotNull(message = "请选择照片分类") Long categoryId,
            @NotNull(message = "请先上传照片") Long fileId,
            LocalDate takenDate,
            String location,
            String description,
            Integer sort) {
    }

    public record SortRequest(@NotNull(message = "请填写排序值") Integer sort) {
    }

    public record StatusRequest(@NotBlank(message = "请指定上架状态") String status) {
    }
}
