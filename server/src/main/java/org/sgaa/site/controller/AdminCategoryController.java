package org.sgaa.site.controller;

import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.site.dto.AdminCategoryDto;
import org.sgaa.site.service.AdminCategoryService;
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

/** 后台分类管理（菜单 CategoryList，权限 category:view / category:manage）。 */
@RestController
@RequestMapping("/admin/categories")
@RequiredArgsConstructor
public class AdminCategoryController {

    private final AdminCategoryService service;

    @GetMapping
    @PreAuthorize("hasAuthority('category:view')")
    public ApiResponse<List<AdminCategoryDto.Item>> list(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(service.list(scope, status, keyword));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('category:manage')")
    public ApiResponse<AdminCategoryDto.Item> create(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminCategoryDto.CreateRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.create(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('category:manage')")
    public ApiResponse<AdminCategoryDto.Item> update(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, @Valid @RequestBody AdminCategoryDto.UpdateRequest body,
            HttpServletRequest request) {
        return ApiResponse.ok(service.update(me, id, body, ClientInfo.of(request)));
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("hasAuthority('category:manage')")
    public ApiResponse<AdminCategoryDto.Item> updateStatus(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, @Valid @RequestBody AdminCategoryDto.StatusRequest body,
            HttpServletRequest request) {
        return ApiResponse.ok(service.updateStatus(me, id, body, ClientInfo.of(request)));
    }
}
