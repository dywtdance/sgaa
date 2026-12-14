package org.sgaa.wechat.rule;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * 微信推送的签名：把参与签名的字符串按字典序排序后拼接，取 SHA-1 的十六进制小写。
 *
 * <ul>
 *   <li>服务器地址校验与明文推送：{@code signature = sha1(sort(token, timestamp, nonce))}；</li>
 *   <li>安全模式推送：{@code msg_signature = sha1(sort(token, timestamp, nonce, Encrypt))}。</li>
 * </ul>
 * 比较用常量时间，不因提前返回泄露匹配了几位。
 */
public final class WechatSignature {

    private WechatSignature() {
    }

    public static String sign(String... parts) {
        String[] sorted = parts.clone();
        Arrays.sort(sorted);
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(sha1.digest(String.join("", sorted).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-1", e);
        }
    }

    /** 任一参数为空都算不通过。 */
    public static boolean verify(String expected, String... parts) {
        if (expected == null || expected.isEmpty()) {
            return false;
        }
        for (String p : parts) {
            if (p == null) {
                return false;
            }
        }
        return MessageDigest.isEqual(sign(parts).getBytes(StandardCharsets.US_ASCII),
                expected.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }
}
