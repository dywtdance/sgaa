package org.sgaa.site.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.site.dto.HomeDto;
import org.sgaa.site.service.HomeService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/**
 * 前台首页聚合接口（游客可访问，config.SecurityConfig.MEMBER_PUBLIC）。
 * 携带前台令牌时会一并返回当前会员的状态卡片信息；响应禁止中间层缓存，确保后台开关与审核状态切换立即生效。
 */
@RestController
@RequiredArgsConstructor
public class HomeController {

    private final HomeService homeService;

    @GetMapping("/home")
    public ResponseEntity<ApiResponse<HomeDto.Response>> home(@AuthenticationPrincipal MemberPrincipal me) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(homeService.home(me)));
    }
}
