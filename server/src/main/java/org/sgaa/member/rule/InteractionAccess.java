package org.sgaa.member.rule;

import org.sgaa.common.ErrorCode;

/**
 * 前台互动资格的唯一判定处（docs/spec/SPEC.md 2.3 权限矩阵，AGENTS.md 第 2 节“权限判定集中在后端一处”），
 * 取代原型的 getEffectiveRole()、canInteract()。点赞、收藏、评论、留言、报名、“我的收藏”筛选都按这里判定。
 *
 * <ul>
 *   <li>游客：{@link ErrorCode#UNAUTHORIZED}，前端去登录或认证页；</li>
 *   <li>待审核、已驳回：{@link ErrorCode#MEMBER_NOT_APPROVED}，前端去校友认证页；</li>
 *   <li>已停用：{@link ErrorCode#ACCOUNT_DISABLED}，前端只提示联系秘书处；</li>
 *   <li>已认证：放行（后台人员在前台以关联的会员账号互动，同样看会员状态，docs/database.md 4.5）。</li>
 * </ul>
 * 纯函数，不依赖 Spring 与数据库。
 */
public final class InteractionAccess {

    private InteractionAccess() {
    }

    /**
     * @param status 会员状态；游客传 null
     * @return 不能互动时的错误码；能互动时返回 null
     */
    public static ErrorCode denial(String status) {
        if (status == null) {
            return ErrorCode.UNAUTHORIZED;
        }
        return switch (status) {
            case MemberStatusRules.APPROVED -> null;
            case MemberStatusRules.DISABLED -> ErrorCode.ACCOUNT_DISABLED;
            default -> ErrorCode.MEMBER_NOT_APPROVED;
        };
    }

    public static boolean canInteract(String status) {
        return denial(status) == null;
    }
}
