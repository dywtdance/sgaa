package org.sgaa.wechat.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** 微信推送的签名、加解密、XML 解析、去重键与场景值、参数格式。数据均为虚构。 */
class WechatRulesTest {

    private static final String APP_ID = "wx0123456789abcdef";
    private static final String AES_KEY = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";
    private static final String XML = "<xml><ToUserName><![CDATA[gh_test]]></ToUserName>"
            + "<FromUserName><![CDATA[oTestOpenid0001]]></FromUserName><CreateTime>1700000000</CreateTime>"
            + "<MsgType><![CDATA[event]]></MsgType><Event><![CDATA[subscribe]]></Event>"
            + "<EventKey><![CDATA[qrscene_a1b2c3]]></EventKey></xml>";

    @Test
    void signatureIsSha1OfSortedParts() {
        // sha1("1700000000" + "nonce1" + "token123")，按字典序拼接
        String expected = WechatSignature.sign("1700000000", "nonce1", "token123");
        assertEquals(expected, WechatSignature.sign("token123", "1700000000", "nonce1"), "与参数顺序无关");
        assertEquals(40, expected.length());
        assertTrue(WechatSignature.verify(expected, "token123", "1700000000", "nonce1"));
        assertTrue(WechatSignature.verify(expected.toUpperCase(), "token123", "1700000000", "nonce1"));
        assertFalse(WechatSignature.verify(expected, "token124", "1700000000", "nonce1"));
        assertFalse(WechatSignature.verify(null, "token123", "1700000000", "nonce1"));
        assertFalse(WechatSignature.verify(expected, "token123", null, "nonce1"));
    }

    @Test
    void safeModeRoundTripAndAppIdCheck() {
        WechatMessageCrypto crypto = new WechatMessageCrypto(AES_KEY, APP_ID);
        String withChinese = XML.replace("gh_test", "测试号");
        assertEquals(withChinese, crypto.decrypt(crypto.encrypt(withChinese)));
        String encrypted = crypto.encrypt(XML);
        assertThrows(IllegalArgumentException.class,
                () -> new WechatMessageCrypto(AES_KEY, "wxffffffffffffffff").decrypt(encrypted), "不是发给本服务号的");
        assertThrows(IllegalArgumentException.class, () -> crypto.decrypt("AAAA"));
        assertThrows(IllegalArgumentException.class, () -> new WechatMessageCrypto("short", APP_ID));
    }

    @Test
    void xmlParsingReadsTopLevelFieldsAndRejectsDoctype() {
        Map<String, String> m = WechatXml.parse(XML);
        assertEquals("oTestOpenid0001", m.get("FromUserName"));
        assertEquals("subscribe", m.get("Event"));
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><xml><A>&e;</A></xml>";
        assertThrows(IllegalArgumentException.class, () -> WechatXml.parse(xxe));
        assertThrows(IllegalArgumentException.class, () -> WechatXml.parse("x".repeat(WechatXml.MAX_LENGTH + 1)));
        assertThrows(IllegalArgumentException.class, () -> WechatXml.parse("not xml"));
    }

    @Test
    void dedupeKeysAndScenes() {
        Map<String, String> m = new HashMap<>(WechatXml.parse(XML));
        assertEquals("evt:oTestOpenid0001:1700000000:subscribe", WechatEvents.dedupeKey(m));
        assertEquals("a1b2c3", WechatEvents.scene(m), "未关注时扫码：关注事件带 qrscene_ 前缀");
        m.put("Event", "SCAN");
        m.put("EventKey", "a1b2c3");
        assertEquals("a1b2c3", WechatEvents.scene(m), "已关注时扫码");
        m.put("Event", "subscribe");
        m.put("EventKey", "");
        assertNull(WechatEvents.scene(m), "普通关注没有场景值");
        m.put("Event", "CLICK");
        m.put("EventKey", "menu_1");
        assertNull(WechatEvents.scene(m));
        assertEquals("msg:123", WechatEvents.dedupeKey(Map.of("MsgId", "123", "FromUserName", "o")));
    }

    @Test
    void configFormats() {
        assertNull(WechatConfigRules.checkAppId(APP_ID));
        assertTrue(WechatConfigRules.checkAppId("wx123") != null);
        assertNull(WechatConfigRules.checkAppSecret("0123456789abcdef0123456789abcdef"));
        assertTrue(WechatConfigRules.checkAppSecret("0123") != null);
        assertNull(WechatConfigRules.checkToken("sgaaToken2026"));
        assertTrue(WechatConfigRules.checkToken("ab") != null);
        assertTrue(WechatConfigRules.checkToken("has space") != null);
        assertNull(WechatConfigRules.checkAesKey(AES_KEY));
        assertTrue(WechatConfigRules.checkAesKey(AES_KEY + "x") != null);
        assertNull(WechatConfigRules.checkMode("plain"));
        assertNull(WechatConfigRules.checkMode("safe"));
        assertTrue(WechatConfigRules.checkMode("compat") != null);
        assertTrue(WechatErrors.hint(40164).contains("白名单"));
        assertNull(WechatErrors.hint(12345));
    }
}
