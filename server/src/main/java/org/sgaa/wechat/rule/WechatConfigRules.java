package org.sgaa.wechat.rule;

import java.util.regex.Pattern;

/**
 * 微信公众号参数的格式（公众号后台“基本配置”的要求）。返回 null 表示通过，否则是给管理员看的提示。
 */
public final class WechatConfigRules {

    public static final String MODE_PLAIN = "plain";
    public static final String MODE_SAFE = "safe";

    private static final Pattern APP_ID = Pattern.compile("^wx[0-9a-f]{16}$");
    private static final Pattern APP_SECRET = Pattern.compile("^[0-9A-Za-z]{32}$");
    /** 公众号后台的要求：3–32 位英文或数字。 */
    private static final Pattern TOKEN = Pattern.compile("^[0-9A-Za-z]{3,32}$");
    private static final Pattern AES_KEY = Pattern.compile("^[0-9A-Za-z]{43}$");

    private WechatConfigRules() {
    }

    public static String checkAppId(String v) {
        return v != null && APP_ID.matcher(v).matches() ? null : "AppID 应为 wx 开头的 18 位（如 wx0123456789abcdef）";
    }

    public static String checkAppSecret(String v) {
        return v != null && APP_SECRET.matcher(v).matches() ? null : "AppSecret 应为 32 位字母或数字";
    }

    public static String checkToken(String v) {
        return v != null && TOKEN.matcher(v).matches() ? null : "Token 应为 3–32 位英文或数字";
    }

    public static String checkAesKey(String v) {
        return v != null && AES_KEY.matcher(v).matches() ? null : "EncodingAESKey 应为 43 位英文或数字";
    }

    public static String checkMode(String v) {
        return MODE_PLAIN.equals(v) || MODE_SAFE.equals(v) ? null : "消息加解密方式只能是明文模式或安全模式";
    }
}
