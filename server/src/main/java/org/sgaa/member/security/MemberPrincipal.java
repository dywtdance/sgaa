package org.sgaa.member.security;

import java.util.Collection;
import java.util.List;

import org.sgaa.auth.security.AuthPrincipal;
import org.sgaa.common.ErrorCode;
import org.sgaa.member.rule.InteractionAccess;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * 当前登录的会员。前台资格只看 member.status（docs/database.md“会员与账号”）：
 * 已认证（approved）才有互动权限，待审核、已驳回、已停用的会员能登录、看到自己的状态，互动权限与游客相同。
 *
 * @param status pending / approved / rejected / disabled
 */
public record MemberPrincipal(long id, String status, boolean mustChangePassword) implements AuthPrincipal {

    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_APPROVED = "approved";
    public static final String STATUS_REJECTED = "rejected";
    public static final String STATUS_DISABLED = "disabled";

    /** 所有已登录会员都有。 */
    public static final String AUTHORITY_MEMBER = "MEMBER";
    /** 已认证会员才有：点赞、收藏、评论、留言、报名等接口用 {@code @PreAuthorize("hasAuthority('MEMBER_APPROVED')")}。 */
    public static final String AUTHORITY_APPROVED = "MEMBER_APPROVED";

    public boolean approved() {
        return STATUS_APPROVED.equals(status);
    }

    /** 待审核、已驳回为 MEMBER_NOT_APPROVED，已停用为 ACCOUNT_DISABLED（member.rule.InteractionAccess）。 */
    @Override
    public ErrorCode accessDeniedCode() {
        ErrorCode denial = InteractionAccess.denial(status);
        return denial == null ? ErrorCode.FORBIDDEN : denial;
    }

    @Override
    public Collection<? extends GrantedAuthority> authorities() {
        return approved()
                ? List.of(new SimpleGrantedAuthority(AUTHORITY_MEMBER), new SimpleGrantedAuthority(AUTHORITY_APPROVED))
                : List.of(new SimpleGrantedAuthority(AUTHORITY_MEMBER));
    }
}
