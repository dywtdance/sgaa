package org.sgaa.auth.token;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TokenHashesTest {

    @Test
    void sha256MatchesKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", TokenHashes.sha256Hex("abc"));
    }

    @Test
    void refreshTokensAreRandomAndWellFormed() {
        String a = TokenHashes.newRefreshToken();
        String b = TokenHashes.newRefreshToken();
        assertEquals(43, a.length());
        assertNotEquals(a, b);
        assertTrue(TokenHashes.isWellFormed(a));
        assertEquals(64, TokenHashes.sha256Hex(a).length());
    }

    @Test
    void malformedTokensAreRejectedBeforeLookup() {
        assertFalse(TokenHashes.isWellFormed(null));
        assertFalse(TokenHashes.isWellFormed(""));
        assertFalse(TokenHashes.isWellFormed("x".repeat(42)));
        assertFalse(TokenHashes.isWellFormed("x".repeat(42) + "="));
        assertFalse(TokenHashes.isWellFormed("' OR 1=1 --" + "x".repeat(32)));
    }
}
