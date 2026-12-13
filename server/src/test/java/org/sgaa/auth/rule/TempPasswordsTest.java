package org.sgaa.auth.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

class TempPasswordsTest {

    @Test
    void everyGeneratedPasswordSatisfiesThePasswordRules() {
        Random random = new Random(2026);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            String p = TempPasswords.generate(random);
            assertEquals(TempPasswords.LENGTH, p.length());
            assertNull(CredentialRules.checkPassword(p, "admin"), p);
            assertTrue(p.chars().noneMatch(c -> "0O1lIi".indexOf(c) >= 0), "不含易混淆字符：" + p);
            seen.add(p);
        }
        assertEquals(2000, seen.size());
    }

    @Test
    void validityIs72Hours() {
        assertEquals(72, TempPasswords.VALIDITY.toHours());
    }
}
