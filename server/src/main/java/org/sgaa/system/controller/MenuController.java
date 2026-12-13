package org.sgaa.system.controller;

import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.dto.MenuDto;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.MenuService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 菜单管理（页面 MenuList）。只能调整，不能新建或删除。 */
@RestController
@RequestMapping("/admin/menus")
@RequiredArgsConstructor
public class MenuController {

    private final MenuService service;

    @GetMapping
    @PreAuthorize("hasAuthority('menu:view')")
    public ApiResponse<List<MenuDto.Node>> tree() {
        return ApiResponse.ok(service.tree());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('menu:edit')")
    public ApiResponse<Void> update(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody MenuDto.UpdateRequest body, HttpServletRequest request) {
        service.update(me, id, body, ClientInfo.of(request));
        return ApiResponse.ok();
    }
}
