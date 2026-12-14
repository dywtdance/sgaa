package org.sgaa.wechat.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.wechat.dto.WechatConfigDto;
import org.sgaa.wechat.service.WechatAccessTokenService;
import org.sgaa.wechat.service.WechatConfigService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/**
 * 微信配置（页面 WechatConfig，权限 wechat:config，默认只有超级管理员有）。密钥只写不读。
 */
@RestController
@RequestMapping("/admin/wechat/config")
@RequiredArgsConstructor
public class AdminWechatConfigController {

    private final WechatConfigService configService;
    private final WechatAccessTokenService tokenService;

    @GetMapping
    @PreAuthorize("hasAuthority('wechat:config')")
    public ResponseEntity<ApiResponse<WechatConfigDto.View>> view() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(configService.view()));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('wechat:config')")
    public ApiResponse<Void> update(@AuthenticationPrincipal AdminPrincipal me,
            @RequestBody WechatConfigDto.UpdateRequest body, HttpServletRequest request) {
        configService.update(body, me, ClientInfo.of(request));
        return ApiResponse.ok();
    }

    /** 用当前参数向微信换一次 access_token，检验 AppID、AppSecret 与 IP 白名单。 */
    @PostMapping("/test")
    @PreAuthorize("hasAuthority('wechat:config')")
    public ApiResponse<WechatConfigDto.TestResult> test() {
        return ApiResponse.ok(tokenService.test());
    }
}
