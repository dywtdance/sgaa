package org.sgaa.site.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 后台分类管理的请求与响应（site.controller.AdminCategoryController）。 */
public final class AdminCategoryDto {

    private AdminCategoryDto() {
    }

    public record Item(long id, String scope, String name, int sort, String status,
            LocalDateTime createTime, LocalDateTime updateTime) {
    }

    public record CreateRequest(
            @NotBlank(message = "请选择分类板块") String scope,
            @NotBlank(message = "请填写分类名称") String name,
            @NotNull(message = "请填写排序值") Integer sort,
            String status) {
    }

    public record UpdateRequest(
            @NotBlank(message = "请填写分类名称") String name,
            @NotNull(message = "请填写排序值") Integer sort,
            @NotBlank(message = "请选择状态") String status) {
    }

    public record StatusRequest(
            @NotBlank(message = "请选择状态") String status) {
    }
}
