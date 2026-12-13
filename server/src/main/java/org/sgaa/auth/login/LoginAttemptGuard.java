package org.sgaa.auth.login;

import java.time.Duration;
import java.util.Locale;

import org.sgaa.auth.TokenRealm;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.redis.RedisCounter;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 登录失败限流（PHASE1_REQUIREMENTS 3.4“连续失败后限制尝试”）。
 *
 * <ul>
 *   <li>同一登录名 15 分钟内失败 5 次，锁定到窗口结束；不论账号是否存在都计数，避免据此探测账号；</li>
 *   <li>同一 IP 15 分钟内失败 20 次，同样锁定，防止换着登录名试；</li>
 *   <li>登录成功清零该登录名的计数。前台与后台分开计数。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class LoginAttemptGuard {

    public static final int MAX_FAILURES_PER_ACCOUNT = 5;
    public static final int MAX_FAILURES_PER_IP = 20;
    public static final Duration WINDOW = Duration.ofMinutes(15);
    static final String LOCKED_MESSAGE = "登录失败次数过多，请 15 分钟后再试";

    private final RedisCounter counter;

    /** 已锁定时抛出 {@link ErrorCode#TOO_MANY_REQUESTS}。在校验验证码和密码之前调用。 */
    public void checkAllowed(TokenRealm realm, String username, String ip) {
        if (counter.get(accountKey(realm, username)) >= MAX_FAILURES_PER_ACCOUNT
                || counter.get(ipKey(realm, ip)) >= MAX_FAILURES_PER_IP) {
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, LOCKED_MESSAGE);
        }
    }

    /**
     * 记一次失败，返回给用户的异常：剩余 2 次及以内时提示还能试几次，用完时提示已锁定。
     */
    public BizException recordFailure(TokenRealm realm, String username, String ip) {
        long failures = counter.increment(accountKey(realm, username), WINDOW);
        counter.increment(ipKey(realm, ip), WINDOW);
        return failureMessage(failures);
    }

    public void reset(TokenRealm realm, String username) {
        counter.reset(accountKey(realm, username));
    }

    static BizException failureMessage(long failures) {
        long remaining = MAX_FAILURES_PER_ACCOUNT - failures;
        if (remaining <= 0) {
            return new BizException(ErrorCode.TOO_MANY_REQUESTS, LOCKED_MESSAGE);
        }
        if (remaining <= 2) {
            return new BizException(ErrorCode.LOGIN_FAILED, "用户名或密码错误，还可尝试 " + remaining + " 次");
        }
        return new BizException(ErrorCode.LOGIN_FAILED);
    }

    private static String accountKey(TokenRealm realm, String username) {
        // 登录名不区分大小写（库表排序规则 ai_ci），计数也按小写
        return "sgaa:login-fail:" + realm.code() + ":user:" + username.toLowerCase(Locale.ROOT);
    }

    private static String ipKey(TokenRealm realm, String ip) {
        return "sgaa:login-fail:" + realm.code() + ":ip:" + ip;
    }
}
