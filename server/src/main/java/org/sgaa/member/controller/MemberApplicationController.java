package org.sgaa.member.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberApplicationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 我的认证申请（/api/me/application，需要登录）：查看，被驳回后修改并重新提交。首次提交见 MemberAuthController#apply。 */
@RestController
@RequestMapping("/me/application")
@RequiredArgsConstructor
public class MemberApplicationController {

    private final MemberApplicationService service;

    @GetMapping
    public ApiResponse<MemberAuthDto.Application> mine(@AuthenticationPrincipal MemberPrincipal principal) {
        return ApiResponse.ok(service.myApplication(principal));
    }

    @PutMapping
    public ApiResponse<Void> resubmit(@AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody MemberAuthDto.ResubmitRequest body) {
        service.resubmit(principal, body);
        return ApiResponse.ok();
    }
}
