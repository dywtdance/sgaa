package org.sgaa.member.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.sgaa.common.ErrorCode;
import org.sgaa.member.security.MemberPrincipal;

/** docs/spec/SPEC.md 2.3 权限矩阵中“点赞 / 收藏 / 评论”三行的每一格。 */
class InteractionAccessTest {

    @Test
    void matrix() {
        assertEquals(ErrorCode.UNAUTHORIZED, InteractionAccess.denial(null), "游客");
        assertEquals(ErrorCode.MEMBER_NOT_APPROVED, InteractionAccess.denial("pending"), "待审核");
        assertEquals(ErrorCode.MEMBER_NOT_APPROVED, InteractionAccess.denial("rejected"), "已驳回");
        assertEquals(ErrorCode.ACCOUNT_DISABLED, InteractionAccess.denial("disabled"), "已停用");
        assertNull(InteractionAccess.denial("approved"), "认证会员（含以关联会员账号发言的管理员）");
        assertEquals(ErrorCode.MEMBER_NOT_APPROVED, InteractionAccess.denial("unknown"), "未知状态按未认证处理");
    }

    @Test
    void onlyApprovedCanInteract() {
        assertTrue(InteractionAccess.canInteract("approved"));
        for (String status : new String[] {null, "pending", "rejected", "disabled"}) {
            assertFalse(InteractionAccess.canInteract(status), String.valueOf(status));
        }
    }

    @Test
    void memberPrincipalUsesTheSameRule() {
        assertEquals(ErrorCode.MEMBER_NOT_APPROVED, new MemberPrincipal(1, "pending", false).accessDeniedCode());
        assertEquals(ErrorCode.MEMBER_NOT_APPROVED, new MemberPrincipal(1, "rejected", false).accessDeniedCode());
        assertEquals(ErrorCode.ACCOUNT_DISABLED, new MemberPrincipal(1, "disabled", false).accessDeniedCode());
        // 已认证会员被拒绝只可能是别的权限，按普通 403
        assertEquals(ErrorCode.FORBIDDEN, new MemberPrincipal(1, "approved", false).accessDeniedCode());
    }
}
