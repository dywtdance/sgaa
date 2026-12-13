package org.sgaa.auth.token;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.sgaa.auth.TokenRealm;
import org.sgaa.support.TestAuth;

class JwtTokenServiceTest {

    private final JwtTokenService service = TestAuth.jwtTokenService();

    @Test
    void issuedTokenVerifiesInItsOwnRealm() {
        IssuedToken token = service.issue(TokenRealm.ADMIN, 42);
        assertEquals(900, token.expiresIn());
        assertEquals(Optional.of(42L), service.verify(TokenRealm.ADMIN, token.value()));
    }

    @Test
    void memberTokenIsRejectedByAdminRealmAndViceVersa() {
        String member = service.issue(TokenRealm.MEMBER, 7).value();
        String admin = service.issue(TokenRealm.ADMIN, 7).value();
        assertEquals(Optional.empty(), service.verify(TokenRealm.ADMIN, member));
        assertEquals(Optional.empty(), service.verify(TokenRealm.MEMBER, admin));
    }

    @Test
    void claimsCarryOnlyIdentifiers() {
        String token = service.issue(TokenRealm.ADMIN, 42).value();
        String header = decode(token.split("\\.")[0]);
        String payload = decode(token.split("\\.")[1]);
        assertTrue(header.contains("\"alg\":\"HS256\""), header);
        assertTrue(header.contains("\"typ\":\"JWT\""), header);
        assertTrue(payload.contains("\"sub\":\"42\""), payload);
        assertTrue(payload.contains("\"iss\":\"sgaa\""), payload);
        assertTrue(payload.contains("\"aud\""), payload);
    }

    @Test
    void expiredTokenIsRejectedAfterClockSkew() {
        String token = service.issue(TokenRealm.MEMBER, 1).value();
        JwtTokenService later = new JwtTokenService(TestAuth.properties(),
                Clock.offset(TestAuth.fixedClock(), Duration.ofMinutes(15).plusSeconds(20)), false);
        assertEquals(Optional.of(1L), later.verify(TokenRealm.MEMBER, token), "30 秒时钟偏差以内仍有效");
        JwtTokenService muchLater = new JwtTokenService(TestAuth.properties(),
                Clock.offset(TestAuth.fixedClock(), Duration.ofMinutes(16)), false);
        assertEquals(Optional.empty(), muchLater.verify(TokenRealm.MEMBER, token));
    }

    @Test
    void tamperedOrForeignTokensAreRejected() {
        String token = service.issue(TokenRealm.ADMIN, 1).value();
        String[] parts = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(decode(parts[1]).replace("\"sub\":\"1\"", "\"sub\":\"2\"").getBytes(StandardCharsets.UTF_8));
        assertEquals(Optional.empty(), service.verify(TokenRealm.ADMIN, parts[0] + "." + forgedPayload + "." + parts[2]));

        JwtTokenService other = new JwtTokenService(TestAuth.properties(
                "another-member-secret-0123456789abcdefgh", "another-admin-secret-0123456789abcdefghi"),
                TestAuth.fixedClock(), false);
        assertEquals(Optional.empty(), other.verify(TokenRealm.ADMIN, token));
        assertEquals(Optional.empty(), service.verify(TokenRealm.ADMIN, "not.a.jwt"));
    }

    @Test
    void unsignedTokenIsRejected() {
        String token = service.issue(TokenRealm.ADMIN, 1).value();
        String none = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        assertEquals(Optional.empty(), service.verify(TokenRealm.ADMIN, none + "." + token.split("\\.")[1] + "."));
    }

    @Test
    void secretsMustBeLongEnoughAndDifferent() {
        Clock clock = TestAuth.fixedClock();
        IllegalStateException tooShort = assertThrows(IllegalStateException.class,
                () -> new JwtTokenService(TestAuth.properties("short", TestAuth.ADMIN_SECRET), clock, true));
        assertTrue(tooShort.getMessage().contains("SGAA_JWT_SECRET"));
        assertThrows(IllegalStateException.class, () -> new JwtTokenService(
                TestAuth.properties(TestAuth.ADMIN_SECRET, TestAuth.ADMIN_SECRET), clock, true));
        IllegalStateException missing = assertThrows(IllegalStateException.class,
                () -> new JwtTokenService(TestAuth.properties(TestAuth.MEMBER_SECRET, ""), clock, false));
        assertTrue(missing.getMessage().contains("SGAA_ADMIN_JWT_SECRET"));
    }

    @Test
    void blankSecretsFallBackToRandomKeysInDevelopment() {
        JwtTokenService dev = new JwtTokenService(TestAuth.properties("", ""), TestAuth.fixedClock(), true);
        String token = dev.issue(TokenRealm.ADMIN, 5).value();
        assertEquals(Optional.of(5L), dev.verify(TokenRealm.ADMIN, token));
        assertEquals(Optional.empty(), dev.verify(TokenRealm.MEMBER, dev.issue(TokenRealm.ADMIN, 5).value()));
        assertNotEquals(token, new JwtTokenService(TestAuth.properties("", ""), TestAuth.fixedClock(), true)
                .issue(TokenRealm.ADMIN, 5).value());
    }

    private static String decode(String part) {
        return new String(Base64.getUrlDecoder().decode(part), StandardCharsets.UTF_8);
    }
}
