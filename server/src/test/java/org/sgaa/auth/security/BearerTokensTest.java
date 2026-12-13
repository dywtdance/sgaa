package org.sgaa.auth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class BearerTokensTest {

    @Test
    void parsesBearerHeader() {
        assertEquals("aaa.bbb.ccc", BearerTokens.parse("Bearer aaa.bbb.ccc"));
        assertEquals("aaa.bbb.ccc", BearerTokens.parse("bearer aaa.bbb.ccc "));
        assertEquals("a-_1.b-_2.c-_3", BearerTokens.parse("Bearer a-_1.b-_2.c-_3"));
    }

    @Test
    void rejectsOtherSchemesAndMalformedTokens() {
        assertNull(BearerTokens.parse(null));
        assertNull(BearerTokens.parse("Basic dXNlcjpwYXNz"));
        assertNull(BearerTokens.parse("Bearer "));
        assertNull(BearerTokens.parse("Bearer aaa.bbb"));
        assertNull(BearerTokens.parse("Bearer aaa.bbb.ccc.ddd"));
        assertNull(BearerTokens.parse("Bearer aaa.bbb.c=c"));
        assertNull(BearerTokens.parse("Bearer " + "a".repeat(5000) + ".b.c"));
    }
}
