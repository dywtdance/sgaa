package org.sgaa.auth.security;

import java.util.regex.Pattern;

/**
 * 解析 {@code Authorization: Bearer <JWT>} 请求头。
 */
public final class BearerTokens {

    private static final String PREFIX = "Bearer ";
    private static final int MAX_LENGTH = 4096;
    private static final Pattern JWT = Pattern.compile("^[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+$");

    private BearerTokens() {
    }

    /** 返回令牌；格式不对时返回 null。 */
    public static String parse(String header) {
        if (header == null || header.length() > MAX_LENGTH || !header.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return null;
        }
        String token = header.substring(PREFIX.length()).trim();
        return JWT.matcher(token).matches() ? token : null;
    }
}
