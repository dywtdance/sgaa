package org.sgaa.auth.rule;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 收到一个 refresh token 时该怎么处理。纯函数，单元测试见 RefreshTokenRulesTest。
 *
 * <p>每次刷新都“轮换”：旧令牌标记为已使用，换发同一令牌链（family_id）下的新令牌。
 * 已使用的旧令牌再次出现，说明它可能被人拿走了：
 * <ul>
 *   <li>在宽限期内（默认 30 秒）：多半是同一浏览器的多个标签页同时刷新，旧 Cookie 在新 Cookie 写回之前已经发出。
 *       只发新的 access token，不再换 Cookie（浏览器里已经是新令牌）。</li>
 *   <li>超过宽限期：按盗用处理，作废该账号的全部令牌（AGENTS.md 3.3），所有设备（包括真正的用户）都要重新登录。</li>
 * </ul>
 */
public final class RefreshTokenRules {

    public enum Decision {
        /** 正常：轮换出新令牌 */
        ROTATE,
        /** 宽限期内的重复使用：只发 access token */
        GRACE,
        /** 超过宽限期的重复使用：作废该账号的全部令牌 */
        REUSE_DETECTED,
        EXPIRED,
        REVOKED
    }

    private RefreshTokenRules() {
    }

    public static Decision decide(LocalDateTime expiresAt, LocalDateTime usedAt, LocalDateTime revokedAt,
            LocalDateTime now, Duration grace) {
        if (revokedAt != null) {
            return Decision.REVOKED;
        }
        if (usedAt != null) {
            return now.isAfter(usedAt.plus(grace)) ? Decision.REUSE_DETECTED : Decision.GRACE;
        }
        if (!now.isBefore(expiresAt)) {
            return Decision.EXPIRED;
        }
        return Decision.ROTATE;
    }
}
