package org.sgaa.common.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class LogMasksTest {

    @Test
    void phone() {
        assertEquals("138****8000", LogMasks.phone("13800138000"));
        assertEquals("", LogMasks.phone(null));
        assertEquals("*****", LogMasks.phone("12345"));
        assertEquals("******", LogMasks.phone("123456"));
        // 7 位号码不能前 3 后 4 原样露出（123****4567 会泄露全部数字）
        assertEquals("*****67", LogMasks.phone("1234567"));
        assertEquals("******78", LogMasks.phone("12345678"));
        assertEquals("********90", LogMasks.phone("1234567890"));
        assertEquals("123****8901", LogMasks.phone("12345678901"));
    }

    @Test
    void email() {
        assertEquals("z***@alumni.example", LogMasks.email("zhangmy@alumni.example"));
        assertEquals("***", LogMasks.email("no-at-sign"));
        assertEquals("***", LogMasks.email("@x.cn"));
        assertEquals("", LogMasks.email(""));
    }

    @Test
    void emailsInText() {
        assertEquals("550 Invalid Addresses: <z***@alumni.example>, l***@b.cn",
                LogMasks.emailsIn("550 Invalid Addresses: <zhangmy@alumni.example>, li@b.cn"));
        assertEquals("535 Login fail", LogMasks.emailsIn("535 Login fail"));
        assertEquals("", LogMasks.emailsIn(null));
    }

    @Test
    void identifier() {
        assertEquals("oX7a****9KqZ", LogMasks.id("oX7aBcDeFgHiJkLmNoPq9KqZ"));
        assertEquals("****", LogMasks.id("short"));
    }

    @Test
    void secretNeverLeaksCharacters() {
        String token = "eyJhbGciOiJIUzI1NiJ9.payload.signature";
        String masked = LogMasks.secret(token);
        assertEquals("<" + token.length() + " chars>", masked);
        assertFalse(masked.contains("eyJ"));
        assertEquals("<null>", LogMasks.secret(null));
    }
}
