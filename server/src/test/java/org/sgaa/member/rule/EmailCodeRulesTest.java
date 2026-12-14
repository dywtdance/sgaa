package org.sgaa.member.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

class EmailCodeRulesTest {

    @Test
    void codesAreSixDigitsAndCoverAllDigits() {
        Random random = new Random(20261214L);
        Set<Character> firstDigits = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            String code = EmailCodeRules.newCode(random);
            assertTrue(code.matches("\\d{6}"), code);
            firstDigits.add(code.charAt(0));
        }
        assertEquals(10, firstDigits.size(), "首位 0–9 都会出现，包括 0");
    }

    @Test
    void wellFormed() {
        assertTrue(EmailCodeRules.isWellFormed("012345"));
        assertTrue(EmailCodeRules.isWellFormed(" 012345 "), "首尾空白不算");
        assertFalse(EmailCodeRules.isWellFormed("12345"));
        assertFalse(EmailCodeRules.isWellFormed("1234567"));
        assertFalse(EmailCodeRules.isWellFormed("12a456"));
        assertFalse(EmailCodeRules.isWellFormed("１２３４５６"), "全角数字不算");
        assertFalse(EmailCodeRules.isWellFormed(""));
        assertFalse(EmailCodeRules.isWellFormed(null));
    }

    @Test
    void emailsDifferingOnlyInCaseAreTheSame() {
        assertEquals("li.ming@example.com", EmailCodeRules.normalizeEmail(" Li.Ming@Example.COM "));
        assertEquals("", EmailCodeRules.normalizeEmail(null));
        assertTrue(EmailCodeRules.sameEmail("Li@Example.com", " li@example.com"));
        assertFalse(EmailCodeRules.sameEmail("li@example.com", "li2@example.com"));
        assertFalse(EmailCodeRules.sameEmail(null, "li@example.com"));
    }

    @Test
    void failureMessageCountsDown() {
        assertEquals("邮箱验证码错误，还可以再试 4 次", EmailCodeRules.failureMessage(1));
        assertEquals("邮箱验证码错误，还可以再试 1 次", EmailCodeRules.failureMessage(4));
        assertEquals("邮箱验证码错误次数过多，请重新获取", EmailCodeRules.failureMessage(5));
        assertEquals("邮箱验证码错误次数过多，请重新获取", EmailCodeRules.failureMessage(9));
    }
}
