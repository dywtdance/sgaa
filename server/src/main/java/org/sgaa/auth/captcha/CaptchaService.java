package org.sgaa.auth.captcha;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.sgaa.auth.rule.SliderCaptchaRules;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 拼图滑块验证码（docs/database.md 第 7 节 2026-12-14）。前台与后台登录、获取邮箱验证码共用。
 *
 * <ol>
 *   <li>{@link #create}：出一道题，缺口横坐标存 Redis，2 分钟有效；</li>
 *   <li>{@link #check}：校验拖动结果，每道题只能交一次，不论对错都作废（错了前端换一道）；
 *       通过后发一张一次性凭证，2 分钟有效；</li>
 *   <li>{@link #verify}：登录、获取邮箱验证码时核销凭证，用一次即作废。</li>
 * </ol>
 * 同一 IP 每分钟最多出 30 道题、交 30 次。答案和凭证不进日志。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CaptchaService {

    static final Duration TTL = Duration.ofMinutes(2);
    static final Duration PASS_TTL = Duration.ofMinutes(2);
    static final int MAX_PER_MINUTE_PER_IP = 30;
    static final int MAX_CHECKS_PER_MINUTE_PER_IP = 30;
    private static final String KEY_PREFIX = "sgaa:captcha:";
    private static final String PASS_PREFIX = "sgaa:captcha-pass:";
    private static final String RATE_KEY_PREFIX = "sgaa:rate:captcha:";
    private static final String CHECK_RATE_KEY_PREFIX = "sgaa:rate:captcha-check:";
    private static final Pattern ID = Pattern.compile("^[0-9a-f]{32}$");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final float JPEG_QUALITY = 0.82f;

    private final StringRedisTemplate redis;
    private final RedisCounter counter;

    public CaptchaResponse create(String ip) {
        if (counter.increment(RATE_KEY_PREFIX + ip, Duration.ofMinutes(1)) > MAX_PER_MINUTE_PER_IP) {
            log.info("验证码申请过于频繁 ip={}", ip);
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS);
        }
        SliderPuzzle.Puzzle puzzle = SliderPuzzle.generate(RANDOM);
        String id = newId();
        redis.opsForValue().set(KEY_PREFIX + id, Integer.toString(puzzle.x()), TTL);
        return new CaptchaResponse(id, dataUrl(puzzle.background(), "jpeg"), dataUrl(puzzle.piece(), "png"),
                SliderPuzzle.WIDTH, SliderPuzzle.HEIGHT, SliderPuzzle.PIECE, puzzle.y(), TTL.toSeconds());
    }

    /** 校验拖动结果；不通过时抛出 {@link ErrorCode#CAPTCHA_INVALID}，这道题随即作废。 */
    public CaptchaPass check(String captchaId, int x, int[][] track, String ip) {
        if (counter.increment(CHECK_RATE_KEY_PREFIX + ip, Duration.ofMinutes(1)) > MAX_CHECKS_PER_MINUTE_PER_IP) {
            log.info("滑块验证提交过于频繁 ip={}", ip);
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS);
        }
        if (!isWellFormed(captchaId)) {
            throw new BizException(ErrorCode.CAPTCHA_INVALID, "验证已过期，请重新拖动");
        }
        String answer = redis.opsForValue().getAndDelete(KEY_PREFIX + captchaId);
        if (answer == null) {
            throw new BizException(ErrorCode.CAPTCHA_INVALID, "验证已过期，请重新拖动");
        }
        String reason = SliderCaptchaRules.check(Integer.parseInt(answer), x, track);
        if (reason != null) {
            log.debug("滑块验证未通过 reason={} ip={}", reason, ip);
            throw new BizException(ErrorCode.CAPTCHA_INVALID, "没有对准缺口，请再试一次");
        }
        String token = newId();
        redis.opsForValue().set(PASS_PREFIX + token, "1", PASS_TTL);
        return new CaptchaPass(token, PASS_TTL.toSeconds());
    }

    /** 核销通过凭证；没有、过期或已用过时抛出 {@link ErrorCode#CAPTCHA_INVALID}。 */
    public void verify(String captchaToken) {
        if (!isWellFormed(captchaToken) || redis.opsForValue().getAndDelete(PASS_PREFIX + captchaToken) == null) {
            throw new BizException(ErrorCode.CAPTCHA_INVALID, "安全验证已失效，请重新验证");
        }
    }

    private static boolean isWellFormed(String id) {
        return id != null && ID.matcher(id).matches();
    }

    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 编码成 data URL。用内存流写出，不让 ImageIO 在临时目录里落文件。
     *
     * @param format jpeg（背景，体积小）或 png（拼块，要透明）
     */
    static String dataUrl(BufferedImage image, String format) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName(format).next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if ("jpeg".equals(format)) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
        return "data:image/" + format + ";base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
}
