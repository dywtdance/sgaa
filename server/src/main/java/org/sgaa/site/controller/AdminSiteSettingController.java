package org.sgaa.site.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.site.dto.AdminSiteSettingDto;
import org.sgaa.site.service.AdminSiteSettingService;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 后台站点设置与品牌页内容（菜单 SiteSetting，权限 site:view / site:setting / banner:manage）。
 * 首页轮播同时供活动管理页读写，权限独立为 banner:manage（V2__seed_base_data.sql）。
 */
@RestController
@RequestMapping("/admin/site-settings")
@RequiredArgsConstructor
public class AdminSiteSettingController {

    private final AdminSiteSettingService service;

    @GetMapping
    @PreAuthorize("hasAuthority('site:view')")
    public ApiResponse<AdminSiteSettingDto.AllSettingsView> getAll() {
        return ApiResponse.ok(service.getAll());
    }

    @GetMapping("/banner")
    @PreAuthorize("hasAnyAuthority('site:view', 'banner:manage', 'event:view')")
    public ApiResponse<AdminSiteSettingDto.BannerView> getBanner() {
        return ApiResponse.ok(service.getBanner());
    }

    @PutMapping("/profile")
    @PreAuthorize("hasAuthority('site:setting')")
    public ApiResponse<AdminSiteSettingDto.ProfileView> updateProfile(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminSiteSettingDto.ProfileRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateProfile(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/banner")
    @PreAuthorize("hasAuthority('banner:manage')")
    public ApiResponse<AdminSiteSettingDto.BannerView> updateBanner(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminSiteSettingDto.BannerRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateBanner(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/about")
    @PreAuthorize("hasAuthority('site:setting')")
    public ApiResponse<AdminSiteSettingDto.AboutView> updateAbout(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminSiteSettingDto.AboutRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateAbout(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/join")
    @PreAuthorize("hasAuthority('site:setting')")
    public ApiResponse<AdminSiteSettingDto.JoinView> updateJoin(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminSiteSettingDto.JoinRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateJoin(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/contact")
    @PreAuthorize("hasAuthority('site:setting')")
    public ApiResponse<AdminSiteSettingDto.ContactView> updateContact(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminSiteSettingDto.ContactRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateContact(me, body, ClientInfo.of(request)));
    }

    @PutMapping("/icp")
    @PreAuthorize("hasAuthority('site:setting')")
    public ApiResponse<AdminSiteSettingDto.IcpView> updateIcp(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody AdminSiteSettingDto.IcpRequest body, HttpServletRequest request) {
        return ApiResponse.ok(service.updateIcp(me, body, ClientInfo.of(request)));
    }
}
