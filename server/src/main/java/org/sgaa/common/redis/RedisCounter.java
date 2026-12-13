package org.sgaa.common.redis;

import java.time.Duration;
import java.util.List;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 基于 Redis 的固定窗口计数器，用于登录失败次数、验证码申请频率等限流。
 *
 * <p>“加一并在首次计数时设置过期时间”用一段 Lua 脚本原子完成，避免加一成功、设过期失败后计数永不过期。
 * 键名统一以 {@code sgaa:} 开头；测试环境与本机开发用不同的 Redis 库（application-dev.yml），互不影响。
 */
@Component
@RequiredArgsConstructor
public class RedisCounter {

    private static final RedisScript<Long> INCREMENT_WITH_TTL = RedisScript.of("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return n
            """, Long.class);

    private final StringRedisTemplate redis;

    /** 计数加一并返回加一后的值；窗口从第一次计数开始算。 */
    public long increment(String key, Duration window) {
        Long n = redis.execute(INCREMENT_WITH_TTL, List.of(key), Long.toString(window.toMillis()));
        return n == null ? 0 : n;
    }

    /** 当前计数；键不存在（从未计数或窗口已过）时为 0。 */
    public long get(String key) {
        String value = redis.opsForValue().get(key);
        return value == null ? 0 : Long.parseLong(value);
    }

    public void reset(String key) {
        redis.delete(key);
    }
}
