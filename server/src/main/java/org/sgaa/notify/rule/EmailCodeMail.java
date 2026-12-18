package org.sgaa.notify.rule;

import java.time.Duration;

/**
 * 验证码邮件的标题与正文（纯文本）。验证码只出现在正文里，不放进标题：
 * 标题会出现在锁屏通知、邮件列表里，旁人一眼就能看到。
 */
public final class EmailCodeMail {

    public static final String DEFAULT_IGNORE_HINT = "你的邮箱不会被绑定到任何账号";

    private EmailCodeMail() {
    }

    public static String subject(String siteName) {
        return siteName + " 邮箱验证码";
    }

    /**
     * @param siteName 站点名，如「SGAA 校友会」
     * @param action   在做什么，如「验证邮箱」（member.emailcode.EmailCodePurpose）
     */
    public static String body(String siteName, String action, String code, Duration ttl) {
        return body(siteName, action, DEFAULT_IGNORE_HINT, code, ttl);
    }

    /**
     * @param siteName   站点名，如「SGAA 校友会」
     * @param action     在做什么，如「验证邮箱」「找回密码」
     * @param ignoreHint 非本人操作时的说明，如「你的密码不会被修改」
     */
    public static String body(String siteName, String action, String ignoreHint, String code, Duration ttl) {
        String hint = (ignoreHint == null || ignoreHint.isBlank()) ? DEFAULT_IGNORE_HINT : ignoreHint;
        return """
                你好：

                你正在 %s网站%s，验证码是：

                    %s

                验证码 %d 分钟内有效，只能使用一次，请不要告诉别人。
                如果不是你本人在操作，请忽略这封邮件，%s。

                %s
                （本邮件由系统自动发送，请勿直接回复）
                """.formatted(siteName, action, code, ttl.toMinutes(), hint, siteName);
    }
}
