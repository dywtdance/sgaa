package org.sgaa.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 加密存进数据库的密钥类配置（如微信 AppSecret），docs/database.md 第 7 节 2026-12-14。
 *
 * <p>AES-256-GCM。主密钥是环境变量 {@code SGAA_SECRET_KEY}（32 字节随机数的 Base64，{@code openssl rand -base64 32}），
 * 测试与正式环境各一把，只在环境变量里。数据库或备份泄露时，没有这把主密钥就解不开。
 *
 * <p>密文格式 {@code v1:<Base64(12 字节 IV + 密文 + 16 字节认证标签)>}。加密时把用途（如 {@code wechat.app_secret}）
 * 作为附加认证数据：把一列的密文挪到另一列去也解不开。
 */
public final class SecretCipher {

    private static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    /**
     * @param base64Key 主密钥；为空表示没配置，此时 {@link #available()} 为 false，加解密都会失败
     * @throws IllegalStateException 配了但不是 32 字节的 Base64
     */
    public SecretCipher(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            this.key = null;
            return;
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("SGAA_SECRET_KEY 不是合法的 Base64，请用 openssl rand -base64 32 生成");
        }
        if (raw.length != 32) {
            throw new IllegalStateException("SGAA_SECRET_KEY 应为 32 字节随机数的 Base64（openssl rand -base64 32），当前 "
                    + raw.length + " 字节");
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    public boolean available() {
        return key != null;
    }

    public String encrypt(String plain, String purpose) {
        requireKey();
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            byte[] sealed = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(IV_BYTES + sealed.length)
                    .put(iv).put(sealed).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("加密失败", e);
        }
    }

    /**
     * @throws IllegalStateException 主密钥没配、与加密时不是同一把，或密文被改过
     */
    public String decrypt(String stored, String purpose) {
        requireKey();
        if (stored == null || !stored.startsWith(PREFIX)) {
            throw new IllegalStateException("密文格式不正确");
        }
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("解密失败：SGAA_SECRET_KEY 与加密时不是同一把，或数据被改过");
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new IllegalStateException("没有配置 SGAA_SECRET_KEY，不能保存或读取加密的配置");
        }
    }
}
