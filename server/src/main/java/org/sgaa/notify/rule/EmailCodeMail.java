package org.sgaa.notify.rule;

import java.time.Duration;

/**
 * 验证码邮件的标题与正文（纯文本）。验证码只出现在正文里，不放进标题：
 * 标题会出现在锁屏通知、邮件列表里，旁人一眼就能看到。
 */
public final class EmailCodeMail {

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
        return """
                你好：

                你正在 %s网站%s，验证码是：

                    %s

                验证码 %d 分钟内有效，只能使用一次，请不要告诉别人。
                如果不是你本人在操作，请忽略这封邮件，你的邮箱不会被绑定到任何账号。

                %s
                （本邮件由系统自动发送，请勿直接回复）
                """.formatted(siteName, action, code, ttl.toMinutes(), siteName);
    }
}
