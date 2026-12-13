package org.sgaa.auth.dto;

/**
 * 登录、刷新、改密后返回的 access token。refresh token 不在响应体里，只在 HttpOnly Cookie 里。
 *
 * @param accessToken        前端只放在内存里，随 Authorization 请求头发送
 * @param expiresIn          有效秒数
 * @param mustChangePassword 为 true 时前端直接进入改密页
 */
public record TokenResponse(String accessToken, long expiresIn, boolean mustChangePassword) {

    @Override
    public String toString() {
        return "TokenResponse[expiresIn=" + expiresIn + ", mustChangePassword=" + mustChangePassword + "]";
    }
}
