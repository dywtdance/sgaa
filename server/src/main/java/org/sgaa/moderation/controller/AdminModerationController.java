package org.sgaa.moderation.controller;

import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.moderation.dto.ModerationDto;
import org.sgaa.moderation.dto.SensitiveWordDto;
import org.sgaa.moderation.service.AdminModerationService;
import org.sgaa.moderation.service.AdminSensitiveWordService;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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

/**
 * 后台留言与评论治理（菜单 ModerationCenter）。
 * 权限：查看 comment:view；复核/下架/恢复 comment:moderate；敏感词维护 sensitive-word:manage
 * （V2__seed_base_data.sql 已登记并授予 super_admin）。
 */
@RestController
@RequestMapping("/admin/moderation")
@RequiredArgsConstructor
public class AdminModerationController {

    private final AdminModerationService moderationService;
    private final AdminSensitiveWordService sensitiveWordService;

    @GetMapping("/items")
    @PreAuthorize("hasAuthority('comment:view')")
    public ApiResponse<ModerationDto.QueuePage> page(
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String reviewStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(AdminModerationService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(moderationService.page(source, status, reviewStatus, keyword, page, size));
    }

    @PostMapping("/{itemType}/{id}/review")
    @PreAuthorize("hasAuthority('comment:moderate')")
    public ApiResponse<ModerationDto.Item> review(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable String itemType, @PathVariable long id, HttpServletRequest request) {
        return ApiResponse.ok(moderationService.review(me, itemType, id, ClientInfo.of(request)));
    }

    @PostMapping("/{itemType}/{id}/hide")
    @PreAuthorize("hasAuthority('comment:moderate')")
    public ApiResponse<ModerationDto.Item> hide(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable String itemType, @PathVariable long id,
            @Valid @RequestBody(required = false) ModerationDto.HideRequest body, HttpServletRequest request) {
        String reason = body == null ? null : body.reason();
        return ApiResponse.ok(moderationService.hide(me, itemType, id, reason, ClientInfo.of(request)));
    }

    @PostMapping("/{itemType}/{id}/restore")
    @PreAuthorize("hasAuthority('comment:moderate')")
    public ApiResponse<ModerationDto.Item> restore(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable String itemType, @PathVariable long id, HttpServletRequest request) {
        return ApiResponse.ok(moderationService.restore(me, itemType, id, ClientInfo.of(request)));
    }

    @GetMapping("/sensitive-words")
    @PreAuthorize("hasAnyAuthority('comment:view', 'sensitive-word:manage')")
    public ApiResponse<List<SensitiveWordDto.Item>> listSensitiveWords(
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(sensitiveWordService.list(keyword));
    }

    @PostMapping("/sensitive-words")
    @PreAuthorize("hasAuthority('sensitive-word:manage')")
    public ApiResponse<SensitiveWordDto.Item> createSensitiveWord(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody SensitiveWordDto.SaveRequest body, HttpServletRequest request) {
        return ApiResponse.ok(sensitiveWordService.create(me, body.word(), ClientInfo.of(request)));
    }

    @PutMapping("/sensitive-words/{id}")
    @PreAuthorize("hasAuthority('sensitive-word:manage')")
    public ApiResponse<SensitiveWordDto.Item> updateSensitiveWord(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, @Valid @RequestBody SensitiveWordDto.SaveRequest body, HttpServletRequest request) {
        return ApiResponse.ok(sensitiveWordService.update(me, id, body.word(), ClientInfo.of(request)));
    }

    @DeleteMapping("/sensitive-words/{id}")
    @PreAuthorize("hasAuthority('sensitive-word:manage')")
    public ApiResponse<Void> deleteSensitiveWord(@AuthenticationPrincipal AdminPrincipal me,
            @PathVariable long id, HttpServletRequest request) {
        sensitiveWordService.delete(me, id, ClientInfo.of(request));
        return ApiResponse.ok();
    }
}
