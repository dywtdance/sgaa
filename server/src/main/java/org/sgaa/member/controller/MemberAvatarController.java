package org.sgaa.member.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.member.dto.MemberAvatarDto;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberAvatarService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;

/**
 * 会员头像上传与恢复默认（/api/me/avatar）：需会员登录态，已停用账号返回 40302。
 */
@RestController
@RequestMapping("/me/avatar")
@RequiredArgsConstructor
public class MemberAvatarController {

    private final MemberAvatarService service;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<MemberAvatarDto.Avatar>> upload(
            @AuthenticationPrincipal MemberPrincipal principal,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.upload(principal, file)));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<MemberAvatarDto.Avatar>> remove(
            @AuthenticationPrincipal MemberPrincipal principal) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(service.remove(principal)));
    }
}
