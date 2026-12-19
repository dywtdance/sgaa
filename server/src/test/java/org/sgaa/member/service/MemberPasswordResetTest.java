package org.sgaa.member.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.entity.RefreshToken;
import org.sgaa.auth.login.LoginAttemptGuard;
import org.sgaa.auth.mapper.RefreshTokenMapper;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.auth.token.RefreshResult;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.emailcode.EmailCodePurpose;
import org.sgaa.member.emailcode.EmailCodeService;
import org.sgaa.member.emailcode.EmailCodeStore;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.notify.service.MailService;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

/**
 * 找回密码（邮箱验证码）全链路服务测试：使用真实的 MemberAuthService、EmailCodeService、RefreshTokenService、
 * LoginAttemptGuard 与 PasswordEncoder，配合可变时钟和线程安全的内存替身验证一次性、超时、重复、并发、限流与多端令牌失效。
 * 所有邮箱与密码均为虚构测试数据。
 */
class MemberPasswordResetTest {

    private static final PasswordEncoder ENCODER = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private static final String USERNAME = "liming2016";
    private static final String EMAIL = "liming@example.invalid";
    private static final String OLD_PASSWORD = "oldpass2026";
    private static final String NEW_PASSWORD = "newpass2027";
    private static final String CAPTCHA = "c".repeat(32);
    private static final ClientInfo DEVICE_A = new ClientInfo("10.0.1.1", "PhoneA");
    private static final ClientInfo DEVICE_B = new ClientInfo("10.0.1.2", "LaptopB");
    private static final Pattern EQ_COND = Pattern.compile("([a-z_]+)\\s*=\\s*#\\{ew\\.paramNameValuePairs\\.([^}]+)\\}");

    private MutableClock clock;
    private InMemoryEmailCodeStore codeStore;
    private InMemoryCounter counter;
    private InMemoryMemberTable memberTable;
    private InMemoryRefreshTokenTable tokenTable;
    private CaptchaService captchaService;
    private MailService mailService;
    private NotificationService notifications;
    private EmailCodeService emailCodeService;
    private RefreshTokenService refreshTokenService;
    private MemberAuthService authService;
    private final List<SentMail> sentMails = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(Member.class, RefreshToken.class);
    }

    @BeforeEach
    void setUp() {
        sentMails.clear();
        clock = new MutableClock(TestAuth.NOW, TestAuth.ZONE);
        codeStore = new InMemoryEmailCodeStore(clock);
        counter = new InMemoryCounter(clock);
        memberTable = new InMemoryMemberTable();
        tokenTable = new InMemoryRefreshTokenTable();
        captchaService = mock(CaptchaService.class);
        mailService = mock(MailService.class);
        notifications = mock(NotificationService.class);

        doAnswer(inv -> {
            sentMails.add(new SentMail(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3),
                    inv.getArgument(4), inv.getArgument(6)));
            return null;
        }).when(mailService).sendVerificationCode(anyString(), anyString(), anyString(), anyString(), anyString(),
                any(Duration.class), any());

        MemberMapper memberMapper = memberTable.asMock();
        RefreshTokenMapper refreshTokenMapper = tokenTable.asMock();
        MemberPrincipalService principalService = new MemberPrincipalService(memberMapper);
        JwtTokenService jwtTokenService = new JwtTokenService(TestAuth.properties(), clock, false);
        refreshTokenService = new RefreshTokenService(refreshTokenMapper, TestAuth.properties(), clock);
        emailCodeService = new EmailCodeService(codeStore, counter, captchaService, mailService);
        authService = new MemberAuthService(memberMapper, mock(MemberWechatMapper.class), ENCODER, captchaService,
                emailCodeService, counter, new LoginAttemptGuard(counter), jwtTokenService, refreshTokenService,
                principalService, notifications, mock(MemberAvatarResolver.class), clock);

        memberTable.add(member(1L, USERNAME, EMAIL, OLD_PASSWORD, "approved", LocalDateTime.now(clock).minusDays(10),
                false, null));
    }

    @Test
    void twoDevicesLoggedInResetRevokesAllOldTokensAndInvalidatesOldPassword() {
        // 设备 A 用登录名登录并轮换一次（保留宽限期内的旧令牌），设备 B 用邮箱登录
        AuthTokens devA1 = authService.login(new MemberAuthDto.LoginRequest(USERNAME, OLD_PASSWORD, CAPTCHA), DEVICE_A);
        clock.advance(Duration.ofSeconds(5));
        AuthTokens devA2 = authService.refresh(devA1.refreshToken(), DEVICE_A);
        AuthTokens devB = authService.login(new MemberAuthDto.LoginRequest(EMAIL, OLD_PASSWORD, CAPTCHA), DEVICE_B);

        // 其他会员与后台账号的令牌不应受影响
        memberTable.add(member(2L, "other2018", "other@example.invalid", "otherpass2026", "approved",
                LocalDateTime.now(clock).minusDays(5), false, null));
        AuthTokens otherMember = authService.login(new MemberAuthDto.LoginRequest("other2018", "otherpass2026", CAPTCHA),
                new ClientInfo("10.0.2.1", "Other"));
        String adminRefresh = refreshTokenService.issue(TokenRealm.ADMIN, 1L, new ClientInfo("10.0.2.2", "Admin"));

        String code = requestResetCode("  LiMing@Example.INVALID  ", DEVICE_A);
        assertEquals(1, sentMails.size());
        SentMail mail = sentMails.getFirst();
        assertEquals("找回密码", mail.action());
        assertEquals("你的密码不会被修改", mail.ignoreHint());
        assertEquals(MailService.TEMPLATE_PASSWORD_RESET, mail.templateCode());
        assertEquals(1L, mail.memberId());

        // 大小写不同也能重置
        MemberAuthDto.ResetPasswordRequest req = new MemberAuthDto.ResetPasswordRequest("LiMing@EXAMPLE.invalid",
                " " + code + " ", NEW_PASSWORD);
        assertEquals("ResetPasswordRequest[]", req.toString(), "toString 不能输出邮箱、验证码或新密码");
        authService.resetPassword(req, DEVICE_A);

        // 设备 A 的当前令牌、宽限期内旧令牌，以及设备 B 的令牌全部失效
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> authService.refresh(devA2.refreshToken(), DEVICE_A)).getErrorCode());
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> authService.refresh(devA1.refreshToken(), DEVICE_A)).getErrorCode());
        assertEquals(ErrorCode.UNAUTHORIZED,
                assertThrows(BizException.class, () -> authService.refresh(devB.refreshToken(), DEVICE_B)).getErrorCode());

        List<RefreshToken> member1Tokens = tokenTable.allFor(TokenRealm.MEMBER, 1L);
        assertFalse(member1Tokens.isEmpty());
        for (RefreshToken t : member1Tokens) {
            assertNotNull(t.getRevokedAt());
            assertEquals(RefreshTokenService.REASON_PASSWORD_RESET, t.getRevokeReason());
        }

        // 其他会员与后台账号仍可正常刷新
        assertNotNull(authService.refresh(otherMember.refreshToken(), new ClientInfo("10.0.2.1", "Other")).refreshToken());
        assertEquals(RefreshResult.Status.ROTATED,
                refreshTokenService.rotate(TokenRealm.ADMIN, adminRefresh, new ClientInfo("10.0.2.2", "Admin")).status());

        // 旧密码不能登录，新密码可用登录名或邮箱登录
        assertEquals(ErrorCode.LOGIN_FAILED, assertThrows(BizException.class,
                () -> authService.login(new MemberAuthDto.LoginRequest(USERNAME, OLD_PASSWORD, CAPTCHA), DEVICE_A))
                .getErrorCode());
        assertEquals(ErrorCode.LOGIN_FAILED, assertThrows(BizException.class,
                () -> authService.login(new MemberAuthDto.LoginRequest(EMAIL, OLD_PASSWORD, CAPTCHA), DEVICE_B))
                .getErrorCode());

        AuthTokens afterByUser = authService.login(new MemberAuthDto.LoginRequest(USERNAME, NEW_PASSWORD, CAPTCHA), DEVICE_A);
        AuthTokens afterByEmail = authService.login(new MemberAuthDto.LoginRequest(EMAIL, NEW_PASSWORD, CAPTCHA), DEVICE_B);
        assertFalse(afterByUser.mustChangePassword());
        assertNotNull(afterByEmail.accessToken().value());
        assertNotEquals(afterByUser.refreshToken(), afterByEmail.refreshToken());
    }

    @Test
    void codeIsOneTimeAndResendingInvalidatesThePreviousCode() {
        String first = requestResetCode(EMAIL, DEVICE_A);
        clock.advance(Duration.ofSeconds(60));
        String second = requestResetCode(EMAIL, DEVICE_A);

        // 旧验证码（若与新验证码不同）已失效
        if (!first.equals(second)) {
            assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                    () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, first, NEW_PASSWORD),
                            DEVICE_A)).getErrorCode());
        }

        authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, second, NEW_PASSWORD), DEVICE_A);

        // 复用同一验证码被拒绝
        BizException replay = assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, second, "another2028"),
                        DEVICE_A));
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, replay.getErrorCode());
        assertEquals("邮箱验证码已失效，请重新获取", replay.getMessage());
    }

    @Test
    void codeExpiresAtTenMinutesAndFiveWrongAttemptsInvalidateIt() {
        String code = requestResetCode(EMAIL, DEVICE_A);
        clock.advance(Duration.ofMinutes(10));
        BizException expired = assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, code, NEW_PASSWORD), DEVICE_A));
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, expired.getErrorCode());
        assertEquals("邮箱验证码已失效，请重新获取", expired.getMessage());

        // 9 分 59 秒仍有效
        String fresh = requestResetCode(EMAIL, DEVICE_A);
        clock.advance(Duration.ofMinutes(9).plusSeconds(59));
        String wrong = fresh.equals("000000") ? "111111" : "000000";
        for (int i = 1; i <= 4; i++) {
            BizException e = assertThrows(BizException.class,
                    () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, wrong, NEW_PASSWORD),
                            DEVICE_A));
            assertEquals("邮箱验证码错误，还可以再试 " + (5 - i) + " 次", e.getMessage());
        }
        BizException fifth = assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, wrong, NEW_PASSWORD),
                        DEVICE_A));
        assertEquals("邮箱验证码错误次数过多，请重新获取", fifth.getMessage());

        // 即使换回正确验证码也已作废
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, fresh, NEW_PASSWORD),
                        DEVICE_A)).getErrorCode());
    }

    @Test
    void bindAndResetCodesAreIsolatedByPurpose() {
        emailCodeService.send(EmailCodePurpose.BIND, EMAIL, CAPTCHA, DEVICE_A.ip(), null);
        String bindCode = sentMails.getLast().code();
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, bindCode, NEW_PASSWORD),
                        DEVICE_A)).getErrorCode());

        // 冷却期跨用途共用，避免交替刷信
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BizException.class,
                () -> authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA), DEVICE_A))
                .getErrorCode());

        clock.advance(Duration.ofSeconds(60));
        String resetCode = requestResetCode(EMAIL, DEVICE_A);
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> emailCodeService.verify(EmailCodePurpose.BIND, EMAIL, resetCode)).getErrorCode());
    }

    @Test
    void concurrentResetsAllowExactlyOneWinner() throws Exception {
        String code = requestResetCode(EMAIL, DEVICE_A);
        int threads = 8; // 小于单邮箱提交上限 10，确保失败均来自原子核销而非仅靠频控
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger codeRejected = new AtomicInteger();
        List<Throwable> unexpected = new CopyOnWriteArrayList<>();
        AtomicReference<String> winningPassword = new AtomicReference<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                String candidate = "NewPass2027x" + i;
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(5, TimeUnit.SECONDS);
                        authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, code, candidate), DEVICE_A);
                        succeeded.incrementAndGet();
                        winningPassword.set(candidate);
                    } catch (BizException e) {
                        if (e.getErrorCode() == ErrorCode.EMAIL_CODE_INVALID) {
                            codeRejected.incrementAndGet();
                        } else {
                            unexpected.add(e);
                        }
                    } catch (Throwable t) {
                        unexpected.add(t);
                    }
                });
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS));
        }

        assertTrue(unexpected.isEmpty(), () -> "意外异常: " + unexpected);
        assertEquals(1, succeeded.get());
        assertEquals(threads - 1, codeRejected.get());
        assertNotNull(winningPassword.get());
        assertTrue(ENCODER.matches(winningPassword.get(), memberTable.get(1L).getPasswordHash()));
        assertEquals(ErrorCode.LOGIN_FAILED, assertThrows(BizException.class,
                () -> authService.login(new MemberAuthDto.LoginRequest(USERNAME, OLD_PASSWORD, CAPTCHA), DEVICE_A))
                .getErrorCode());
        assertNotNull(authService.login(new MemberAuthDto.LoginRequest(USERNAME, winningPassword.get(), CAPTCHA), DEVICE_A));
    }

    @Test
    void concurrentSendAllowsExactlyOneMail() throws Exception {
        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rateLimited = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        start.await(5, TimeUnit.SECONDS);
                        authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA), DEVICE_A);
                        succeeded.incrementAndGet();
                    } catch (BizException e) {
                        if (e.getErrorCode() == ErrorCode.TOO_MANY_REQUESTS) {
                            rateLimited.incrementAndGet();
                        }
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        }

        assertEquals(1, succeeded.get());
        assertEquals(threads - 1, rateLimited.get());
        assertEquals(1, sentMails.size());
    }

    @Test
    void sendAndSubmitRateLimitsEnforceWindowsAndRecoverAfterExpiry() {
        // 冷却 60 秒
        authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA), DEVICE_A);
        BizException cooldown = assertThrows(BizException.class,
                () -> authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA), DEVICE_A));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, cooldown.getErrorCode());

        // 单邮箱 24 小时 10 次（已发 1 次）
        for (int i = 2; i <= 10; i++) {
            clock.advance(Duration.ofSeconds(61));
            authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA),
                    new ClientInfo("10.0.9." + i, "JUnit"));
        }
        clock.advance(Duration.ofSeconds(61));
        BizException emailLimit = assertThrows(BizException.class,
                () -> authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA),
                        new ClientInfo("10.0.9.99", "JUnit")));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, emailLimit.getErrorCode());
        assertEquals("这个邮箱获取验证码的次数太多，请明天再试", emailLimit.getMessage());

        // 单 IP 1 小时 20 次
        ClientInfo sharedIp = new ClientInfo("10.0.8.8", "JUnit");
        for (int i = 1; i <= 20; i++) {
            authService.sendPasswordResetCode(
                    new MemberAuthDto.EmailCodeRequest("u" + i + "@example.invalid", CAPTCHA), sharedIp);
        }
        BizException ipLimit = assertThrows(BizException.class,
                () -> authService.sendPasswordResetCode(
                        new MemberAuthDto.EmailCodeRequest("u21@example.invalid", CAPTCHA), sharedIp));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, ipLimit.getErrorCode());
        assertEquals("获取验证码过于频繁，请稍后再试", ipLimit.getMessage());

        // 窗口过期后恢复
        clock.advance(Duration.ofHours(1));
        authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest("u21@example.invalid", CAPTCHA), sharedIp);
        clock.advance(Duration.ofHours(23));
        authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA),
                new ClientInfo("10.0.9.100", "JUnit"));

        // 提交重置：单邮箱 15 分钟 10 次
        ClientInfo submitIp = new ClientInfo("10.0.7.1", "JUnit");
        for (int i = 0; i < MemberAuthService.MAX_RESET_SUBMIT_PER_EMAIL; i++) {
            assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                    () -> authService.resetPassword(
                            new MemberAuthDto.ResetPasswordRequest("nope@example.invalid", "000000", NEW_PASSWORD),
                            submitIp)).getErrorCode());
        }
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BizException.class,
                () -> authService.resetPassword(
                        new MemberAuthDto.ResetPasswordRequest("nope@example.invalid", "000000", NEW_PASSWORD),
                        submitIp)).getErrorCode());

        // 提交重置：单 IP 15 分钟 30 次（换邮箱继续尝试）
        ClientInfo floodIp = new ClientInfo("10.0.7.2", "JUnit");
        for (int i = 0; i < MemberAuthService.MAX_RESET_SUBMIT_PER_IP; i++) {
            String target = "a" + i + "@example.invalid";
            assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                    () -> authService.resetPassword(
                            new MemberAuthDto.ResetPasswordRequest(target, "000000", NEW_PASSWORD),
                            floodIp)).getErrorCode());
        }
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BizException.class,
                () -> authService.resetPassword(
                        new MemberAuthDto.ResetPasswordRequest("extra@example.invalid", "000000", NEW_PASSWORD),
                        floodIp)).getErrorCode());

        // 15 分钟后恢复
        clock.advance(MemberAuthService.RESET_SUBMIT_WINDOW);
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> authService.resetPassword(
                        new MemberAuthDto.ResetPasswordRequest("extra@example.invalid", "000000", NEW_PASSWORD),
                        floodIp)).getErrorCode());
    }

    @Test
    void unknownAndUnverifiedEmailsReturnSameResponseWithoutSendingMail() {
        memberTable.add(member(3L, "unverified", "pending@example.invalid", "secret2026", "pending", null, false, null));

        MemberAuthDto.EmailCodeSent unknown = authService.sendPasswordResetCode(
                new MemberAuthDto.EmailCodeRequest("nobody@example.invalid", CAPTCHA), DEVICE_A);
        MemberAuthDto.EmailCodeSent unverified = authService.sendPasswordResetCode(
                new MemberAuthDto.EmailCodeRequest("pending@example.invalid", CAPTCHA), DEVICE_A);

        assertEquals(60, unknown.cooldown());
        assertEquals(600, unknown.expiresIn());
        assertEquals(unknown, unverified);
        assertTrue(sentMails.isEmpty());

        // 未注册邮箱同样受冷却限制，避免通过再次请求探测
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BizException.class,
                () -> authService.sendPasswordResetCode(
                        new MemberAuthDto.EmailCodeRequest("nobody@example.invalid", CAPTCHA), DEVICE_A)).getErrorCode());

        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> authService.resetPassword(
                        new MemberAuthDto.ResetPasswordRequest("pending@example.invalid", "123456", NEW_PASSWORD),
                        DEVICE_A)).getErrorCode());
        assertTrue(ENCODER.matches("secret2026", memberTable.get(3L).getPasswordHash()));
    }

    @Test
    void passwordRulesDoNotLeakAccountInfoWithoutAValidCode() {
        String code = requestResetCode(EMAIL, DEVICE_A);
        String wrong = code.equals("000000") ? "111111" : "000000";

        // 弱密码与格式错误不消耗验证码
        assertEquals(ErrorCode.BAD_REQUEST, assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, code, "short1"), DEVICE_A))
                .getErrorCode());
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, "12", NEW_PASSWORD), DEVICE_A))
                .getErrorCode());

        // 错误验证码 + 与登录名/原密码相同的密码：只能报验证码错误，不能泄露账号信息
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, wrong, USERNAME), DEVICE_A))
                .getErrorCode());
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, wrong, OLD_PASSWORD),
                        DEVICE_A)).getErrorCode());

        // 正确验证码 + 与登录名相同：拒绝并保持原密码与原登录态
        AuthTokens session = authService.login(new MemberAuthDto.LoginRequest(USERNAME, OLD_PASSWORD, CAPTCHA), DEVICE_A);
        BizException sameUser = assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, code, USERNAME), DEVICE_A));
        assertEquals(ErrorCode.BAD_REQUEST, sameUser.getErrorCode());
        assertTrue(sameUser.getMessage().contains("不能与登录名相同"));
        assertTrue(ENCODER.matches(OLD_PASSWORD, memberTable.get(1L).getPasswordHash()));
        verify(notifications, never()).expireTempPasswords(1L);
        assertNotNull(authService.refresh(session.refreshToken(), DEVICE_A).refreshToken());

        // 正确验证码 + 与原密码相同：同样拒绝
        clock.advance(Duration.ofSeconds(60));
        String code2 = requestResetCode(EMAIL, DEVICE_A);
        BizException sameOld = assertThrows(BizException.class,
                () -> authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, code2, OLD_PASSWORD),
                        DEVICE_A));
        assertEquals(ErrorCode.BAD_REQUEST, sameOld.getErrorCode());
        assertTrue(sameOld.getMessage().contains("不能与原密码相同"));
    }

    @Test
    void resetClearsLoginLockoutAndExpiredTempPassword() {
        Member m = memberTable.get(1L);
        m.setMustChangePassword(true);
        m.setTempPasswordExpiresAt(LocalDateTime.now(clock).minusHours(1));

        for (int i = 0; i < LoginAttemptGuard.MAX_FAILURES_PER_ACCOUNT; i++) {
            assertThrows(BizException.class,
                    () -> authService.login(new MemberAuthDto.LoginRequest(USERNAME, "wrong2026", CAPTCHA), DEVICE_A));
            assertThrows(BizException.class,
                    () -> authService.login(new MemberAuthDto.LoginRequest(EMAIL, "wrong2026", CAPTCHA), DEVICE_A));
        }
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BizException.class,
                () -> authService.login(new MemberAuthDto.LoginRequest(USERNAME, OLD_PASSWORD, CAPTCHA), DEVICE_A))
                .getErrorCode());

        String code = requestResetCode(EMAIL, DEVICE_A);
        authService.resetPassword(new MemberAuthDto.ResetPasswordRequest(EMAIL, code, NEW_PASSWORD), DEVICE_A);

        assertFalse(Boolean.TRUE.equals(m.getMustChangePassword()));
        assertNull(m.getTempPasswordExpiresAt());
        verify(notifications).expireTempPasswords(1L);

        // 重置后立即可用新密码登录，不再被旧失败次数锁定
        AuthTokens tokens = authService.login(new MemberAuthDto.LoginRequest(USERNAME, NEW_PASSWORD, CAPTCHA), DEVICE_A);
        assertFalse(tokens.mustChangePassword());
        assertNotNull(authService.login(new MemberAuthDto.LoginRequest(EMAIL, NEW_PASSWORD, CAPTCHA), DEVICE_A));
    }

    @Test
    void pendingAndRejectedMembersCanResetWithoutChangingStatus() {
        memberTable.add(member(4L, "pending2024", "p24@example.invalid", "initpass2024", "pending",
                LocalDateTime.now(clock).minusDays(1), false, null));
        String code = requestResetCode("p24@example.invalid", DEVICE_A);
        authService.resetPassword(new MemberAuthDto.ResetPasswordRequest("p24@example.invalid", code, "nextpass2024"),
                DEVICE_A);
        assertEquals("pending", memberTable.get(4L).getStatus());
        assertTrue(ENCODER.matches("nextpass2024", memberTable.get(4L).getPasswordHash()));
    }

    @Test
    void mailFailureLooksLikeSuccessAndKeepsCooldownLikeUnknownEmail() {
        doThrow(new BizException(ErrorCode.MAIL_SEND_FAILED, "邮件服务未配置"))
                .when(mailService).sendVerificationCode(anyString(), anyString(), anyString(), anyString(), anyString(),
                        any(Duration.class), any());
        // 发信失败不能返回 503：否则只有已注册邮箱会失败，可以据此探测邮箱是否注册
        MemberAuthDto.EmailCodeSent failed = authService.sendPasswordResetCode(
                new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA), DEVICE_A);
        MemberAuthDto.EmailCodeSent unknown = authService.sendPasswordResetCode(
                new MemberAuthDto.EmailCodeRequest("nobody@example.invalid", CAPTCHA), DEVICE_A);
        assertEquals(unknown, failed);
        // 冷却照常生效，与不存在的邮箱一致
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, assertThrows(BizException.class,
                () -> authService.sendPasswordResetCode(new MemberAuthDto.EmailCodeRequest(EMAIL, CAPTCHA), DEVICE_A))
                .getErrorCode());
        clock.advance(Duration.ofSeconds(60));

        doAnswer(inv -> {
            sentMails.add(new SentMail(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2), inv.getArgument(3),
                    inv.getArgument(4), inv.getArgument(6)));
            return null;
        }).when(mailService).sendVerificationCode(anyString(), anyString(), anyString(), anyString(), anyString(),
                any(Duration.class), any());
        String code = requestResetCode(EMAIL, DEVICE_A);
        assertEquals(6, code.length());
    }

    private String requestResetCode(String email, ClientInfo client) {
        int before = sentMails.size();
        MemberAuthDto.EmailCodeSent sent = authService.sendPasswordResetCode(
                new MemberAuthDto.EmailCodeRequest(email, CAPTCHA), client);
        assertEquals(60, sent.cooldown());
        assertEquals(600, sent.expiresIn());
        assertEquals(before + 1, sentMails.size());
        return sentMails.getLast().code();
    }

    private static Member member(long id, String username, String email, String rawPassword, String status,
            LocalDateTime emailVerifiedAt, boolean mustChange, LocalDateTime tempExpiresAt) {
        Member m = new Member();
        m.setId(id);
        m.setUsername(username);
        m.setNickname("测试校友" + id);
        m.setRealName("测试校友" + id);
        m.setGradYear(2016);
        m.setMajor("计算机系");
        m.setEmail(email);
        m.setEmailVerifiedAt(emailVerifiedAt);
        m.setPasswordHash(ENCODER.encode(rawPassword));
        m.setStatus(status);
        m.setMustChangePassword(mustChange);
        m.setTempPasswordExpiresAt(tempExpiresAt);
        return m;
    }

    private record SentMail(String to, String code, String action, String ignoreHint, String templateCode, Long memberId) {
    }

    private static final class MutableClock extends Clock {
        private final ZoneId zone;
        private Instant instant;

        MutableClock(Instant initial, ZoneId zone) {
            this.instant = initial;
            this.zone = zone;
        }

        synchronized void advance(Duration d) {
            instant = instant.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant(), zone);
        }

        @Override
        public synchronized Instant instant() {
            return instant;
        }
    }

    private static final class InMemoryEmailCodeStore extends EmailCodeStore {
        private record Entry(String code, int fails, Instant expiresAt) {
        }

        private final Clock clock;
        private final Map<String, Entry> codes = new HashMap<>();
        private final Map<String, Instant> cooldowns = new HashMap<>();

        InMemoryEmailCodeStore(Clock clock) {
            super(null);
            this.clock = clock;
        }

        @Override
        public synchronized void save(String key, String code, Duration ttl) {
            codes.put(key, new Entry(code, 0, clock.instant().plus(ttl)));
        }

        @Override
        public synchronized long check(String key, String code, int maxFailures) {
            return evaluate(key, code, maxFailures, false);
        }

        @Override
        public synchronized long checkAndDelete(String key, String code, int maxFailures) {
            return evaluate(key, code, maxFailures, true);
        }

        private long evaluate(String key, String code, int maxFailures, boolean deleteOnMatch) {
            Entry e = codes.get(key);
            if (e == null || !clock.instant().isBefore(e.expiresAt())) {
                codes.remove(key);
                return MISSING;
            }
            if (e.code().equals(code)) {
                if (deleteOnMatch) {
                    codes.remove(key);
                }
                return MATCHED;
            }
            int next = e.fails() + 1;
            if (next >= maxFailures) {
                codes.remove(key);
            } else {
                codes.put(key, new Entry(e.code(), next, e.expiresAt()));
            }
            return next;
        }

        @Override
        public synchronized void delete(String key) {
            codes.remove(key);
            cooldowns.remove(key);
        }

        @Override
        public synchronized long startCooldown(String key, Duration cooldown) {
            Instant now = clock.instant();
            Instant until = cooldowns.get(key);
            if (until != null && now.isBefore(until)) {
                long left = Duration.between(now, until).toSeconds();
                return Math.max(1, left);
            }
            cooldowns.put(key, now.plus(cooldown));
            return 0;
        }
    }

    private static final class InMemoryCounter extends RedisCounter {
        private record Bucket(long count, Instant expiresAt) {
        }

        private final Clock clock;
        private final Map<String, Bucket> buckets = new HashMap<>();

        InMemoryCounter(Clock clock) {
            super(null);
            this.clock = clock;
        }

        @Override
        public synchronized long increment(String key, Duration window) {
            Instant now = clock.instant();
            Bucket b = buckets.get(key);
            if (b == null || !now.isBefore(b.expiresAt())) {
                buckets.put(key, new Bucket(1, now.plus(window)));
                return 1;
            }
            long next = b.count() + 1;
            buckets.put(key, new Bucket(next, b.expiresAt()));
            return next;
        }

        @Override
        public synchronized long get(String key) {
            Bucket b = buckets.get(key);
            if (b == null || !clock.instant().isBefore(b.expiresAt())) {
                buckets.remove(key);
                return 0;
            }
            return b.count();
        }

        @Override
        public synchronized void reset(String key) {
            buckets.remove(key);
        }
    }

    private static Map<String, Object> parseAssignments(String sql, Map<String, Object> params) {
        Map<String, Object> values = new HashMap<>();
        if (sql == null) {
            return values;
        }
        Matcher m = EQ_COND.matcher(sql);
        while (m.find()) {
            values.put(m.group(1), params.get(m.group(2)));
        }
        return values;
    }

    private static final class InMemoryMemberTable {
        private final Map<Long, Member> rows = new HashMap<>();

        synchronized void add(Member m) {
            rows.put(m.getId(), m);
        }

        synchronized Member get(long id) {
            return rows.get(id);
        }

        @SuppressWarnings("unchecked")
        MemberMapper asMock() {
            MemberMapper mapper = mock(MemberMapper.class);
            when(mapper.selectById(any(Long.class))).thenAnswer(inv -> get(inv.getArgument(0)));
            when(mapper.selectOne(any())).thenAnswer(inv -> {
                AbstractWrapper<Member, ?, ?> w = inv.getArgument(0);
                String sql = w.getSqlSegment();
                Map<String, Object> cond = parseAssignments(sql, w.getParamNameValuePairs());
                boolean requireVerified = sql.contains("email_verified_at IS NOT NULL");
                synchronized (InMemoryMemberTable.this) {
                    return rows.values().stream().filter(m -> {
                        if (cond.containsKey("id") && !cond.get("id").equals(m.getId())) {
                            return false;
                        }
                        if (cond.containsKey("username")
                                && !String.valueOf(cond.get("username")).equalsIgnoreCase(m.getUsername())) {
                            return false;
                        }
                        if (cond.containsKey("email")) {
                            String expected = String.valueOf(cond.get("email")).toLowerCase(Locale.ROOT);
                            if (m.getEmail() == null || !expected.equals(m.getEmail().toLowerCase(Locale.ROOT))) {
                                return false;
                            }
                        }
                        return !requireVerified || m.getEmailVerifiedAt() != null;
                    }).findFirst().orElse(null);
                }
            });
            when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenAnswer(inv -> {
                LambdaUpdateWrapper<Member> w = inv.getArgument(1);
                Map<String, Object> set = parseAssignments(w.getSqlSet(), w.getParamNameValuePairs());
                Map<String, Object> cond = parseAssignments(w.getSqlSegment(), w.getParamNameValuePairs());
                synchronized (InMemoryMemberTable.this) {
                    Member m = rows.get(cond.get("id"));
                    if (m == null) {
                        return 0;
                    }
                    if (set.containsKey("password_hash")) {
                        m.setPasswordHash((String) set.get("password_hash"));
                    }
                    if (set.containsKey("must_change_password")) {
                        m.setMustChangePassword((Boolean) set.get("must_change_password"));
                    }
                    if (set.containsKey("temp_password_expires_at")) {
                        m.setTempPasswordExpiresAt((LocalDateTime) set.get("temp_password_expires_at"));
                    }
                    if (set.containsKey("last_login_time")) {
                        m.setLastLoginTime((LocalDateTime) set.get("last_login_time"));
                    }
                    if (set.containsKey("update_time")) {
                        m.setUpdateTime((LocalDateTime) set.get("update_time"));
                    }
                    return 1;
                }
            });
            return mapper;
        }
    }

    private static final class InMemoryRefreshTokenTable {
        private final AtomicLong seq = new AtomicLong(1);
        private final List<RefreshToken> rows = new ArrayList<>();

        synchronized List<RefreshToken> allFor(TokenRealm realm, long subjectId) {
            return rows.stream()
                    .filter(t -> realm.code().equals(t.getSubjectType()) && Long.valueOf(subjectId).equals(t.getSubjectId()))
                    .toList();
        }

        @SuppressWarnings("unchecked")
        RefreshTokenMapper asMock() {
            RefreshTokenMapper mapper = mock(RefreshTokenMapper.class);
            when(mapper.insert(any(RefreshToken.class))).thenAnswer(inv -> {
                RefreshToken t = inv.getArgument(0);
                synchronized (InMemoryRefreshTokenTable.this) {
                    t.setId(seq.getAndIncrement());
                    rows.add(t);
                }
                return 1;
            });
            when(mapper.selectById(any(Long.class))).thenAnswer(inv -> {
                Long id = inv.getArgument(0);
                synchronized (InMemoryRefreshTokenTable.this) {
                    return rows.stream().filter(t -> id.equals(t.getId())).findFirst().orElse(null);
                }
            });
            when(mapper.selectOne(any())).thenAnswer(inv -> {
                AbstractWrapper<RefreshToken, ?, ?> w = inv.getArgument(0);
                Map<String, Object> cond = parseAssignments(w.getSqlSegment(), w.getParamNameValuePairs());
                synchronized (InMemoryRefreshTokenTable.this) {
                    return rows.stream()
                            .filter(t -> !cond.containsKey("token_hash") || cond.get("token_hash").equals(t.getTokenHash()))
                            .findFirst()
                            .orElse(null);
                }
            });
            when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenAnswer(inv -> {
                LambdaUpdateWrapper<RefreshToken> w = inv.getArgument(1);
                String where = w.getSqlSegment();
                Map<String, Object> set = parseAssignments(w.getSqlSet(), w.getParamNameValuePairs());
                Map<String, Object> cond = parseAssignments(where, w.getParamNameValuePairs());
                boolean needUnused = where.contains("used_at IS NULL");
                boolean needUnrevoked = where.contains("revoked_at IS NULL");
                int updated = 0;
                synchronized (InMemoryRefreshTokenTable.this) {
                    for (RefreshToken t : rows) {
                        if (cond.containsKey("id") && !cond.get("id").equals(t.getId())) {
                            continue;
                        }
                        if (cond.containsKey("subject_type") && !cond.get("subject_type").equals(t.getSubjectType())) {
                            continue;
                        }
                        if (cond.containsKey("subject_id") && !cond.get("subject_id").equals(t.getSubjectId())) {
                            continue;
                        }
                        if (cond.containsKey("family_id") && !cond.get("family_id").equals(t.getFamilyId())) {
                            continue;
                        }
                        if (needUnused && t.getUsedAt() != null) {
                            continue;
                        }
                        if (needUnrevoked && t.getRevokedAt() != null) {
                            continue;
                        }
                        if (set.containsKey("used_at")) {
                            t.setUsedAt((LocalDateTime) set.get("used_at"));
                        }
                        if (set.containsKey("revoked_at")) {
                            t.setRevokedAt((LocalDateTime) set.get("revoked_at"));
                        }
                        if (set.containsKey("revoke_reason")) {
                            t.setRevokeReason((String) set.get("revoke_reason"));
                        }
                        updated++;
                    }
                }
                return updated;
            });
            return mapper;
        }
    }
}
