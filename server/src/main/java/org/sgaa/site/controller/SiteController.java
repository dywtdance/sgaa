package org.sgaa.site.controller;

import java.time.Duration;

import org.sgaa.common.ApiResponse;
import org.sgaa.site.dto.PrivacyPolicyDto;
import org.sgaa.site.dto.SiteBrandDto;
import org.sgaa.site.dto.SiteFooterDto;
import org.sgaa.site.service.SitePublicService;
import org.sgaa.site.service.SiteSettingService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** 前台读取的站点公共信息，游客可访问（config.SecurityConfig.MEMBER_PUBLIC）。 */
@RestController
@RequiredArgsConstructor
public class SiteController {

    private final SiteSettingService service;
    private final SitePublicService publicService;

    /** 页脚备案信息：ICP 备案号与公安联网备案号。后台改了以后最多 5 分钟在前台生效。 */
    @GetMapping("/site/footer")
    public ResponseEntity<ApiResponse<SiteFooterDto>> footer() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                .body(ApiResponse.ok(service.footer()));
    }

    /** 品牌页与站点基本信息（关于我们、加入我们、联系我们与页脚共用）。 */
    @GetMapping("/site/brand")
    public ResponseEntity<ApiResponse<SiteBrandDto>> brand() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)).cachePublic())
                .body(ApiResponse.ok(publicService.brand()));
    }

    /** 隐私政策：正文经校友会确认发布后返回清洗后的富文本，未确认时 published 为 false。 */
    @GetMapping("/site/privacy")
    public ResponseEntity<ApiResponse<PrivacyPolicyDto>> privacy() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)).cachePublic())
                .body(ApiResponse.ok(publicService.privacy()));
    }
}
