package org.sgaa.auth.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.sgaa.auth.rule.RefreshTokenRules.Decision;

class RefreshTokenRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 9, 1, 10, 0, 0);
    private static final LocalDateTime EXPIRES = NOW.plusDays(30);
    private static final Duration GRACE = Duration.ofSeconds(30);

    @Test
    void unusedValidTokenRotates() {
        assertEquals(Decision.ROTATE, RefreshTokenRules.decide(EXPIRES, null, null, NOW, GRACE));
    }

    @Test
    void expiredTokenIsRejected() {
        assertEquals(Decision.EXPIRED, RefreshTokenRules.decide(NOW, null, null, NOW, GRACE));
        assertEquals(Decision.EXPIRED, RefreshTokenRules.decide(NOW.minusSeconds(1), null, null, NOW, GRACE));
    }

    @Test
    void revokedWinsOverEverythingElse() {
        assertEquals(Decision.REVOKED, RefreshTokenRules.decide(EXPIRES, null, NOW.minusDays(1), NOW, GRACE));
        assertEquals(Decision.REVOKED, RefreshTokenRules.decide(EXPIRES, NOW.minusSeconds(5), NOW.minusSeconds(1), NOW, GRACE));
    }

    @Test
    void reuseWithinGraceIsConcurrentRefresh() {
        assertEquals(Decision.GRACE, RefreshTokenRules.decide(EXPIRES, NOW.minusSeconds(5), null, NOW, GRACE));
        assertEquals(Decision.GRACE, RefreshTokenRules.decide(EXPIRES, NOW.minusSeconds(30), null, NOW, GRACE));
    }

    @Test
    void reuseAfterGraceIsTheft() {
        assertEquals(Decision.REUSE_DETECTED, RefreshTokenRules.decide(EXPIRES, NOW.minusSeconds(31), null, NOW, GRACE));
        assertEquals(Decision.REUSE_DETECTED, RefreshTokenRules.decide(NOW.minusDays(1), NOW.minusDays(2), null, NOW, GRACE));
    }
}
