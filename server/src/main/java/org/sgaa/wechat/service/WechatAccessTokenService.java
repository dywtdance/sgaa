package org.sgaa.wechat.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.sgaa.common.log.LogMasks;
import org.sgaa.wechat.client.WechatApiException;
import org.sgaa.wechat.client.WechatHttp;
import org.sgaa.wechat.dto.WechatConfigDto;
import org.sgaa.wechat.rule.WechatErrors;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 公众号全局 access_token（PHASE1_REQUIREMENTS 3.3）：有效期 2 小时，缓存在 Redis，提前 5 分钟过期，过期再换。
 *
 * <p>用 {@code /cgi-bin/token} 换取，测试号与正式服务号都支持。正式服务号要把服务器公网 IP 加进公众号后台的 IP 白名单，
 * 否则返回 40164。access_token 和 AppSecret 都不进日志；请求地址里带 AppSecret，也不记录。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WechatAccessTokenService {

    static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential&appid=%s&secret=%s";
    private static final String KEY_PREFIX = "sgaa:wx:access-token:";
    private static final Duration EARLY_EXPIRY = Duration.ofMinutes(5);

    private final WechatConfigService config;
    private final WechatHttp http;
    private final StringRedisTemplate redis;
    private final JsonMapper jsonMapper;

    /** 当前可用的 access_token；没配置抛 BizException，微信报错抛 {@link WechatApiException}。 */
    public String token() {
        WechatSettings s = config.require();
        String cached = redis.opsForValue().get(KEY_PREFIX + s.appId());
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            cached = redis.opsForValue().get(KEY_PREFIX + s.appId());
            return cached != null ? cached : fetch(s);
        }
    }

    /** 微信返回 40001 / 42001（access_token 无效或过期）时调用，下次 {@link #token()} 重新换取。 */
    public void invalidate(String appId) {
        if (appId != null) {
            redis.delete(KEY_PREFIX + appId);
        }
    }

    /** 后台改了配置：新旧两个 AppID 的缓存都作废，新参数马上生效。 */
    @EventListener
    public void onConfigChanged(WechatConfigChangedEvent e) {
        invalidate(e.oldAppId());
        invalidate(e.newAppId());
    }

    /** 后台“测试连接”：作废缓存后重新换一次，验证 AppID、AppSecret 和 IP 白名单。 */
    public WechatConfigDto.TestResult test() {
        WechatSettings s = config.current().orElse(null);
        if (s == null) {
            return new WechatConfigDto.TestResult(false, "还没有填写 AppID 和 AppSecret，或已保存的密钥无法解密", null);
        }
        invalidate(s.appId());
        try {
            fetch(s);
            return new WechatConfigDto.TestResult(true, "连接成功：已用 AppID " + s.appId() + " 换到 access_token", null);
        } catch (WechatApiException e) {
            return new WechatConfigDto.TestResult(false,
                    "微信返回错误 " + e.errcode() + "：" + e.getMessage(), WechatErrors.hint(e.errcode()));
        }
    }

    private String fetch(WechatSettings s) {
        String url = TOKEN_URL.formatted(encode(s.appId()), encode(s.appSecret()));
        JsonNode body = parse(http.get(url));
        int errcode = body.path("errcode").asInt(0);
        if (errcode != 0 || !body.hasNonNull("access_token")) {
            log.warn("换取微信 access_token 失败 appId={} errcode={} errmsg={}", s.appId(), errcode,
                    body.path("errmsg").asString(""));
            throw new WechatApiException(errcode == 0 ? WechatApiException.NETWORK : errcode,
                    body.path("errmsg").asString("响应里没有 access_token"));
        }
        String token = body.get("access_token").asString();
        long expiresIn = body.path("expires_in").asLong(7200);
        Duration ttl = Duration.ofSeconds(Math.max(60, expiresIn - EARLY_EXPIRY.toSeconds()));
        redis.opsForValue().set(KEY_PREFIX + s.appId(), token, ttl);
        log.info("已换取微信 access_token appId={} token={} 有效 {} 秒", s.appId(), LogMasks.secret(token), ttl.toSeconds());
        return token;
    }

    private JsonNode parse(String body) {
        try {
            return jsonMapper.readTree(body == null ? "{}" : body);
        } catch (RuntimeException e) {
            throw new WechatApiException("微信返回的不是 JSON", e);
        }
    }

    private static String encode(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8);
    }
}
