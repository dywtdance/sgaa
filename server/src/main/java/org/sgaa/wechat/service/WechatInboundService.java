package org.sgaa.wechat.service;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.wechat.rule.WechatMessageCrypto;
import org.sgaa.wechat.rule.WechatSignature;
import org.sgaa.wechat.rule.WechatXml;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 接收微信服务器的请求（地址 /api/wechat/callback，PHASE1_REQUIREMENTS 3.4“接收微信推送需要的配置”）。
 *
 * <ul>
 *   <li>GET：公众号后台保存“服务器配置”时的地址校验，签名对了原样返回 echostr；</li>
 *   <li>POST：推送。先验签，安全模式再核对 msg_signature 并解密，然后交给 {@link WechatEventService} 落库，返回 success。</li>
 * </ul>
 * 防重放：明文模式的签名不覆盖报文内容，截获一次签名就能配上任意报文。所以只收 5 分钟内的时间戳，
 * 同一个 timestamp + nonce 第二次出现时只回 success 不处理（微信重试时报文相同，第一次已经落库）。
 * 正式服务号一律用安全模式（docs/database.md 第 7 节 2026-12-14）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WechatInboundService {

    static final long MAX_SKEW_SECONDS = 300;
    private static final Duration NONCE_TTL = Duration.ofMinutes(10);
    private static final String NONCE_PREFIX = "sgaa:wx:nonce:";

    private final WechatConfigService config;
    private final WechatEventService events;
    private final StringRedisTemplate redis;
    private final Clock clock;

    /** 服务器地址校验。 */
    public String verifyUrl(String signature, String timestamp, String nonce, String echostr) {
        WechatSettings s = settings();
        if (!WechatSignature.verify(signature, s.token(), timestamp, nonce)) {
            log.info("微信服务器地址校验：签名不对，检查公众号后台填的 Token 是否与「微信配置」一致");
            throw BizException.forbidden();
        }
        log.info("微信服务器地址校验通过");
        return echostr;
    }

    /**
     * 处理一条推送。
     *
     * @param encryptType  安全模式为 aes，明文模式没有
     * @param msgSignature 安全模式的报文签名
     */
    public String receive(String signature, String timestamp, String nonce, String encryptType, String msgSignature,
            String body) {
        WechatSettings s = settings();
        if (!WechatSignature.verify(signature, s.token(), timestamp, nonce)) {
            log.info("微信推送签名不对，拒绝");
            throw BizException.forbidden();
        }
        if (!fresh(timestamp)) {
            log.info("微信推送时间戳超出 {} 秒，拒绝 timestamp={}", MAX_SKEW_SECONDS, timestamp);
            throw BizException.forbidden();
        }
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(NONCE_PREFIX + timestamp + ":" + nonce, "1", NONCE_TTL))) {
            log.debug("同一 timestamp + nonce 的推送再次出现，只回 success");
            return "success";
        }
        String xml = body;
        if ("aes".equalsIgnoreCase(encryptType)) {
            String encrypted = WechatXml.parse(body).get("Encrypt");
            if (!WechatSignature.verify(msgSignature, s.token(), timestamp, nonce, encrypted)) {
                log.info("微信加密推送的 msg_signature 不对，拒绝");
                throw BizException.forbidden();
            }
            if (s.aesKey() == null) {
                log.error("收到加密推送，但「微信配置」里没有 EncodingAESKey");
                throw new BizException(ErrorCode.WECHAT_UNAVAILABLE, "未配置 EncodingAESKey");
            }
            xml = new WechatMessageCrypto(s.aesKey(), s.appId()).decrypt(encrypted);
        }
        Map<String, String> fields = WechatXml.parse(xml);
        events.record(fields, xml);
        return "success";
    }

    private WechatSettings settings() {
        WechatSettings s = config.current().orElse(null);
        if (s == null || s.token() == null) {
            log.warn("收到微信请求，但「微信配置」还没填好 AppID、AppSecret 和 Token");
            throw new BizException(ErrorCode.WECHAT_UNAVAILABLE, "微信功能还没有配置好");
        }
        return s;
    }

    private boolean fresh(String timestamp) {
        try {
            long ts = Long.parseLong(timestamp);
            return Math.abs(clock.instant().getEpochSecond() - ts) <= MAX_SKEW_SECONDS;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
