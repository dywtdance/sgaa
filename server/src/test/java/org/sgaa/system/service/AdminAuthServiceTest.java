package org.sgaa.system.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.dto.ChangePasswordRequest;
import org.sgaa.auth.login.LoginAttemptGuard;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.auth.token.RefreshResult;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.sgaa.system.dto.AdminLoginRequest;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminAuthServiceTest {

    private static final PasswordEncoder ENCODER = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private static final String PASSWORD = "secret2026";
    private static final String PASSWORD_HASH = ENCODER.encode(PASSWORD);
    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.9", "JUnit");
    private static final LocalDateTime NOW = LocalDateTime.now(TestAuth.fixedClock());

    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final CaptchaService captchaService = mock(CaptchaService.class);
    private final RedisCounter counter = mock(RedisCounter.class);
    private final JwtTokenService jwtTokenService = TestAuth.jwtTokenService();
    private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
    private final AdminPrincipalService principalService = mock(AdminPrincipalService.class);
    private final OperationLogService operationLog = mock(OperationLogService.class);

    private final AdminAuthService service = new AdminAuthService(userMapper, ENCODER, captchaService,
            new LoginAttemptGuard(counter), jwtTokenService, refreshTokenService, principalService, operationLog,
            TestAuth.fixedClock());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(SysUser.class);
    }

    @Test
    void successfulLoginIssuesBothTokensAndResetsFailures() {
        when(userMapper.selectOne(any())).thenReturn(user("enabled", false, null));
        when(refreshTokenService.issue(TokenRealm.ADMIN, 3L, CLIENT)).thenReturn("refresh-raw");

        AuthTokens tokens = service.login(login(PASSWORD), CLIENT);

        assertEquals("refresh-raw", tokens.refreshToken());
        assertEquals(Optional.of(3L), jwtTokenService.verify(TokenRealm.ADMIN, tokens.accessToken().value()));
        assertFalse(tokens.mustChangePassword());
        verify(captchaService).verify("c".repeat(32), "A7K2");
        verify(counter).reset("sgaa:login-fail:admin:user:admin");
        verify(userMapper).update(isNull(), any());
        verify(operationLog).record(eq(3L), eq("auth"), eq("login"), isNull(), isNull(), isNull(), eq(CLIENT));
    }

    @Test
    void wrongPasswordAndUnknownUserLookTheSame() {
        when(counter.increment(anyString(), any())).thenReturn(1L);
        when(userMapper.selectOne(any())).thenReturn(user("enabled", false, null));
        BizException wrong = assertThrows(BizException.class, () -> service.login(login("wrong2026"), CLIENT));

        when(userMapper.selectOne(any())).thenReturn(null);
        BizException unknown = assertThrows(BizException.class, () -> service.login(login(PASSWORD), CLIENT));

        assertEquals(ErrorCode.LOGIN_FAILED, wrong.getErrorCode());
        assertEquals(wrong.getErrorCode(), unknown.getErrorCode());
        assertEquals(wrong.getMessage(), unknown.getMessage());
        verify(refreshTokenService, never()).issue(any(), any(Long.class), any());
    }

    @Test
    void lockedAccountIsRejectedBeforeCaptchaAndPassword() {
        when(counter.get("sgaa:login-fail:admin:user:admin")).thenReturn(5L);
        BizException e = assertThrows(BizException.class, () -> service.login(login(PASSWORD), CLIENT));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, e.getErrorCode());
        verify(captchaService, never()).verify(any(), any());
        verify(userMapper, never()).selectOne(any());
    }

    @Test
    void wrongCaptchaStopsBeforePasswordCheck() {
        doThrow(new BizException(ErrorCode.CAPTCHA_INVALID)).when(captchaService).verify(any(), any());
        BizException e = assertThrows(BizException.class, () -> service.login(login(PASSWORD), CLIENT));
        assertEquals(ErrorCode.CAPTCHA_INVALID, e.getErrorCode());
        verify(userMapper, never()).selectOne(any());
    }

    @Test
    void disabledAccountIsToldOnlyAfterCorrectPassword() {
        when(userMapper.selectOne(any())).thenReturn(user("disabled", false, null));
        assertEquals(ErrorCode.ACCOUNT_DISABLED,
                assertThrows(BizException.class, () -> service.login(login(PASSWORD), CLIENT)).getErrorCode());
        when(counter.increment(anyString(), any())).thenReturn(1L);
        assertEquals(ErrorCode.LOGIN_FAILED,
                assertThrows(BizException.class, () -> service.login(login("wrong2026"), CLIENT)).getErrorCode());
    }

    @Test
    void expiredTemporaryPasswordIsRejected() {
        when(userMapper.selectOne(any())).thenReturn(user("enabled", true, NOW.minusMinutes(1)));
        assertEquals(ErrorCode.TEMP_PASSWORD_EXPIRED,
                assertThrows(BizException.class, () -> service.login(login(PASSWORD), CLIENT)).getErrorCode());

        when(userMapper.selectOne(any())).thenReturn(user("enabled", true, NOW.plusHours(1)));
        assertTrue(service.login(login(PASSWORD), CLIENT).mustChangePassword());
    }

    @Test
    void refreshRejectsInvalidTokensAndDisabledAccounts() {
        when(refreshTokenService.rotate(TokenRealm.ADMIN, "bad", CLIENT))
                .thenReturn(new RefreshResult(RefreshResult.Status.INVALID, null, null));
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> service.refresh("bad", CLIENT)).getErrorCode());

        when(refreshTokenService.rotate(TokenRealm.ADMIN, "ok", CLIENT))
                .thenReturn(new RefreshResult(RefreshResult.Status.ROTATED, 3L, "next"));
        when(principalService.load(3L)).thenReturn(Optional.empty());
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> service.refresh("ok", CLIENT)).getErrorCode());
        verify(refreshTokenService).revokeAll(TokenRealm.ADMIN, 3L, RefreshTokenService.REASON_DISABLED);
    }

    @Test
    void refreshKeepsCookieWhenOnlyAccessTokenIsIssued() {
        when(refreshTokenService.rotate(TokenRealm.ADMIN, "ok", CLIENT))
                .thenReturn(new RefreshResult(RefreshResult.Status.ACCESS_ONLY, 3L, null));
        when(principalService.load(3L)).thenReturn(Optional.of(principal(true)));
        AuthTokens tokens = service.refresh("ok", CLIENT);
        assertEquals(null, tokens.refreshToken());
        assertTrue(tokens.mustChangePassword());
        assertNotNull(tokens.accessToken().value());
    }

    @Test
    void changePasswordChecksOldPasswordAndRules() {
        when(userMapper.selectById(3L)).thenReturn(user("enabled", true, null));
        AdminPrincipal me = principal(true);
        assertEquals("原密码不正确", assertThrows(BizException.class,
                () -> service.changePassword(me, new ChangePasswordRequest("nope2026", "newpass2026"), CLIENT)).getMessage());
        assertEquals("密码至少包含一个字母和一个数字", assertThrows(BizException.class,
                () -> service.changePassword(me, new ChangePasswordRequest(PASSWORD, "onlyletters"), CLIENT)).getMessage());
        assertEquals("新密码不能与原密码相同", assertThrows(BizException.class,
                () -> service.changePassword(me, new ChangePasswordRequest(PASSWORD, PASSWORD), CLIENT)).getMessage());
        verify(refreshTokenService, never()).revokeAll(any(), any(Long.class), any());
    }

    @Test
    void changePasswordRevokesOtherSessionsAndIssuesNewTokens() {
        when(userMapper.selectById(3L)).thenReturn(user("enabled", true, null));
        when(refreshTokenService.issue(TokenRealm.ADMIN, 3L, CLIENT)).thenReturn("fresh");
        AuthTokens tokens = service.changePassword(principal(true), new ChangePasswordRequest(PASSWORD, "newpass2026"), CLIENT);
        assertEquals("fresh", tokens.refreshToken());
        assertFalse(tokens.mustChangePassword());
        verify(refreshTokenService).revokeAll(TokenRealm.ADMIN, 3L, RefreshTokenService.REASON_PASSWORD_CHANGED);
        verify(userMapper).update(isNull(), any());
    }

    private static AdminLoginRequest login(String password) {
        return new AdminLoginRequest(" admin ", password, "c".repeat(32), "A7K2");
    }

    private static SysUser user(String status, boolean mustChange, LocalDateTime tempExpires) {
        SysUser u = new SysUser();
        u.setId(3L);
        u.setUsername("admin");
        u.setPasswordHash(PASSWORD_HASH);
        u.setRealName("测试管理员");
        u.setStatus(status);
        u.setMustChangePassword(mustChange);
        u.setTempPasswordExpiresAt(tempExpires);
        return u;
    }

    private static AdminPrincipal principal(boolean mustChange) {
        return new AdminPrincipal(3L, "admin", "测试管理员", mustChange, Set.of("member:view"));
    }
}
