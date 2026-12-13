package org.sgaa.auth.token;

/**
 * 签发的 access JWT。
 *
 * @param value     令牌原文，前端只放在内存里
 * @param expiresIn 有效秒数
 */
public record IssuedToken(String value, long expiresIn) {

    @Override
    public String toString() {
        // 令牌原文不进日志（AGENTS.md 第 6 节）
        return "IssuedToken[expiresIn=" + expiresIn + "]";
    }
}
