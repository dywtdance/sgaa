package org.sgaa.auth;

/**
 * 登录态的两个“领域”：前台会员与后台账号。两者的令牌完全分开（docs/database.md 第 3 节“后台账号与权限”）：
 * <ul>
 *   <li>JWT 用不同的签名密钥，且 {@code aud} 声明不同，前台令牌拿到后台接口上校验不过；</li>
 *   <li>refresh token 存在同一张表，用 {@code subject_type} 区分；Cookie 名称和路径也不同。</li>
 * </ul>
 */
public enum TokenRealm {

    MEMBER("member"),
    ADMIN("admin");

    private final String code;

    TokenRealm(String code) {
        this.code = code;
    }

    /** refresh_token.subject_type、JWT 的 aud、日志里的用户前缀（如 {@code admin:3}）都用它。 */
    public String code() {
        return code;
    }
}
