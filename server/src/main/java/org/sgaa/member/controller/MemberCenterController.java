package org.sgaa.member.controller;

import org.sgaa.article.dto.ArticleDto;
import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.member.dto.MemberCenterDto;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberCenterService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

/**
 * 个人中心（/api/me/*，SPEC 4.8）：仅认证会员（MEMBER_APPROVED）可访问，且只返回与修改当前会员本人数据。
 * 游客得到 401，待审核 / 已驳回得到 40301，已停用得到 40302（GlobalExceptionHandler）。
 */
@RestController
@RequestMapping("/me")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('MEMBER_APPROVED')")
public class MemberCenterController {

    private final MemberCenterService service;

    @GetMapping("/summary")
    public ApiResponse<MemberCenterDto.Summary> summary(@AuthenticationPrincipal MemberPrincipal me) {
        return ApiResponse.ok(service.summary(me.id()));
    }

    @GetMapping("/registrations")
    public ApiResponse<PageResult<MemberCenterDto.RegistrationItem>> registrations(
            @AuthenticationPrincipal MemberPrincipal me,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MemberCenterService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(service.registrations(me.id(), page, size));
    }

    @GetMapping("/favorites")
    public ApiResponse<PageResult<ArticleDto.Card>> favorites(
            @AuthenticationPrincipal MemberPrincipal me,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MemberCenterService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(service.favorites(me.id(), page, size));
    }

    @GetMapping("/contents")
    public ApiResponse<PageResult<MemberCenterDto.ContentItem>> contents(
            @AuthenticationPrincipal MemberPrincipal me,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MemberCenterService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(service.contents(me.id(), page, size));
    }

    @GetMapping("/profile")
    public ResponseEntity<ApiResponse<MemberCenterDto.Profile>> profile(@AuthenticationPrincipal MemberPrincipal me) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.profile(me.id())));
    }

    @PutMapping("/profile")
    public ResponseEntity<ApiResponse<MemberCenterDto.Profile>> updateProfile(
            @AuthenticationPrincipal MemberPrincipal me,
            @RequestBody JsonNode body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.updateProfile(me.id(), body)));
    }
}
