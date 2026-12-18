package org.sgaa.moderation.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 后台敏感词维护（moderation.controller.AdminModerationController）。 */
public final class SensitiveWordDto {

    private SensitiveWordDto() {
    }

    public record Item(long id, String word, LocalDateTime createTime, LocalDateTime updateTime) {
    }

    public record SaveRequest(
            @NotNull(message = "请输入敏感词") @Size(max = 200, message = "敏感词不能超过 50 字") String word) {
    }
}
