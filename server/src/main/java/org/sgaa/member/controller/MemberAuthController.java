package org.sgaa.member.controller;

import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.captcha.CaptchaResponse;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.dto.ChangePasswordRequest;
import org.sgaa.auth.dto.TokenResponse;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.web.RefreshCookies;
import org.sgaa.auth.web.SameOriginGuard;
import org.sgaa.common.ApiResponse;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberApplicationService;
import org.sgaa.member.service.MemberAuthService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 前台登录态与认证申请（/api/auth）。captcha、login、refresh、logout、apply 不需要登录（config.SecurityConfig），
 * me、password 需要；临时密码改密前也能访问 me、password、logout。
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class MemberAuthController {

    private static final TokenRealm REALM = TokenRealm.MEMBER;

    private final MemberAuthService authService;
    private final MemberApplicationService applicationService;
    private final CaptchaService captchaService;
    private final RefreshCookies cookies;

    @GetMapping("/captcha")
    public ResponseEntity<ApiResponse<CaptchaResponse>> captcha(HttpServletRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(captchaService.create(ClientInfo.of(request).ip())));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<TokenResponse>> login(@Valid @RequestBody MemberAuthDto.LoginRequest body,
            HttpServletRequest request) {
        SameOriginGuard.check(request);
        AuthTokens tokens = authService.login(body, ClientInfo.of(request));
        return withTokens(tokens, cookies.issue(REALM, tokens.refreshToken()));
    }

    /** 提交认证申请，成功后直接登录（待审核）。 */
    @PostMapping("/apply")
    public ResponseEntity<ApiResponse<TokenResponse>> apply(@Valid @RequestBody MemberAuthDto.ApplyRequest body,
            HttpServletRequest request) {
        SameOriginGuard.check(request);
        AuthTokens tokens = applicationService.apply(body, ClientInfo.of(request));
        return withTokens(tokens, cookies.issue(REALM, tokens.refreshToken()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> refresh(HttpServletRequest request) {
        SameOriginGuard.check(request);
        AuthTokens tokens;
        try {
            tokens = authService.refresh(cookies.read(request, REALM), ClientInfo.of(request));
        } catch (BizException e) {
            if (e.getErrorCode() != ErrorCode.UNAUTHORIZED) {
                throw e;
            }
            return ResponseEntity.status(e.getErrorCode().httpStatus())
                    .header(HttpHeaders.SET_COOKIE, cookies.expire(REALM).toString())
                    .body(ApiResponse.fail(e.getErrorCode(), e.getMessage()));
        }
        return withTokens(tokens, tokens.refreshToken() == null ? null : cookies.issue(REALM, tokens.refreshToken()));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest request) {
        SameOriginGuard.check(request);
        authService.logout(cookies.read(request, REALM));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.expire(REALM).toString())
                .body(ApiResponse.ok());
    }

    @GetMapping("/me")
    public ApiResponse<MemberAuthDto.Me> me(@AuthenticationPrincipal MemberPrincipal principal) {
        return ApiResponse.ok(authService.me(principal));
    }

    @PostMapping("/password")
    public ResponseEntity<ApiResponse<TokenResponse>> changePassword(@AuthenticationPrincipal MemberPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest body, HttpServletRequest request) {
        SameOriginGuard.check(request);
        AuthTokens tokens = authService.changePassword(principal, body, ClientInfo.of(request));
        return withTokens(tokens, cookies.issue(REALM, tokens.refreshToken()));
    }

    private static ResponseEntity<ApiResponse<TokenResponse>> withTokens(AuthTokens tokens, ResponseCookie cookie) {
        TokenResponse body = new TokenResponse(tokens.accessToken().value(), tokens.accessToken().expiresIn(),
                tokens.mustChangePassword());
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (cookie != null) {
            builder.header(HttpHeaders.SET_COOKIE, cookie.toString());
        }
        return builder.body(ApiResponse.ok(body));
    }
}
