package org.sgaa.auth.security;

import java.util.Collection;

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
}
