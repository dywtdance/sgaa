package org.sgaa.auth.web;

import java.time.Duration;

import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/**
 * refresh token 的 Cookie：HttpOnly（前端脚本读不到）、SameSite=Strict、路径只到本领域的认证接口
 * （前台 {@code /api/auth}，后台 {@code /api/admin/auth}），其他接口的请求不会带上它。
 * Secure 由配置决定：测试服务器只有 http 时关闭，正式环境打开。
 */
@Component
@RequiredArgsConstructor
public class RefreshCookies {

    private final AuthProperties properties;

    public ResponseCookie issue(TokenRealm realm, String refreshToken) {
        AuthProperties.Realm config = properties.realm(realm);
        return base(config, refreshToken).maxAge(config.refreshTokenTtl()).build();
    }

    /** 让浏览器删除 Cookie：退出登录、刷新失败时使用。 */
    public ResponseCookie expire(TokenRealm realm) {
        return base(properties.realm(realm), "").maxAge(Duration.ZERO).build();
    }

    /** 读取请求里的 refresh token；没有时返回 null。格式校验由 RefreshTokenService 负责。 */
    public String read(HttpServletRequest request, TokenRealm realm) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String name = properties.realm(realm).cookieName();
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private ResponseCookie.ResponseCookieBuilder base(AuthProperties.Realm config, String value) {
        return ResponseCookie.from(config.cookieName(), value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite(properties.cookieSameSite())
                .path(config.cookiePath());
    }
}
