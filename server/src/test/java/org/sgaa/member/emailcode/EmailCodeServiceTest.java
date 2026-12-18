package org.sgaa.member.emailcode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.token.TokenHashes;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.notify.rule.EmailCodeMail;
import org.sgaa.notify.service.MailService;

class EmailCodeServiceTest {

    private static final String EMAIL = "Li.Ming@Example.com";
    private static final String HASH = TokenHashes.sha256Hex("li.ming@example.com");
    private static final String CODE_KEY = "sgaa:email-code:bind:" + HASH;
    private static final String COOLDOWN_KEY = "sgaa:email-code-cooldown:" + HASH;
    private static final String CAPTCHA_TOKEN = "c".repeat(32);

    private final EmailCodeStore store = mock(EmailCodeStore.class);
    private final RedisCounter counter = mock(RedisCounter.class);
    private final CaptchaService captcha = mock(CaptchaService.class);
    private final MailService mail = mock(MailService.class);
    private final EmailCodeService service = new EmailCodeService(store, counter, captcha, mail);

    @BeforeEach
    void setUp() {
        when(counter.increment(anyString(), any(Duration.class))).thenReturn(1L);
    }

    @Test
    void sendStoresAFreshCodeAndMailsTheSameCode() {
        MemberAuthDto.EmailCodeSent sent = service.send(EmailCodePurpose.BIND, " " + EMAIL + " ", CAPTCHA_TOKEN, "10.0.0.2",
                null);

        assertEquals(60, sent.cooldown());
        assertEquals(600, sent.expiresIn());
        verify(captcha).verify(CAPTCHA_TOKEN);
        verify(store).startCooldown(COOLDOWN_KEY, EmailCodeService.COOLDOWN);
        verify(counter).increment("sgaa:rate:email-code:ip:10.0.0.2", EmailCodeService.IP_WINDOW);
        verify(counter).increment("sgaa:rate:email-code:email:" + HASH, EmailCodeService.EMAIL_WINDOW);

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        verify(store).save(eq(CODE_KEY), stored.capture(), eq(EmailCodeService.TTL));
        assertTrue(stored.getValue().matches("\\d{6}"));
        verify(mail).sendVerificationCode(EMAIL, stored.getValue(), "验证邮箱", EmailCodeMail.DEFAULT_IGNORE_HINT,
                MailService.TEMPLATE_VERIFY_CODE, EmailCodeService.TTL, null);
        assertFalse(CODE_KEY.contains("@"), "Redis 键名里不放邮箱原文");
    }

    @Test
    void badEmailIsRejectedBeforeTheCaptchaPassIsUsedUp() {
        assertEquals("请输入有效的邮箱地址", assertThrows(BizException.class,
                () -> service.send(EmailCodePurpose.BIND, "li.ming", CAPTCHA_TOKEN, "10.0.0.2", null)).getMessage());
        assertEquals("请填写邮箱", assertThrows(BizException.class,
                () -> service.send(EmailCodePurpose.BIND, " ", CAPTCHA_TOKEN, "10.0.0.2", null)).getMessage());
        verifyNoInteractions(captcha, store, mail);
    }

    @Test
    void wrongCaptchaSendsNothing() {
        doThrow(new BizException(ErrorCode.CAPTCHA_INVALID)).when(captcha).verify(any());
        assertEquals(ErrorCode.CAPTCHA_INVALID, assertThrows(BizException.class,
                () -> service.send(EmailCodePurpose.BIND, EMAIL, CAPTCHA_TOKEN, "10.0.0.2", null)).getErrorCode());
        verifyNoInteractions(store, mail);
    }

    @Test
    void cooldownAndRateLimits() {
        when(store.startCooldown(COOLDOWN_KEY, EmailCodeService.COOLDOWN)).thenReturn(42L);
        BizException e = assertThrows(BizException.class,
                () -> service.send(EmailCodePurpose.BIND, EMAIL, CAPTCHA_TOKEN, "10.0.0.2", null));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, e.getErrorCode());
        assertEquals("验证码已发送，请 42 秒后再获取", e.getMessage());

        when(store.startCooldown(COOLDOWN_KEY, EmailCodeService.COOLDOWN)).thenReturn(0L);
        when(counter.increment("sgaa:rate:email-code:ip:10.0.0.2", EmailCodeService.IP_WINDOW))
                .thenReturn((long) EmailCodeService.MAX_PER_IP + 1);
        assertEquals("获取验证码过于频繁，请稍后再试", assertThrows(BizException.class,
                () -> service.send(EmailCodePurpose.BIND, EMAIL, CAPTCHA_TOKEN, "10.0.0.2", null)).getMessage());

        when(counter.increment("sgaa:rate:email-code:email:" + HASH, EmailCodeService.EMAIL_WINDOW))
                .thenReturn((long) EmailCodeService.MAX_PER_EMAIL + 1);
        assertEquals("这个邮箱获取验证码的次数太多，请明天再试", assertThrows(BizException.class,
                () -> service.send(EmailCodePurpose.BIND, EMAIL, CAPTCHA_TOKEN, "10.0.0.3", null)).getMessage());

        verify(store, never()).save(anyString(), anyString(), any());
        verifyNoInteractions(mail);
    }

    @Test
    void failedMailDropsTheCodeAndTheCooldownSoTheUserCanRetry() {
        BizException failure = new BizException(ErrorCode.MAIL_SEND_FAILED);
        doThrow(failure).when(mail).sendVerificationCode(anyString(), anyString(), anyString(), anyString(), anyString(),
                any(), isNull());
        assertSame(failure, assertThrows(BizException.class,
                () -> service.send(EmailCodePurpose.BIND, EMAIL, CAPTCHA_TOKEN, "10.0.0.2", null)));
        verify(store).delete(CODE_KEY);
        verify(store).delete(COOLDOWN_KEY);
    }

    @Test
    void verifyChecksWithoutConsuming() {
        when(store.check(CODE_KEY, "012345", 5)).thenReturn(EmailCodeStore.MATCHED);
        service.verify(EmailCodePurpose.BIND, "li.ming@EXAMPLE.com", " 012345 ");
        verify(store, never()).delete(anyString());

        service.consume(EmailCodePurpose.BIND, EMAIL);
        verify(store).delete(CODE_KEY);
    }

    @Test
    void verifyFailures() {
        BizException malformed = assertThrows(BizException.class, () -> service.verify(EmailCodePurpose.BIND, EMAIL, "12345"));
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, malformed.getErrorCode());
        assertEquals("请输入邮箱收到的 6 位验证码", malformed.getMessage());
        assertThrows(BizException.class, () -> service.verify(EmailCodePurpose.BIND, EMAIL, null));
        verify(store, never()).check(anyString(), anyString(), anyInt());

        when(store.check(eq(CODE_KEY), anyString(), eq(5))).thenReturn(EmailCodeStore.MISSING);
        assertEquals("邮箱验证码已失效，请重新获取",
                assertThrows(BizException.class, () -> service.verify(EmailCodePurpose.BIND, EMAIL, "111111")).getMessage());

        when(store.check(eq(CODE_KEY), anyString(), eq(5))).thenReturn(2L);
        assertEquals("邮箱验证码错误，还可以再试 3 次",
                assertThrows(BizException.class, () -> service.verify(EmailCodePurpose.BIND, EMAIL, "111111")).getMessage());

        when(store.check(eq(CODE_KEY), anyString(), eq(5))).thenReturn(5L);
        assertEquals("邮箱验证码错误次数过多，请重新获取",
                assertThrows(BizException.class, () -> service.verify(EmailCodePurpose.BIND, EMAIL, "111111")).getMessage());
    }

    @Test
    void memberIdIsPassedToTheDeliveryRecord() {
        service.send(EmailCodePurpose.BIND, EMAIL, CAPTCHA_TOKEN, "10.0.0.2", 30L);
        verify(mail).sendVerificationCode(eq(EMAIL), anyString(), anyString(), anyString(),
                eq(MailService.TEMPLATE_VERIFY_CODE), any(), eq(30L));
        verify(store, never()).delete(anyString());
    }

    @Test
    void sendIfEligibleSkipsStorageAndMailWithoutRevealingIneligibility() {
        MemberAuthDto.EmailCodeSent sent = service.sendIfEligible(EmailCodePurpose.RESET_PASSWORD, EMAIL, CAPTCHA_TOKEN,
                "10.0.0.2", Optional::empty);
        assertEquals(60, sent.cooldown());
        assertEquals(600, sent.expiresIn());
        verify(captcha).verify(CAPTCHA_TOKEN);
        verify(store).startCooldown(COOLDOWN_KEY, EmailCodeService.COOLDOWN);
        verify(store, never()).save(anyString(), anyString(), any());
        verifyNoInteractions(mail);
    }

    @Test
    void sendIfEligibleHidesMailFailureBehindTheSameResponse() {
        String resetKey = "sgaa:email-code:reset-password:" + HASH;
        doThrow(new BizException(ErrorCode.MAIL_SEND_FAILED)).when(mail).sendVerificationCode(anyString(), anyString(),
                anyString(), anyString(), anyString(), any(), eq(30L));
        MemberAuthDto.EmailCodeSent failed = service.sendIfEligible(EmailCodePurpose.RESET_PASSWORD, EMAIL, CAPTCHA_TOKEN,
                "10.0.0.2", () -> Optional.of(30L));
        MemberAuthDto.EmailCodeSent skipped = service.sendIfEligible(EmailCodePurpose.RESET_PASSWORD, EMAIL, CAPTCHA_TOKEN,
                "10.0.0.2", Optional::empty);
        assertEquals(skipped, failed, "发信失败与不满足条件对调用方表现一致");
        verify(store).delete(resetKey);
        verify(store, never()).delete(COOLDOWN_KEY);
    }

    @Test
    void sendIfEligibleUsesResetPurposeKeyAndTemplate() {
        service.sendIfEligible(EmailCodePurpose.RESET_PASSWORD, EMAIL, CAPTCHA_TOKEN, "10.0.0.2", () -> Optional.of(30L));
        verify(store).save(eq("sgaa:email-code:reset-password:" + HASH), anyString(), eq(EmailCodeService.TTL));
        verify(mail).sendVerificationCode(eq(EMAIL), anyString(), eq("找回密码"), eq("你的密码不会被修改"),
                eq(MailService.TEMPLATE_PASSWORD_RESET), eq(EmailCodeService.TTL), eq(30L));
    }

    @Test
    void verifyAndConsumeCallsAtomicCheckAndDelete() {
        String resetKey = "sgaa:email-code:reset-password:" + HASH;
        when(store.checkAndDelete(resetKey, "654321", 5)).thenReturn(EmailCodeStore.MATCHED);
        service.verifyAndConsume(EmailCodePurpose.RESET_PASSWORD, " " + EMAIL + " ", " 654321 ");
        verify(store).checkAndDelete(resetKey, "654321", 5);
        verify(store, never()).check(anyString(), anyString(), anyInt());

        when(store.checkAndDelete(resetKey, "654321", 5)).thenReturn(EmailCodeStore.MISSING);
        assertEquals(ErrorCode.EMAIL_CODE_INVALID, assertThrows(BizException.class,
                () -> service.verifyAndConsume(EmailCodePurpose.RESET_PASSWORD, EMAIL, "654321")).getErrorCode());
    }
}
