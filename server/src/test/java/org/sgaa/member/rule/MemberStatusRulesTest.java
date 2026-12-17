package org.sgaa.member.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MemberStatusRulesTest {

    @Test
    void reviewOnlyAppliesToPendingApplications() {
        assertTrue(MemberStatusRules.canApprove("pending"));
        assertTrue(MemberStatusRules.canReject("pending"));
        for (String s : new String[] {"approved", "rejected", "disabled"}) {
            assertFalse(MemberStatusRules.canApprove(s), s);
            assertFalse(MemberStatusRules.canReject(s), s);
        }
    }

    @Test
    void onlyRejectedCanResubmit() {
        assertTrue(MemberStatusRules.canResubmit("rejected"));
        assertFalse(MemberStatusRules.canResubmit("pending"));
        assertFalse(MemberStatusRules.canResubmit("approved"));
        assertFalse(MemberStatusRules.canResubmit("disabled"));
    }

    @Test
    void disableAndRestore() {
        assertTrue(MemberStatusRules.canDisable("approved"));
        assertTrue(MemberStatusRules.canDisable("pending"));
        assertTrue(MemberStatusRules.canDisable("rejected"));
        assertFalse(MemberStatusRules.canDisable("disabled"));
        assertTrue(MemberStatusRules.canRestore("disabled"));
        assertFalse(MemberStatusRules.canRestore("approved"));
        assertEquals("approved", MemberStatusRules.restoredStatus(true));
        assertEquals("pending", MemberStatusRules.restoredStatus(false));
        assertEquals("已停用", MemberStatusRules.label("disabled"));
    }

    @Test
    void applicationFieldsAreCheckedInFormOrder() {
        int year = 2026;
        assertNull(MemberProfileRules.checkApplication("李明", 2016, "计算机系", "2012A01", "13800000000", "li@example.com", null, null, year));
        assertNull(MemberProfileRules.checkApplication("李明", 2030, "计算机系", null, null, "li@example.com", "王老师", "备注", year));
        assertEquals("姓名为 2–20 个字", MemberProfileRules.checkApplication("李", 2016, "计算机系", null, "13800000000", null, null, null, year));
        assertEquals("毕业年份应在 1950–2030 之间", MemberProfileRules.checkApplication("李明", 2031, "计算机系", null, "13800000000", null, null, null, year));
        assertEquals("请填写院系专业", MemberProfileRules.checkApplication("李明", 2016, " ", null, "13800000000", null, null, null, year));
        assertEquals("学号为 1–20 位字母或数字", MemberProfileRules.checkApplication("李明", 2016, "计算机系", "2012-01", "13800000000", null, null, null, year));
        assertEquals("请填写邮箱", MemberProfileRules.checkApplication("李明", 2016, "计算机系", null, "13800000000", null, null, null, year));
        assertEquals("请填写邮箱", MemberProfileRules.checkApplication("李明", 2016, "计算机系", null, " ", "", null, null, year));
        assertEquals("推荐人最多 20 个字", MemberProfileRules.checkApplication("李明", 2016, "计算机系", null, null, "li@example.com", "王".repeat(21), null, year));
        assertEquals("备注最多 500 个字", MemberProfileRules.checkApplication("李明", 2016, "计算机系", null, null, "li@example.com", null, "x".repeat(501), year));
    }
}
