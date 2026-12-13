package org.sgaa.auth.security;

import java.util.Optional;

/**
 * 按账号 id 加载当前身份。每个带令牌的请求调用一次，账号不存在或不可用时返回空（按未登录处理）。
 */
@FunctionalInterface
public interface PrincipalLoader {

    Optional<? extends AuthPrincipal> load(long id);
}
