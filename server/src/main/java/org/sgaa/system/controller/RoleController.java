package org.sgaa.system.controller;

import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.dto.RoleDto;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.RoleService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 角色管理（页面 RoleList）。 */
@RestController
@RequestMapping("/admin/roles")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService service;

    @GetMapping
    @PreAuthorize("hasAuthority('role:view')")
    public ApiResponse<List<RoleDto.Item>> list() {
        return ApiResponse.ok(service.list());
    }

    /** 给账号分配角色时的下拉选项，后台账号页也要用。 */
    @GetMapping("/options")
    @PreAuthorize("hasAnyAuthority('role:view', 'role:assign', 'sys-user:view')")
    public ApiResponse<List<RoleDto.Option>> options() {
        return ApiResponse.ok(service.options());
    }

    @GetMapping("/permission-tree")
    @PreAuthorize("hasAuthority('role:view')")
    public ApiResponse<List<RoleDto.PermissionNode>> permissionTree() {
        return ApiResponse.ok(service.permissionTree());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('role:view')")
    public ApiResponse<RoleDto.Detail> detail(@PathVariable long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('role:edit')")
    public ApiResponse<Long> create(@AuthenticationPrincipal AdminPrincipal me, @Valid @RequestBody RoleDto.SaveRequest body,
            HttpServletRequest request) {
        return ApiResponse.ok(service.create(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('role:edit')")
    public ApiResponse<Void> update(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody RoleDto.SaveRequest body, HttpServletRequest request) {
        service.update(me, id, body, ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('role:edit')")
    public ApiResponse<Void> delete(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            HttpServletRequest request) {
        service.delete(me, id, ClientInfo.of(request));
        return ApiResponse.ok();
    }
}
