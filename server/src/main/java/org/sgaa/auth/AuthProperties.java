package org.sgaa.auth;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 登录态配置（application.yml 的 {@code sgaa.auth}）。签名密钥只从环境变量读取（application-dev.yml / application-prod.yml）。
 *
 * @param accessTokenTtl    access JWT 有效期，前后台相同
 * @param refreshReuseGrace 旧 refresh token 被轮换后，这段时间内再次出现按“多个标签页同时刷新”处理，
 *                          只发新的 access token；超过这段时间再出现，判定为被盗用，作废该账号的全部令牌
 * @param cookieSecure      refresh Cookie 是否加 Secure；测试服务器只有 http，必须关掉，正式环境必须打开
 * @param cookieSameSite    refresh Cookie 的 SameSite
 * @param member            前台会员
 * @param admin             后台账号
 */
@ConfigurationProperties("sgaa.auth")
public record AuthProperties(
        Duration accessTokenTtl,
        Duration refreshReuseGrace,
        boolean cookieSecure,
        String cookieSameSite,
        Realm member,
        Realm admin) {

    /**
     * @param jwtSecret       access JWT 的 HS256 密钥，至少 32 字节；前后台必须不同
     * @param refreshTokenTtl refresh token 有效期；每次刷新都会换新令牌并重新计时
     * @param cookieName      refresh Cookie 名称
     * @param cookiePath      refresh Cookie 路径：只发往本领域的刷新与退出接口
     */
    public record Realm(String jwtSecret, Duration refreshTokenTtl, String cookieName, String cookiePath) {
    }

    public Realm realm(TokenRealm realm) {
        return realm == TokenRealm.ADMIN ? admin : member;
    }
}
