package org.sgaa.common.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 请求方的 IP 与浏览器标识，用于登录限流、refresh token 记录和操作日志。
 *
 * <p>IP 取 {@code request.getRemoteAddr()}：后端位于 Nginx 之后，Spring 的 ForwardedHeaderFilter
 * （application.yml 的 forwarded 策略）已按 Nginx 设置的 X-Forwarded-For 还原成客户端 IP。
 * Nginx 用 {@code $remote_addr} 覆盖该请求头（deploy/nginx/sgaa.conf），客户端伪造的值不会被采信。
 */
public record ClientInfo(String ip, String userAgent) {

    static final int MAX_USER_AGENT = 255;

    public static ClientInfo of(HttpServletRequest request) {
        return new ClientInfo(request.getRemoteAddr(), truncate(request.getHeader("User-Agent"), MAX_USER_AGENT));
    }

    static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
