package org.sgaa.auth.token;

/**
 * 登录、刷新、改密的结果：access token 放响应体，refresh token 由控制器写进 Cookie。
 *
 * @param refreshToken       新的 refresh token 原文；宽限期内的并发刷新不换令牌，此时为 null，Cookie 保持不动
 * @param mustChangePassword 当前是初始密码或临时密码
 */
public record AuthTokens(IssuedToken accessToken, String refreshToken, boolean mustChangePassword) {

    @Override
    public String toString() {
        return "AuthTokens[" + accessToken + ", refreshRotated=" + (refreshToken != null)
                + ", mustChangePassword=" + mustChangePassword + "]";
    }
}
