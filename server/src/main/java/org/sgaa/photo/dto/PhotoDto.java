package org.sgaa.photo.dto;

import java.time.LocalDate;

/**
 * 前台照片墙返回结构（只读，不开放评论）。
 */
public final class PhotoDto {

    private PhotoDto() {
    }

    public record CategoryOption(long id, String name) {
    }

    public record PublicItem(
            long id,
            String title,
            Long categoryId,
            String categoryName,
            String url,
            String thumbUrl,
            int width,
            int height,
            String aspect,
            LocalDate takenDate,
            String location,
            String description,
            int sort) {
    }
}
