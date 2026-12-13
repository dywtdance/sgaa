package org.sgaa.wechat.service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * 微信身份凭据：浏览器“已经确认是哪个微信”的一次性凭据，存 Redis，30 分钟有效。
 *
 * <p>来源（M1-5 接入）：电脑上用微信扫带参数二维码，微信把扫码事件推给后端；或在微信内打开网站时静默授权。
 * 拿到 openid 但该微信还没有绑定会员时，后端发一张凭据给浏览器，提交认证申请时带上，申请与微信绑定一起建立
 * （PHASE1_REQUIREMENTS 3.4）。凭据只能用一次。
 */
@Service
@RequiredArgsConstructor
public class WechatTicketService {

    static final Duration TTL = Duration.ofMinutes(30);
    private static final String KEY_PREFIX = "sgaa:wx-ticket:";
    private static final Pattern TICKET = Pattern.compile("^[0-9a-f]{32}$");

    private final StringRedisTemplate redis;
    private final JsonMapper jsonMapper;

    public String issue(WechatIdentity identity) {
        String ticket = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(KEY_PREFIX + ticket, jsonMapper.writeValueAsString(identity), TTL);
        return ticket;
    }

    /** 查看但不作废，用于申请表单打开时确认凭据仍有效。 */
    public Optional<WechatIdentity> peek(String ticket) {
        if (!isWellFormed(ticket)) {
            return Optional.empty();
        }
        return parse(redis.opsForValue().get(KEY_PREFIX + ticket));
    }

    /** 取出并作废。 */
    public Optional<WechatIdentity> consume(String ticket) {
        if (!isWellFormed(ticket)) {
            return Optional.empty();
        }
        return parse(redis.opsForValue().getAndDelete(KEY_PREFIX + ticket));
    }

    private Optional<WechatIdentity> parse(String json) {
        return json == null ? Optional.empty() : Optional.of(jsonMapper.readValue(json, WechatIdentity.class));
    }

    private static boolean isWellFormed(String ticket) {
        return ticket != null && TICKET.matcher(ticket).matches();
    }
}
