package org.sgaa.common.log;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 写日志时的脱敏工具（AGENTS.md 第 6 节）。日志会长期保留并可能被多人查看，
 * 手机号、邮箱、openid 只记脱敏后的值；密码、验证码、令牌原文一律不记。
 */
public final class LogMasks {

    private static final Pattern EMAIL_IN_TEXT =
            Pattern.compile("[^\\s@<>\"'(),;:\\[\\]]+@[^\\s@<>\"'(),;:\\[\\]]+");

    private LogMasks() {
    }

    /**
     * 13800138000 → 138****8000。保留前 3 后 4 位要求中间至少遮住 4 位（11 位及以上）；
     * 7 到 10 位（如座机号）只留后 2 位，否则前 3 加后 4 会把 7 位号码原样露出；不足 7 位的全部打码。
     */
    public static String phone(String phone) {
        if (phone == null || phone.isEmpty()) {
            return "";
        }
        int n = phone.length();
        if (n < 7) {
            return "*".repeat(n);
        }
        if (n < 11) {
            return "*".repeat(n - 2) + phone.substring(n - 2);
        }
        return phone.substring(0, 3) + "****" + phone.substring(n - 4);
    }

    /** zhangmy@alumni.example → z***@alumni.example */
    public static String email(String email) {
        if (email == null || email.isEmpty()) {
            return "";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    /** 一段文字里出现的所有邮箱地址都打码，用于记录外部服务（如 SMTP）返回的错误信息。 */
    public static String emailsIn(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return EMAIL_IN_TEXT.matcher(text).replaceAll(m -> Matcher.quoteReplacement(email(m.group())));
    }

    /** 登录账号：像邮箱的按邮箱打码，登录名原样（登录名不是个人信息）。 */
    public static String account(String account) {
        if (account == null) {
            return "";
        }
        return account.contains("@") ? email(account) : account;
    }

    /** openid、unionid 等标识：只留前 4 位和后 4 位。 */
    public static String id(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        if (value.length() <= 8) {
            return "****";
        }
        return value.substring(0, 4) + "****" + value.substring(value.length() - 4);
    }

    /** 令牌、密钥：只记长度，不记任何字符。 */
    public static String secret(String value) {
        return value == null ? "<null>" : "<" + value.length() + " chars>";
    }
}
