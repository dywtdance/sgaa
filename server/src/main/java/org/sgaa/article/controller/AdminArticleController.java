package org.sgaa.article.controller;

import java.util.List;

import org.sgaa.article.dto.AdminArticleDto;
import org.sgaa.article.service.AdminArticleService;
import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.site.dto.AdminCategoryDto;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

/**
 * 后台文章与富文本（菜单 ArticleList）。查看 article:view；新建、编辑、预览 article:edit；
 * 上架、下架、置顶 article:publish（V2__seed_base_data.sql 已登记并授予 super_admin）。
 */
@RestController
@RequestMapping("/admin/articles")
@RequiredArgsConstructor
public class AdminArticleController {

    private final AdminArticleService service;

    @GetMapping
    @PreAuthorize("hasAuthority('article:view')")
    public ApiResponse<PageResult<AdminArticleDto.Item>> page(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size) {
        return ApiResponse.ok(service.page(type, status, categoryId, keyword, page, size));
    }

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('article:view')")
    public ApiResponse<List<AdminCategoryDto.Item>> categories() {
        return ApiResponse.ok(service.categories());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('article:view')")
    public ApiResponse<AdminArticleDto.Detail> detail(@PathVariable long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/preview")
    @PreAuthorize("hasAuthority('article:edit')")
    public ApiResponse<AdminArticleDto.PreviewResult> preview(@Valid @RequestBody AdminArticleDto.PreviewRequest body) {
        return ApiResponse.ok(service.preview(body.contentHtml()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('article:edit')")
    public ApiResponse<AdminArticleDto.Detail> create(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminArticleDto.SaveRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.create(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('article:edit')")
    public ApiResponse<AdminArticleDto.Detail> update(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, @Valid @RequestBody AdminArticleDto.SaveRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.update(me, id, body, ClientInfo.of(request)));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('article:publish')")
    public ApiResponse<AdminArticleDto.Detail> publish(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, HttpServletRequest request) {
        return ApiResponse.ok(service.publish(me, id, ClientInfo.of(request)));
    }

    @PostMapping("/{id}/unpublish")
    @PreAuthorize("hasAuthority('article:publish')")
    public ApiResponse<AdminArticleDto.Detail> unpublish(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, HttpServletRequest request) {
        return ApiResponse.ok(service.unpublish(me, id, ClientInfo.of(request)));
    }

    @PostMapping("/{id}/pin")
    @PreAuthorize("hasAuthority('article:publish')")
    public ApiResponse<AdminArticleDto.Detail> pin(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody AdminArticleDto.PinRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.pin(me, id, body.pinned(), ClientInfo.of(request)));
    }
}
