package org.sgaa.common.crypto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class SecretCipherTest {

    /** 测试用主密钥：全 0，虚构。 */
    static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void roundTripWithRandomIv() {
        SecretCipher cipher = new SecretCipher(KEY);
        String a = cipher.encrypt("0123456789abcdef0123456789abcdef", "wechat.app_secret");
        String b = cipher.encrypt("0123456789abcdef0123456789abcdef", "wechat.app_secret");
        assertTrue(a.startsWith("v1:"));
        assertNotEquals(a, b, "每次 IV 不同，同一明文密文也不同");
        assertFalse(a.contains("0123456789abcdef"));
        assertEquals("0123456789abcdef0123456789abcdef", cipher.decrypt(a, "wechat.app_secret"));
    }

    @Test
    void wrongPurposeWrongKeyOrTamperingFails() {
        SecretCipher cipher = new SecretCipher(KEY);
        String sealed = cipher.encrypt("secret", "wechat.app_secret");
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(sealed, "wechat.token"), "挪到别的列解不开");
        byte[] other = new byte[32];
        other[0] = 1;
        assertThrows(IllegalStateException.class,
                () -> new SecretCipher(Base64.getEncoder().encodeToString(other)).decrypt(sealed, "wechat.app_secret"));
        String tampered = sealed.substring(0, sealed.length() - 2) + (sealed.endsWith("A=") ? "B=" : "A=");
        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered, "wechat.app_secret"));
        assertThrows(IllegalStateException.class, () -> cipher.decrypt("plain-text", "wechat.app_secret"));
    }

    @Test
    void missingOrMalformedKey() {
        SecretCipher none = new SecretCipher("");
        assertFalse(none.available());
        assertThrows(IllegalStateException.class, () -> none.encrypt("x", "p"));
        assertThrows(IllegalStateException.class, () -> new SecretCipher("not base64 !!"));
        assertThrows(IllegalStateException.class, () -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16])));
    }
}
