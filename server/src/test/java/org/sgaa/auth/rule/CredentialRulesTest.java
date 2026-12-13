package org.sgaa.auth.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class CredentialRulesTest {

    @Test
    void usernameMustStartWithLetterAndUseSafeCharacters() {
        assertNull(CredentialRules.checkUsername("admin"));
        assertNull(CredentialRules.checkUsername("li_ming2016"));
        assertEquals("请输入登录名", CredentialRules.checkUsername(""));
        assertEquals("登录名长度为 4–32 位", CredentialRules.checkUsername("abc"));
        assertEquals("登录名长度为 4–32 位", CredentialRules.checkUsername("a".repeat(33)));
        assertEquals("登录名以字母开头，只能包含字母、数字和下划线", CredentialRules.checkUsername("2016li"));
        assertEquals("登录名以字母开头，只能包含字母、数字和下划线", CredentialRules.checkUsername("li ming"));
        assertEquals("登录名以字母开头，只能包含字母、数字和下划线", CredentialRules.checkUsername("李明同学"));
    }

    @Test
    void passwordNeedsLettersAndDigits() {
        assertNull(CredentialRules.checkPassword("abc12345", "admin"));
        assertNull(CredentialRules.checkPassword("Pa55-word!", null));
        assertEquals("请输入密码", CredentialRules.checkPassword(null, "admin"));
        assertEquals("密码长度为 8–64 位", CredentialRules.checkPassword("abc1234", "admin"));
        assertEquals("密码长度为 8–64 位", CredentialRules.checkPassword("a1".repeat(33), "admin"));
        assertEquals("密码至少包含一个字母和一个数字", CredentialRules.checkPassword("abcdefgh", "admin"));
        assertEquals("密码至少包含一个字母和一个数字", CredentialRules.checkPassword("12345678", "admin"));
        assertEquals("密码不能包含空格", CredentialRules.checkPassword("abc 12345", "admin"));
    }

    @Test
    void passwordMustDifferFromUsernameIgnoringCase() {
        assertNotNull(CredentialRules.checkPassword("Admin2026", "admin2026"));
        assertNull(CredentialRules.checkPassword("admin2026x", "admin2026"));
    }
}
