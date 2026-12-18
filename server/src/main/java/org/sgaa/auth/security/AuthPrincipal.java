package org.sgaa.auth.security;

import java.util.Collection;

import org.sgaa.common.ErrorCode;
import org.springframework.security.core.GrantedAuthority;

/**
 * 已登录的账号：后台为 system.security.AdminPrincipal，前台为 member.security.MemberPrincipal。
 * 控制器里用 {@code @AuthenticationPrincipal AdminPrincipal me} 取得。
 */
public interface AuthPrincipal {

    long id();

    /** 初始密码或临时密码：改密前只能访问少数接口（{@link JwtAuthFilter}）。 */
    boolean mustChangePassword();

    /** 后台为权限编码（如 member:disable），供 {@code @PreAuthorize("hasAuthority('...')")} 校验。 */
    Collection<? extends GrantedAuthority> authorities();

    /**
     * 方法上的 {@code @PreAuthorize} 拒绝本账号时返回的错误码（common.GlobalExceptionHandler）。
     * 后台一律是 {@link ErrorCode#FORBIDDEN}；前台会员按认证状态区分，前端据此去认证页或提示联系秘书处。
     */
    default ErrorCode accessDeniedCode() {
        return ErrorCode.FORBIDDEN;
    }
}
