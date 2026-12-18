package org.sgaa.photo.controller;

import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.photo.dto.AdminPhotoDto;
import org.sgaa.photo.service.AdminPhotoService;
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
import lombok.RequiredArgsConstructor;

/**
 * 后台照片管理（菜单 PhotoList，权限 photo:view / photo:edit / photo:publish）。
 */
@RestController
@RequestMapping("/admin/photos")
@RequiredArgsConstructor
public class AdminPhotoController {

    private final AdminPhotoService service;

    @GetMapping("/categories")
    @PreAuthorize("hasAnyAuthority('photo:view', 'photo:edit')")
    public ApiResponse<List<AdminPhotoDto.CategoryOption>> categories() {
        return ApiResponse.ok(service.categories());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('photo:view')")
    public ApiResponse<PageResult<AdminPhotoDto.Item>> page(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResponse.ok(service.page(categoryId, status, keyword, page, size));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('photo:edit')")
    public ApiResponse<AdminPhotoDto.Item> create(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminPhotoDto.SaveRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.create(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('photo:edit')")
    public ApiResponse<AdminPhotoDto.Item> update(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, @Valid @RequestBody AdminPhotoDto.SaveRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.update(me, id, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}/sort")
    @PreAuthorize("hasAuthority('photo:edit')")
    public ApiResponse<AdminPhotoDto.Item> updateSort(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, @Valid @RequestBody AdminPhotoDto.SortRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateSort(me, id, body, ClientInfo.of(request)));
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasAuthority('photo:publish')")
    public ApiResponse<AdminPhotoDto.Item> updateStatus(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, @Valid @RequestBody AdminPhotoDto.StatusRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateStatus(me, id, body, ClientInfo.of(request)));
    }
}
