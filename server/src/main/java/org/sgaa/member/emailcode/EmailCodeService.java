package org.sgaa.member.emailcode;

import java.security.SecureRandom;
import java.time.Duration;

import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.token.TokenHashes;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.log.LogMasks;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.rule.EmailCodeRules;
import org.sgaa.member.rule.MemberProfileRules;
import org.sgaa.notify.service.MailService;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 邮箱验证码（docs/database.md 第 7 节 2026-12-14）：申请认证时证明邮箱是自己的。
 *
 * <ul>
 *   <li>获取验证码要先过拼图滑块（auth.captcha.CaptchaService），防止有人拿网站给别人的邮箱发信；</li>
 *   <li>同一邮箱 60 秒内只能获取一次、24 小时内最多 10 次；同一 IP 1 小时内最多 20 次；</li>
 *   <li>6 位数字，10 分钟有效，用一次即作废；输错 5 次作废，要重新获取（EmailCodeRules）；</li>
 *   <li>获取时不检查邮箱是否已被别的账号使用：这一步谁都能调，查了就能用来探测某个邮箱有没有注册。
 *       查重放在提交时、核对验证码之后，只有邮箱的主人才看得到结果（member.service.MemberApplicationService）。</li>
 * </ul>
 * 验证码只在 Redis 里，Redis 键名用邮箱的 SHA-256，不含邮箱原文；验证码不进日志（AGENTS.md 第 6 节）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailCodeService {

    static final Duration TTL = Duration.ofMinutes(10);
    static final Duration COOLDOWN = Duration.ofSeconds(60);
    static final Duration EMAIL_WINDOW = Duration.ofHours(24);
    static final int MAX_PER_EMAIL = 10;
    static final Duration IP_WINDOW = Duration.ofHours(1);
    static final int MAX_PER_IP = 20;

    private static final String CODE_PREFIX = "sgaa:email-code:";
    private static final String COOLDOWN_PREFIX = "sgaa:email-code-cooldown:";
    private static final String EMAIL_RATE_PREFIX = "sgaa:rate:email-code:email:";
    private static final String IP_RATE_PREFIX = "sgaa:rate:email-code:ip:";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailCodeStore store;
    private final RedisCounter counter;
    private final CaptchaService captchaService;
    private final MailService mailService;

    /**
     * 发送验证码。
     *
     * @param memberId 已登录会员（被驳回后重新提交时）；游客为 null。只用于外发记录
     */
    public MemberAuthDto.EmailCodeSent send(EmailCodePurpose purpose, String email, String captchaToken, String ip,
            Long memberId) {
        String error = MemberProfileRules.checkEmail(email);
        if (error != null) {
            throw BizException.badRequest(error);
        }
        captchaService.verify(captchaToken);

        String address = email.trim();
        String emailHash = emailHash(address);
        String cooldownKey = COOLDOWN_PREFIX + emailHash;
        long wait = store.startCooldown(cooldownKey, COOLDOWN);
        if (wait > 0) {
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "验证码已发送，请 " + wait + " 秒后再获取");
        }
        if (counter.increment(IP_RATE_PREFIX + ip, IP_WINDOW) > MAX_PER_IP) {
            log.info("获取邮箱验证码过于频繁 ip={}", ip);
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "获取验证码过于频繁，请稍后再试");
        }
        if (counter.increment(EMAIL_RATE_PREFIX + emailHash, EMAIL_WINDOW) > MAX_PER_EMAIL) {
            log.info("邮箱验证码次数已达上限 email={}", LogMasks.email(address));
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "这个邮箱获取验证码的次数太多，请明天再试");
        }

        String code = EmailCodeRules.newCode(RANDOM);
        String codeKey = codeKey(purpose, emailHash);
        store.save(codeKey, code, TTL);
        try {
            mailService.sendVerificationCode(address, code, purpose.action(), TTL, memberId);
        } catch (RuntimeException e) {
            // 没发出去：验证码作废，冷却也撤掉，用户可以马上重试
            store.delete(codeKey);
            store.delete(cooldownKey);
            throw e;
        }
        log.info("已发送邮箱验证码 purpose={} email={} memberId={}", purpose.key(), LogMasks.email(address), memberId);
        return new MemberAuthDto.EmailCodeSent(COOLDOWN.toSeconds(), TTL.toSeconds());
    }

    /**
     * 核对验证码，不通过时抛出 {@link ErrorCode#EMAIL_CODE_INVALID}。通过后验证码仍保留，
     * 业务数据写好后调用 {@link #consume} 作废，这样提交时别处出错（如登录名被占用）改完还能接着用同一个验证码。
     */
    public void verify(EmailCodePurpose purpose, String email, String code) {
        if (!EmailCodeRules.isWellFormed(code)) {
            throw new BizException(ErrorCode.EMAIL_CODE_INVALID, "请输入邮箱收到的 " + EmailCodeRules.LENGTH + " 位验证码");
        }
        long r = store.check(codeKey(purpose, emailHash(email)), code.trim(), EmailCodeRules.MAX_FAILURES);
        if (r == EmailCodeStore.MISSING) {
            throw new BizException(ErrorCode.EMAIL_CODE_INVALID, "邮箱验证码已失效，请重新获取");
        }
        if (r != EmailCodeStore.MATCHED) {
            log.info("邮箱验证码错误 email={} failures={}", LogMasks.email(EmailCodeRules.normalizeEmail(email)), r);
            throw new BizException(ErrorCode.EMAIL_CODE_INVALID, EmailCodeRules.failureMessage((int) r));
        }
    }

    /** 用掉验证码：同一个验证码不能再用第二次。 */
    public void consume(EmailCodePurpose purpose, String email) {
        store.delete(codeKey(purpose, emailHash(email)));
    }

    private static String codeKey(EmailCodePurpose purpose, String emailHash) {
        return CODE_PREFIX + purpose.key() + ":" + emailHash;
    }

    /** 大小写不同视为同一个邮箱（EmailCodeRules.normalizeEmail）。 */
    static String emailHash(String email) {
        return TokenHashes.sha256Hex(EmailCodeRules.normalizeEmail(email));
    }
}
