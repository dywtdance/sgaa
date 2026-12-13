package org.sgaa.system.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.dto.ChangePasswordRequest;
import org.sgaa.auth.login.LoginAttemptGuard;
import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.auth.token.RefreshResult;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.system.dto.AdminLoginRequest;
import org.sgaa.system.dto.AdminMeResponse;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.rule.MenuTree;
import org.sgaa.system.rule.SysConstants;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 后台登录、刷新、退出、改密。
 *
 * <p>登录顺序：失败次数是否超限 → 验证码（用一次即作废）→ 账号与密码 → 账号状态 → 临时密码是否过期。
 * 账号不存在和密码错误给同样的提示，且账号不存在时也做一次密码哈希比对，响应时间一致，无法据此探测账号。
 * 账号停用只在密码正确时才告知。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private static final TokenRealm REALM = TokenRealm.ADMIN;

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final CaptchaService captchaService;
    private final LoginAttemptGuard attemptGuard;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final AdminPrincipalService principalService;
    private final OperationLogService operationLog;
    private final Clock clock;

    private volatile String dummyHash;

    public AuthTokens login(AdminLoginRequest request, ClientInfo client) {
        String username = request.username().trim();
        attemptGuard.checkAllowed(REALM, username, client.ip());
        captchaService.verify(request.captchaId(), request.captchaCode());

        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        boolean matched = passwordEncoder.matches(request.password(), user == null ? dummyHash() : user.getPasswordHash());
        if (user == null || !matched) {
            log.info("后台登录失败 username={} ip={} reason={}", username, client.ip(), user == null ? "no_user" : "bad_password");
            throw attemptGuard.recordFailure(REALM, username, client.ip());
        }
        if (!SysConstants.STATUS_ENABLED.equals(user.getStatus())) {
            log.info("后台登录被拒：账号已停用 userId={} ip={}", user.getId(), client.ip());
            throw new BizException(ErrorCode.ACCOUNT_DISABLED, "账号已停用，如有疑问请联系超级管理员");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        boolean mustChange = Boolean.TRUE.equals(user.getMustChangePassword());
        if (mustChange && user.getTempPasswordExpiresAt() != null && !now.isBefore(user.getTempPasswordExpiresAt())) {
            log.info("后台登录被拒：临时密码已过期 userId={}", user.getId());
            throw new BizException(ErrorCode.TEMP_PASSWORD_EXPIRED);
        }
        attemptGuard.reset(REALM, username);
        // 记最近登录；update_time 显式保持原值，它只反映账号资料被谁、何时改过
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .set(SysUser::getLastLoginTime, now)
                .set(SysUser::getLastLoginIp, client.ip())
                .setSql("update_time = update_time")
                .eq(SysUser::getId, user.getId()));
        operationLog.record(user.getId(), "auth", "login", null, null, null, client);
        log.info("后台登录成功 userId={} ip={}", user.getId(), client.ip());
        return issue(user.getId(), mustChange, client);
    }

    /** 用 refresh token 换新的 access token。无效时抛出 401，控制器据此清除 Cookie。 */
    public AuthTokens refresh(String refreshToken, ClientInfo client) {
        RefreshResult result = refreshTokenService.rotate(REALM, refreshToken, client);
        if (!result.isValid()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "登录已过期，请重新登录");
        }
        long userId = result.subjectId();
        AdminPrincipal principal = principalService.load(userId).orElse(null);
        if (principal == null) {
            refreshTokenService.revokeAll(REALM, userId, RefreshTokenService.REASON_DISABLED);
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号已停用或不存在");
        }
        return new AuthTokens(jwtTokenService.issue(REALM, userId), result.newRefreshToken(), principal.mustChangePassword());
    }

    public void logout(String refreshToken) {
        refreshTokenService.revokeByToken(REALM, refreshToken, RefreshTokenService.REASON_LOGOUT);
    }

    public AdminMeResponse me(AdminPrincipal principal) {
        MenuTree.Result menus = principalService.menus(principal.id());
        List<String> permissions = principal.permissions().stream().sorted().toList();
        return new AdminMeResponse(principal.id(), principal.username(), principal.realName(),
                principal.mustChangePassword(), permissions, menus.sidebar(), menus.routeNames());
    }

    /**
     * 修改自己的密码：作废该账号的全部 refresh token（其他设备需重新登录），并为当前设备签发新令牌。
     */
    @Transactional
    public AuthTokens changePassword(AdminPrincipal principal, ChangePasswordRequest request, ClientInfo client) {
        SysUser user = userMapper.selectById(principal.id());
        if (user == null || !passwordEncoder.matches(request.oldPassword(), user.getPasswordHash())) {
            throw BizException.badRequest("原密码不正确");
        }
        String error = CredentialRules.checkPassword(request.newPassword(), user.getUsername());
        if (error != null) {
            throw BizException.badRequest(error);
        }
        if (request.newPassword().equals(request.oldPassword())) {
            throw BizException.badRequest("新密码不能与原密码相同");
        }
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .set(SysUser::getPasswordHash, passwordEncoder.encode(request.newPassword()))
                .set(SysUser::getMustChangePassword, false)
                .set(SysUser::getTempPasswordExpiresAt, null)
                .set(SysUser::getUpdateUser, user.getId())
                .set(SysUser::getUpdateTime, LocalDateTime.now(clock))
                .eq(SysUser::getId, user.getId()));
        refreshTokenService.revokeAll(REALM, user.getId(), RefreshTokenService.REASON_PASSWORD_CHANGED);
        operationLog.record(user.getId(), "auth", "change_password", "sys_user", user.getId(), null, client);
        log.info("后台账号已修改密码 userId={}", user.getId());
        return issue(user.getId(), false, client);
    }

    private AuthTokens issue(long userId, boolean mustChangePassword, ClientInfo client) {
        return new AuthTokens(jwtTokenService.issue(REALM, userId),
                refreshTokenService.issue(REALM, userId, client), mustChangePassword);
    }

    /** 账号不存在时用来比对的哈希，保证响应时间与“密码错误”一致。 */
    private String dummyHash() {
        String hash = dummyHash;
        if (hash == null) {
            hash = passwordEncoder.encode(UUID.randomUUID().toString());
            dummyHash = hash;
        }
        return hash;
    }
}
