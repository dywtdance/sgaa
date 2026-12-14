package org.sgaa.wechat.rule;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 公众号消息加解密（安全模式），按微信官方的加解密方案实现。
 *
 * <ul>
 *   <li>密钥：{@code Base64_Decode(EncodingAESKey + "=")}，32 字节；IV 取密钥的前 16 字节；AES-256-CBC。</li>
 *   <li>明文结构：16 字节随机数 + 4 字节消息长度（网络字节序）+ 消息 + AppID。</li>
 *   <li>补位：PKCS#7，按 32 字节分块。</li>
 * </ul>
 * 解密后核对末尾的 AppID，不是本服务号的消息一律拒绝。
 */
public final class WechatMessageCrypto {

    private static final int BLOCK = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final byte[] key;
    private final String appId;

    /**
     * @param encodingAesKey 公众号后台“消息加解密密钥”，43 位
     * @param appId          本服务号 AppID
     */
    public WechatMessageCrypto(String encodingAesKey, String appId) {
        if (encodingAesKey == null || encodingAesKey.length() != 43) {
            throw new IllegalArgumentException("EncodingAESKey 应为 43 位");
        }
        this.key = Base64.getDecoder().decode(encodingAesKey + "=");
        this.appId = appId;
    }

    /** 解密推送里的 Encrypt 字段，返回 XML 明文。 */
    public String decrypt(String encrypted) {
        byte[] plain;
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(Arrays.copyOf(key, 16)));
            plain = cipher.doFinal(Base64.getDecoder().decode(encrypted));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalArgumentException("消息解密失败", e);
        }
        int pad = plain[plain.length - 1] & 0xff;
        if (pad < 1 || pad > BLOCK || pad > plain.length) {
            throw new IllegalArgumentException("消息补位不正确");
        }
        byte[] content = Arrays.copyOf(plain, plain.length - pad);
        if (content.length < 20) {
            throw new IllegalArgumentException("消息长度不正确");
        }
        int length = ByteBuffer.wrap(content, 16, 4).getInt();
        if (length < 0 || 20 + length > content.length) {
            throw new IllegalArgumentException("消息长度不正确");
        }
        String xml = new String(content, 20, length, StandardCharsets.UTF_8);
        String receiver = new String(content, 20 + length, content.length - 20 - length, StandardCharsets.UTF_8);
        if (!receiver.equals(appId)) {
            throw new IllegalArgumentException("消息不是发给本服务号的");
        }
        return xml;
    }

    /** 加密：回复加密消息时用，测试里也用来构造推送。 */
    public String encrypt(String xml) {
        byte[] msg = xml.getBytes(StandardCharsets.UTF_8);
        byte[] id = appId.getBytes(StandardCharsets.UTF_8);
        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        int unpadded = 16 + 4 + msg.length + id.length;
        int pad = BLOCK - unpadded % BLOCK;
        ByteBuffer buf = ByteBuffer.allocate(unpadded + pad);
        buf.put(random).putInt(msg.length).put(msg).put(id);
        for (int i = 0; i < pad; i++) {
            buf.put((byte) pad);
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(Arrays.copyOf(key, 16)));
            return Base64.getEncoder().encodeToString(cipher.doFinal(buf.array()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("消息加密失败", e);
        }
    }
}
