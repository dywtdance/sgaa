package org.sgaa.wechat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sgaa.wechat.client.WechatHttp;
import org.sgaa.wechat.dto.WechatConfigDto;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import tools.jackson.databind.json.JsonMapper;

/** access_token 的缓存、换取与“测试连接”。微信接口用替身，AppID 与密钥均为虚构。 */
class WechatAccessTokenServiceTest {

    private static final WechatSettings SETTINGS = new WechatSettings("wx0123456789abcdef",
            "0123456789abcdef0123456789abcdef", "sgaaToken2026", null, "plain");
    private static final String KEY = "sgaa:wx:access-token:wx0123456789abcdef";

    private final WechatConfigService config = mock(WechatConfigService.class);
    private final WechatHttp http = mock(WechatHttp.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final WechatAccessTokenService service = new WechatAccessTokenService(config, http, redis,
            JsonMapper.builder().build());

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
        when(config.require()).thenReturn(SETTINGS);
        when(config.current()).thenReturn(Optional.of(SETTINGS));
    }

    @Test
    void cachedTokenIsReusedWithoutCallingWechat() {
        when(values.get(KEY)).thenReturn("cached-token");
        assertEquals("cached-token", service.token());
        verify(http, never()).get(anyString());
    }

    @Test
    void freshTokenIsCachedFiveMinutesShortOfItsLifetime() {
        when(http.get(contains("appid=wx0123456789abcdef"))).thenReturn("{\"access_token\":\"new-token\",\"expires_in\":7200}");
        assertEquals("new-token", service.token());
        verify(values).set(KEY, "new-token", Duration.ofSeconds(6900));
    }

    @Test
    void testReportsWechatErrorsWithAHint() {
        when(http.get(anyString())).thenReturn("{\"errcode\":40164,\"errmsg\":\"invalid ip 203.0.113.10, not in whitelist\"}");
        WechatConfigDto.TestResult r = service.test();
        assertFalse(r.ok());
        assertTrue(r.message().contains("40164"));
        assertTrue(r.hint().contains("白名单"));
        verify(redis).delete(KEY);

        when(http.get(anyString())).thenReturn("{\"access_token\":\"t\",\"expires_in\":7200}");
        assertTrue(service.test().ok());
    }

    @Test
    void configChangeDropsBothOldAndNewTokens() {
        service.onConfigChanged(new WechatConfigChangedEvent("wxaaaaaaaaaaaaaaaa", "wx0123456789abcdef"));
        verify(redis).delete("sgaa:wx:access-token:wxaaaaaaaaaaaaaaaa");
        verify(redis).delete(KEY);
    }

    @Test
    void notConfiguredIsReportedByTest() {
        when(config.current()).thenReturn(Optional.empty());
        assertFalse(service.test().ok());
        verify(http, never()).get(anyString());
    }
}
