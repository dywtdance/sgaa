package org.sgaa.auth.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * refresh token 的生成与哈希。
 *
 * <p>refresh token 是 32 字节随机数的 Base64URL（43 个字符），只出现在 Cookie 里；
 * 库里只存它的 SHA-256（十六进制 64 位），库泄露也拿不到可用的令牌。
 * 随机数熵足够高，不需要加盐或慢哈希。
 */
public final class TokenHashes {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern REFRESH_TOKEN = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private TokenHashes() {
    }

    public static String newRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 格式不对的直接当无效处理，不去查库。 */
    public static boolean isWellFormed(String refreshToken) {
        return refreshToken != null && REFRESH_TOKEN.matcher(refreshToken).matches();
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 不支持 SHA-256", e);
        }
    }
}
