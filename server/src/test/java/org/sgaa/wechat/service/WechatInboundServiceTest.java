package org.sgaa.wechat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.support.TestAuth;
import org.sgaa.wechat.rule.WechatMessageCrypto;
import org.sgaa.wechat.rule.WechatSignature;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** 回调的验签、防重放、安全模式解密。数据均为虚构。 */
class WechatInboundServiceTest {

    private static final String APP_ID = "wx0123456789abcdef";
    private static final String TOKEN = "sgaaToken2026";
    private static final String AES = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";
    private static final String NOW = Long.toString(TestAuth.NOW.getEpochSecond());
    private static final String XML = "<xml><FromUserName><![CDATA[oTestOpenid0001]]></FromUserName>"
            + "<CreateTime>" + NOW + "</CreateTime><MsgType><![CDATA[event]]></MsgType>"
            + "<Event><![CDATA[unsubscribe]]></Event></xml>";

    private final WechatConfigService config = mock(WechatConfigService.class);
    private final WechatEventService events = mock(WechatEventService.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final WechatInboundService service = new WechatInboundService(config, events, redis, TestAuth.fixedClock());

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        settings("plain", null);
    }

    private void settings(String mode, String aesKey) {
        when(config.current()).thenReturn(Optional.of(new WechatSettings(APP_ID, "s".repeat(32), TOKEN, aesKey, mode)));
    }

    @Test
    void urlVerificationEchoesOnlyWithTheRightToken() {
        String sig = WechatSignature.sign(TOKEN, NOW, "n1");
        assertEquals("echo123", service.verifyUrl(sig, NOW, "n1", "echo123"));
        assertEquals(ErrorCode.FORBIDDEN,
                assertThrows(BizException.class, () -> service.verifyUrl("bad", NOW, "n1", "echo123")).getErrorCode());
    }

    @Test
    void plainPushIsRecorded() {
        String sig = WechatSignature.sign(TOKEN, NOW, "n1");
        assertEquals("success", service.receive(sig, NOW, "n1", null, null, XML));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> fields = ArgumentCaptor.forClass((Class<Map<String, String>>) (Class<?>) Map.class);
        verify(events).record(fields.capture(), eq(XML));
        assertEquals("unsubscribe", fields.getValue().get("Event"));
    }

    @Test
    void forgedStaleOrReplayedPushesAreNotProcessed() {
        assertThrows(BizException.class, () -> service.receive("bad", NOW, "n1", null, null, XML));

        String old = Long.toString(TestAuth.NOW.getEpochSecond() - 301);
        String oldSig = WechatSignature.sign(TOKEN, old, "n1");
        assertThrows(BizException.class, () -> service.receive(oldSig, old, "n1", null, null, XML), "超过 5 分钟");

        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
        String sig = WechatSignature.sign(TOKEN, NOW, "n1");
        assertEquals("success", service.receive(sig, NOW, "n1", null, null, "<xml><Forged/></xml>"));
        verify(events, never()).record(any(), anyString());
    }

    @Test
    void safeModePushIsCheckedAndDecrypted() {
        settings("safe", AES);
        String encrypted = new WechatMessageCrypto(AES, APP_ID).encrypt(XML);
        String body = "<xml><ToUserName><![CDATA[gh_test]]></ToUserName><Encrypt><![CDATA[" + encrypted + "]]></Encrypt></xml>";
        String sig = WechatSignature.sign(TOKEN, NOW, "n2");
        String msgSig = WechatSignature.sign(TOKEN, NOW, "n2", encrypted);

        assertThrows(BizException.class, () -> service.receive(sig, NOW, "n2", "aes", "bad", body));
        assertEquals("success", service.receive(sig, NOW, "n2", "aes", msgSig, body));
        verify(events).record(any(), eq(XML));
    }

    @Test
    void notConfiguredIsUnavailable() {
        when(config.current()).thenReturn(Optional.empty());
        assertEquals(ErrorCode.WECHAT_UNAVAILABLE,
                assertThrows(BizException.class, () -> service.verifyUrl("x", NOW, "n", "e")).getErrorCode());
    }
}
