package org.sgaa.member.emailcode;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 邮箱验证码在 Redis 里的存取（docs/database.md 第 1 节：邮箱验证码只放 Redis，不进数据库）。
 *
 * <p>每个验证码是一个 Hash：{@code code} 验证码，{@code fails} 已输错次数，整个键带过期时间。
 * 保存与比对各用一段 Lua 脚本原子完成：比对时“读出、比较、加错误次数、到上限即删除”不会被并发请求穿插，
 * 不能靠同时发很多请求多猜几次。键名由调用方拼好，不含邮箱原文（EmailCodeService）。
 */
@Component
@RequiredArgsConstructor
public class EmailCodeStore {

    /** 比对结果：没有这个验证码（从未获取、已过期、已用过或因输错太多被作废）。 */
    public static final long MISSING = -1;
    /** 比对结果：正确。正数为累计输错次数（含本次）。 */
    public static final long MATCHED = 0;

    private static final RedisScript<Long> SAVE = RedisScript.of("""
            redis.call('DEL', KEYS[1])
            redis.call('HSET', KEYS[1], 'code', ARGV[1], 'fails', 0)
            redis.call('PEXPIRE', KEYS[1], ARGV[2])
            return 1
            """, Long.class);

    private static final RedisScript<Long> CHECK = RedisScript.of("""
            local code = redis.call('HGET', KEYS[1], 'code')
            if not code then
                return -1
            end
            if code == ARGV[1] then
                return 0
            end
            local n = redis.call('HINCRBY', KEYS[1], 'fails', 1)
            if n >= tonumber(ARGV[2]) then
                redis.call('DEL', KEYS[1])
            end
            return n
            """, Long.class);

    static final RedisScript<Long> CHECK_AND_DELETE = RedisScript.of("""
            local code = redis.call('HGET', KEYS[1], 'code')
            if not code then
                return -1
            end
            if code == ARGV[1] then
                redis.call('DEL', KEYS[1])
                return 0
            end
            local n = redis.call('HINCRBY', KEYS[1], 'fails', 1)
            if n >= tonumber(ARGV[2]) then
                redis.call('DEL', KEYS[1])
            end
            return n
            """, Long.class);

    private final StringRedisTemplate redis;

    /** 保存新验证码；同一个键上的旧验证码随即失效，错误次数从 0 算起。 */
    public void save(String key, String code, Duration ttl) {
        redis.execute(SAVE, List.of(key), code, Long.toString(ttl.toMillis()));
    }

    /**
     * 比对但不作废：正确时验证码仍保留，等业务数据写好后再调用 {@link #delete}，
     * 这样资料里别的地方要改时不用重新获取验证码。
     *
     * @return {@link #MISSING}、{@link #MATCHED}，或累计输错次数（到 {@code maxFailures} 时验证码已被删除）
     */
    public long check(String key, String code, int maxFailures) {
        Long r = redis.execute(CHECK, List.of(key), code, Integer.toString(maxFailures));
        return r == null ? MISSING : r;
    }

    /**
     * 比对并在正确时原子删除，保证并发提交同一验证码只有一个能通过。
     *
     * @return {@link #MISSING}、{@link #MATCHED}（已删除），或累计输错次数（到 {@code maxFailures} 时验证码已被删除）
     */
    public long checkAndDelete(String key, String code, int maxFailures) {
        Long r = redis.execute(CHECK_AND_DELETE, List.of(key), code, Integer.toString(maxFailures));
        return r == null ? MISSING : r;
    }

    public void delete(String key) {
        redis.delete(key);
    }

    /**
     * 开始一段冷却（同一邮箱两次获取之间的最短间隔）。
     *
     * @return 0 表示冷却已开始，可以发送；大于 0 表示还在上一段冷却里，值为剩余秒数
     */
    public long startCooldown(String key, Duration cooldown) {
        if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "1", cooldown))) {
            return 0;
        }
        Long left = redis.getExpire(key, TimeUnit.SECONDS);
        return left == null || left < 1 ? 1 : left;
    }
}
