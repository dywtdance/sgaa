package org.sgaa.member.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

class MemberProfileRulesTest {

    @Test
    void mainlandPhoneExamples() {
        assertTrue(MemberProfileRules.isMainlandPhone("13800138000"));
        assertTrue(MemberProfileRules.isMainlandPhone(" 19912345678 "));
        assertFalse(MemberProfileRules.isMainlandPhone("12800138000"), "第二位不能是 2");
        assertFalse(MemberProfileRules.isMainlandPhone("1380013800"), "10 位");
        assertFalse(MemberProfileRules.isMainlandPhone("138001380001"), "12 位");
        assertFalse(MemberProfileRules.isMainlandPhone("1380013800a"));
        assertFalse(MemberProfileRules.isMainlandPhone(null));
        assertFalse(MemberProfileRules.isMainlandPhone("138 0013 8000"));
    }

    /** 原型 Property 5：手机号校验。随机生成 500 个合法号码和 500 个非法号码。 */
    @Test
    void mainlandPhoneProperty() {
        Random random = new Random(20261208L);
        for (int i = 0; i < 500; i++) {
            StringBuilder ok = new StringBuilder("1").append(3 + random.nextInt(7));
            for (int k = 0; k < 9; k++) {
                ok.append(random.nextInt(10));
            }
            assertTrue(MemberProfileRules.isMainlandPhone(ok.toString()), ok.toString());

            String bad = switch (random.nextInt(4)) {
                case 0 -> ok.substring(0, 10 - random.nextInt(5));          // 太短
                case 1 -> ok + String.valueOf(random.nextInt(10));            // 太长
                case 2 -> "1" + random.nextInt(3) + ok.substring(2);         // 第二位 0–2
                default -> (2 + random.nextInt(8)) + ok.substring(1);        // 首位不是 1
            };
            assertFalse(MemberProfileRules.isMainlandPhone(bad), bad);
        }
    }

    @Test
    void email() {
        assertTrue(MemberProfileRules.isEmail("zhangmy@alumni.example"));
        assertTrue(MemberProfileRules.isEmail(" a.b+c@d.co "));
        assertFalse(MemberProfileRules.isEmail("a@b"));
        assertFalse(MemberProfileRules.isEmail("a b@c.d"));
        assertFalse(MemberProfileRules.isEmail("a@b@c.d"));
        assertFalse(MemberProfileRules.isEmail(""));
    }

    @Test
    void realNameCountsCharactersAfterTrim() {
        assertTrue(MemberProfileRules.isValidRealName("林晓晴"));
        assertTrue(MemberProfileRules.isValidRealName("  张三  "));
        assertFalse(MemberProfileRules.isValidRealName("张"));
        assertFalse(MemberProfileRules.isValidRealName("　张　"));
        assertTrue(MemberProfileRules.isValidRealName("一二三四五六七八九十一二三四五六七八九十"));
        assertFalse(MemberProfileRules.isValidRealName("一二三四五六七八九十一二三四五六七八九十一"));
    }

    @Test
    void gradYearRange() {
        assertTrue(MemberProfileRules.isValidGradYear(1950, 2026));
        assertTrue(MemberProfileRules.isValidGradYear(2030, 2026));
        assertFalse(MemberProfileRules.isValidGradYear(1949, 2026));
        assertFalse(MemberProfileRules.isValidGradYear(2031, 2026));
        assertFalse(MemberProfileRules.isValidGradYear(null, 2026));
    }

    @Test
    void studentNo() {
        assertTrue(MemberProfileRules.isValidStudentNo("2016A001"));
        assertTrue(MemberProfileRules.isValidStudentNo("a"));
        assertTrue(MemberProfileRules.isValidStudentNo("12345678901234567890"));
        assertFalse(MemberProfileRules.isValidStudentNo("123456789012345678901"));
        assertFalse(MemberProfileRules.isValidStudentNo("2016-001"));
        assertFalse(MemberProfileRules.isValidStudentNo("学号"));
        assertFalse(MemberProfileRules.isValidStudentNo(""));
    }

    @Test
    void emailIsRequiredAndPhoneIsOptional() {
        assertEquals("请填写邮箱", MemberProfileRules.checkContact("13800138000", " "));
        assertEquals("请填写邮箱", MemberProfileRules.checkContact(null, null));
        assertNull(MemberProfileRules.checkContact(null, "a@b.cn"));
        assertNull(MemberProfileRules.checkContact(" ", "a@b.cn"));
        assertNull(MemberProfileRules.checkContact("13800138000", "a@b.cn"));
        assertEquals("请输入 11 位中国大陆手机号", MemberProfileRules.checkContact("123", "a@b.cn"));
        assertEquals("请输入有效的邮箱地址", MemberProfileRules.checkContact("13800138000", "ab.cn"));
        assertEquals("请输入有效的邮箱地址", MemberProfileRules.checkContact("123", "ab.cn"), "先查邮箱");
    }

    @Test
    void emailLength() {
        String local = "a".repeat(120);
        assertNull(MemberProfileRules.checkEmail(local + "@b.cn"), "125 个字符");
        assertNull(MemberProfileRules.checkEmail(" " + "a".repeat(123) + "@b.cn "), "128 个字符，首尾空白不算");
        assertEquals("邮箱最多 128 个字符", MemberProfileRules.checkEmail("a".repeat(124) + "@b.cn"));
    }

    @Test
    void profileEditRejectsReadOnlyAndUnknownFields() {
        assertNull(MemberProfileRules.checkAllowedProfileFields(Set.of("nickname", "major", "phone", "bio")));
        assertNull(MemberProfileRules.checkAllowedProfileFields(Set.of("major")));
        assertEquals("姓名与毕业年份只读，如需修改请联系秘书处",
                MemberProfileRules.checkAllowedProfileFields(Set.of("major", "realName")));
        assertEquals("姓名与毕业年份只读，如需修改请联系秘书处",
                MemberProfileRules.checkAllowedProfileFields(Set.of("major", "gradYear")));
        assertEquals("姓名与毕业年份只读，如需修改请联系秘书处",
                MemberProfileRules.checkAllowedProfileFields(Set.of("real_name")));
        assertTrue(MemberProfileRules.checkAllowedProfileFields(Set.of("major", "status")).contains("只读字段"));
        assertTrue(MemberProfileRules.checkAllowedProfileFields(Set.of("memberId")).contains("只读字段"));
        assertTrue(MemberProfileRules.checkAllowedProfileFields(Set.of("email")).contains("只读字段"));
    }

    @Test
    void profileEditValidation() {
        assertNull(MemberProfileRules.checkProfileEdit("远航", "计算机科学", "13800001001", "校友简介"));
        assertNull(MemberProfileRules.checkProfileEdit(null, "计算机科学", "", ""));
        assertEquals("请填写昵称", MemberProfileRules.checkProfileEdit("   ", "计算机科学", null, null));
        assertEquals("昵称最多 32 个字", MemberProfileRules.checkProfileEdit("名".repeat(33), "计算机科学", null, null));
        assertEquals("请填写院系专业", MemberProfileRules.checkProfileEdit("远航", " ", null, null));
        assertEquals("院系专业最多 64 个字", MemberProfileRules.checkProfileEdit("远航", "专".repeat(65), null, null));
        assertEquals("请输入 11 位中国大陆手机号", MemberProfileRules.checkProfileEdit("远航", "计算机科学", "12345", null));
        assertEquals("个人简介最多 500 个字", MemberProfileRules.checkProfileEdit("远航", "计算机科学", null, "简".repeat(501)));
    }
}
