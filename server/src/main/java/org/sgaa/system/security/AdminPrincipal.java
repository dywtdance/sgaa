package org.sgaa.system.security;

import java.util.Collection;
import java.util.Set;

import org.sgaa.auth.security.AuthPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * 当前登录的后台账号。权限为该账号所有“启用”角色的权限编码并集，每次请求现查。
 *
 * @param permissions 权限编码，如 {@code member:audit}
 */
public record AdminPrincipal(long id, String username, String realName, boolean mustChangePassword,
        Set<String> permissions) implements AuthPrincipal {

    public AdminPrincipal {
        permissions = Set.copyOf(permissions);
    }

    @Override
    public Collection<? extends GrantedAuthority> authorities() {
        return permissions.stream().map(SimpleGrantedAuthority::new).toList();
    }

    public boolean hasPermission(String code) {
        return permissions.contains(code);
    }
}
