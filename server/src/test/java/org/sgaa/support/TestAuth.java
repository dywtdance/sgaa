package org.sgaa.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.token.JwtTokenService;

/** 测试用的登录态配置。密钥为虚构的测试值，与任何环境无关。 */
public final class TestAuth {

    public static final String MEMBER_SECRET = "test-member-secret-0123456789abcdefghij";
    public static final String ADMIN_SECRET = "test-admin-secret-0123456789abcdefghijk";
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    public static final Instant NOW = Instant.parse("2026-09-01T02:00:00Z");

    private TestAuth() {
    }

    public static AuthProperties properties() {
        return properties(MEMBER_SECRET, ADMIN_SECRET);
    }

    public static AuthProperties properties(String memberSecret, String adminSecret) {
        return new AuthProperties(Duration.ofMinutes(15), Duration.ofSeconds(30), false, "Strict",
                new AuthProperties.Realm(memberSecret, Duration.ofDays(30), "sgaa_rt", "/api/auth"),
                new AuthProperties.Realm(adminSecret, Duration.ofDays(7), "sgaa_admin_rt", "/api/admin/auth"));
    }

    public static Clock fixedClock() {
        return Clock.fixed(NOW, ZONE);
    }

    /** 与 {@link #fixedClock()} 同一时刻的 JwtTokenService。 */
    public static JwtTokenService jwtTokenService() {
        return new JwtTokenService(properties(), fixedClock(), false);
    }
}
