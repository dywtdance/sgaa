package org.sgaa.member.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.AdminMemberDto;
import org.sgaa.member.service.AdminMemberService;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

/** 会员管理（后台页面 MemberList）：列表、详情、审核、停用与恢复、重置密码。 */
@RestController
@RequestMapping("/admin/members")
@RequiredArgsConstructor
public class AdminMemberController {

    private final AdminMemberService service;

    @GetMapping
    @PreAuthorize("hasAuthority('member:view')")
    public ApiResponse<PageResult<AdminMemberDto.Item>> page(
            @AuthenticationPrincipal AdminPrincipal me,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer gradYear,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size) {
        return ApiResponse.ok(service.page(me, keyword, status, gradYear, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('member:view')")
    public ApiResponse<AdminMemberDto.Detail> detail(@PathVariable long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/{id}/contact")
    @PreAuthorize("hasAuthority('member:view') and hasAuthority('member:view-contact')")
    public ResponseEntity<ApiResponse<AdminMemberDto.Contact>> contact(
            @AuthenticationPrincipal AdminPrincipal me, @PathVariable long id, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.contact(me, id, ClientInfo.of(request))));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('member:audit')")
    public ApiResponse<Void> approve(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            HttpServletRequest request) {
        service.approve(me, id, ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('member:audit')")
    public ApiResponse<Void> reject(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody AdminMemberDto.RejectRequest body, HttpServletRequest request) {
        service.reject(me, id, body.reason(), ClientInfo.of(request));
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/disable")
    @PreAuthorize("hasAuthority('member:disable')")
    public ApiResponse<Void> disable(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            @Valid @RequestBody(required = false) AdminMemberDto.ReasonRequest body, HttpServletRequest request) {
        service.disable(me, id, body == null ? null : body.reason(), ClientInfo.of(request));
        return ApiResponse.ok();
    }

    /** 返回临时密码，只此一次；不让浏览器或代理缓存。 */
    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('member:reset-password')")
    public ResponseEntity<ApiResponse<AdminMemberDto.TempPassword>> resetPassword(
            @AuthenticationPrincipal AdminPrincipal me, @PathVariable long id, HttpServletRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.resetPassword(me, id, ClientInfo.of(request))));
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasAuthority('member:disable')")
    public ApiResponse<Void> restore(@AuthenticationPrincipal AdminPrincipal me, @PathVariable long id,
            HttpServletRequest request) {
        service.restore(me, id, ClientInfo.of(request));
        return ApiResponse.ok();
    }
}
