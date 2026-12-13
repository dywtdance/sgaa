package org.sgaa.auth.captcha;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 图形验证码（PHASE1_REQUIREMENTS 3.4）：服务端生成，存 Redis，5 分钟有效，只能用一次。
 *
 * <p>“只能用一次”指校验一次即作废，不论对错：输错了要换一张，防止对同一张反复猜。
 * 同一 IP 每分钟最多申请 30 张，防止刷爆 Redis。验证码内容不进日志。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

    static final Duration TTL = Duration.ofMinutes(5);
    static final int LENGTH = 4;
    static final int MAX_PER_MINUTE_PER_IP = 30;
    private static final String KEY_PREFIX = "sgaa:captcha:";
    private static final String RATE_KEY_PREFIX = "sgaa:rate:captcha:";
    private static final Pattern ID = Pattern.compile("^[0-9a-f]{32}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;
    private final RedisCounter counter;

    public CaptchaResponse create(String ip) {
        if (counter.increment(RATE_KEY_PREFIX + ip, Duration.ofMinutes(1)) > MAX_PER_MINUTE_PER_IP) {
            log.info("验证码申请过于频繁 ip={}", ip);
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS);
        }
        String code = CaptchaCodes.random(RANDOM, LENGTH);
        String id = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(KEY_PREFIX + id, code, TTL);
        String svg = CaptchaSvg.render(code, RANDOM);
        String image = "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
        return new CaptchaResponse(id, image, TTL.toSeconds());
    }

    /** 校验并作废；不通过时抛出 {@link ErrorCode#CAPTCHA_INVALID}。 */
    public void verify(String captchaId, String input) {
        if (captchaId == null || !ID.matcher(captchaId).matches() || input == null || input.isBlank()) {
            throw new BizException(ErrorCode.CAPTCHA_INVALID);
        }
        String expected = redis.opsForValue().getAndDelete(KEY_PREFIX + captchaId);
        if (expected == null || !expected.equalsIgnoreCase(input.trim())) {
            throw new BizException(ErrorCode.CAPTCHA_INVALID);
        }
    }
}
