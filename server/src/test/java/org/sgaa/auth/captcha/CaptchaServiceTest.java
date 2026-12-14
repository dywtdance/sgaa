package org.sgaa.auth.captcha;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class CaptchaServiceTest {

    private static final String ID = "a".repeat(32);
    private static final int[][] TRACK = {{0, 0}, {60, 30}, {140, 80}, {260, 112}, {380, 120}};

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RedisCounter counter = mock(RedisCounter.class);
    private final CaptchaService service = new CaptchaService(redis, counter);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
        when(counter.increment(anyString(), any(Duration.class))).thenReturn(1L);
    }

    @Test
    void createStoresOnlyTheAnswer() {
        CaptchaResponse r = service.create("10.0.0.2");

        assertEquals(320, r.width());
        assertEquals(160, r.height());
        assertEquals(56, r.pieceSize());
        assertTrue(r.background().startsWith("data:image/jpeg;base64,"));
        assertTrue(r.piece().startsWith("data:image/png;base64,"));
        assertEquals(120, r.expiresIn());
        ArgumentCaptor<String> answer = ArgumentCaptor.forClass(String.class);
        verify(values).set(eq("sgaa:captcha:" + r.captchaId()), answer.capture(), eq(CaptchaService.TTL));
        int x = Integer.parseInt(answer.getValue());
        assertTrue(x >= SliderPuzzle.MIN_X && x <= SliderPuzzle.MAX_X);
    }

    @Test
    void createIsRateLimitedPerIp() {
        when(counter.increment("sgaa:rate:captcha:10.0.0.2", Duration.ofMinutes(1))).thenReturn(31L);
        assertEquals(ErrorCode.TOO_MANY_REQUESTS,
                assertThrows(BizException.class, () -> service.create("10.0.0.2")).getErrorCode());
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void correctDragEarnsAOneTimePass() {
        when(values.getAndDelete("sgaa:captcha:" + ID)).thenReturn("122");

        CaptchaPass pass = service.check(ID, 120, TRACK, "10.0.0.2");

        assertEquals(120, pass.expiresIn());
        verify(values).set("sgaa:captcha-pass:" + pass.captchaToken(), "1", CaptchaService.PASS_TTL);

        when(values.getAndDelete("sgaa:captcha-pass:" + pass.captchaToken())).thenReturn("1", (String) null);
        assertDoesNotThrow(() -> service.verify(pass.captchaToken()));
        BizException reused = assertThrows(BizException.class, () -> service.verify(pass.captchaToken()));
        assertEquals(ErrorCode.CAPTCHA_INVALID, reused.getErrorCode());
        assertEquals("安全验证已失效，请重新验证", reused.getMessage());
    }

    @Test
    void missOrExpiredPuzzleIsRejected() {
        when(values.getAndDelete("sgaa:captcha:" + ID)).thenReturn("200");
        assertEquals("没有对准缺口，请再试一次",
                assertThrows(BizException.class, () -> service.check(ID, 120, TRACK, "10.0.0.2")).getMessage());

        when(values.getAndDelete("sgaa:captcha:" + ID)).thenReturn(null);
        assertEquals("验证已过期，请重新拖动",
                assertThrows(BizException.class, () -> service.check(ID, 120, TRACK, "10.0.0.2")).getMessage());
        assertThrows(BizException.class, () -> service.check("not-an-id", 120, TRACK, "10.0.0.2"));
        verify(values, never()).set(startsWith("sgaa:captcha-pass:"), anyString(), any(Duration.class));
    }

    @Test
    void checksAreRateLimitedPerIp() {
        when(counter.increment("sgaa:rate:captcha-check:10.0.0.2", Duration.ofMinutes(1))).thenReturn(31L);
        assertEquals(ErrorCode.TOO_MANY_REQUESTS,
                assertThrows(BizException.class, () -> service.check(ID, 120, TRACK, "10.0.0.2")).getErrorCode());
        verify(values, never()).getAndDelete(anyString());
    }

    @Test
    void malformedPassIsRejectedWithoutTouchingRedis() {
        assertThrows(BizException.class, () -> service.verify(null));
        assertThrows(BizException.class, () -> service.verify("A7K2"));
        verify(values, never()).getAndDelete(anyString());
    }
}
