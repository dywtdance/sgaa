package org.sgaa.system.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.dto.SysUserDto;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.SysUserService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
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

/** 后台账号管理（页面 SysUserList）。 */
@RestController
@RequestMapping("/admin/sys-users")
@RequiredArgsConstructor
public class SysUserController {

    private final SysUserService service;

    @GetMapping
    @PreAuthorize("hasAuthority('sys-user:view')")
    public ApiResponse<PageResult<SysUserDto.Item>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size) {
        return ApiResponse.ok(service.page(keyword, status, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('sys-user:view')")
    public ApiResponse<SysUserDto.Item> detail(@PathVariable long id) {
        return ApiResponse.ok(service.detail(id));
    }

    /** 返回临时密码，只显示这一次，响应不缓存。 */
    @PostMapping
    @PreAuthorize("hasAuthority('sys-user:edit')")
    public ResponseEntity<ApiResponse<SysUserDto.TempPasswordResponse>> create(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody SysUserDto.CreateRequest body, HttpServletRequest request) {
        return noStore(service.create(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('sys-user:edit')")
    public ApiResponse<Void> update(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody SysUserDto.UpdateRequest body, HttpServletRequest request) {
        service.update(me, id, body, ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/enable")
    @PreAuthorize("hasAuthority('sys-user:disable')")
    public ApiResponse<Void> enable(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            HttpServletRequest request) {
        service.setEnabled(me, id, true, ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/disable")
    @PreAuthorize("hasAuthority('sys-user:disable')")
    public ApiResponse<Void> disable(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            HttpServletRequest request) {
        service.setEnabled(me, id, false, ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('sys-user:reset-password')")
    public ResponseEntity<ApiResponse<SysUserDto.TempPasswordResponse>> resetPassword(
            @AuthenticationPrincipal AdminPrincipal me, @PathVariable long id, HttpServletRequest request) {
        return noStore(service.resetPassword(me, id, ClientInfo.of(request)));
    }

    @PutMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('role:assign')")
    public ApiResponse<Void> assignRoles(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody SysUserDto.RolesRequest body, HttpServletRequest request) {
        service.assignRoles(me, id, body.roleIds(), ClientInfo.of(request));
        return ApiResponse.ok();
    }

    private static <T> ResponseEntity<ApiResponse<T>> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(body));
    }
}
