package org.sgaa.member.rule;

/**
 * 会员状态流转（docs/spec/SPEC.md 2.1、2.2）。纯函数，单元测试见 MemberStatusRulesTest。
 *
 * <pre>
 *   提交申请 ─▶ pending ──通过──▶ approved
 *                 │  ▲              │
 *              驳回│  │重新提交        │停用
 *                 ▼  │              ▼
 *              rejected ──停用──▶ disabled ──恢复──▶ approved（曾通过）或 pending（未通过过）
 * </pre>
 */
public final class MemberStatusRules {

    public static final String PENDING = "pending";
    public static final String APPROVED = "approved";
    public static final String REJECTED = "rejected";
    public static final String DISABLED = "disabled";

    private MemberStatusRules() {
    }

    public static boolean canApprove(String status) {
        return PENDING.equals(status);
    }

    public static boolean canReject(String status) {
        return PENDING.equals(status);
    }

    public static boolean canResubmit(String status) {
        return REJECTED.equals(status);
    }

    public static boolean canDisable(String status) {
        return PENDING.equals(status) || APPROVED.equals(status) || REJECTED.equals(status);
    }

    public static boolean canRestore(String status) {
        return DISABLED.equals(status);
    }

    /** 恢复后的状态：通过过认证的回到已认证，否则回到待审核。 */
    public static String restoredStatus(boolean everApproved) {
        return everApproved ? APPROVED : PENDING;
    }

    public static String label(String status) {
        return switch (status) {
            case PENDING -> "待审核";
            case APPROVED -> "已认证";
            case REJECTED -> "已驳回";
            case DISABLED -> "已停用";
            default -> status;
        };
    }
}
