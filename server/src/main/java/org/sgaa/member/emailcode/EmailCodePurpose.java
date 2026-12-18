package org.sgaa.member.emailcode;

import org.sgaa.notify.rule.EmailCodeMail;
import org.sgaa.notify.service.MailService;

/**
 * 邮箱验证码的用途。不同用途的验证码分开存放，一个用途的验证码不能拿去做另一件事。
 *
 * <p>{@link #BIND} 用于申请认证或重提时验证邮箱；{@link #RESET_PASSWORD} 只发给已验证过的邮箱，
 * 并在提交重置时原子核销。
 */
public enum EmailCodePurpose {

    /** 证明邮箱是自己的：申请认证时验证邮箱，被驳回后重新提交时改了邮箱再验证。 */
    BIND("bind", "验证邮箱", EmailCodeMail.DEFAULT_IGNORE_HINT, MailService.TEMPLATE_VERIFY_CODE),

    /** 找回密码：只发给已验证过的邮箱，核对通过即作废。 */
    RESET_PASSWORD("reset-password", "找回密码", "你的密码不会被修改", MailService.TEMPLATE_PASSWORD_RESET);

    private final String key;
    private final String action;
    private final String ignoreHint;
    private final String templateCode;

    EmailCodePurpose(String key, String action, String ignoreHint, String templateCode) {
        this.key = key;
        this.action = action;
        this.ignoreHint = ignoreHint;
        this.templateCode = templateCode;
    }

    /** Redis 键名里的用途段。 */
    public String key() {
        return key;
    }

    /** 邮件正文里“你正在……”的动作。 */
    public String action() {
        return action;
    }

    /** 邮件正文里“如果不是你本人在操作，请忽略这封邮件，……”的说明。 */
    public String ignoreHint() {
        return ignoreHint;
    }

    /** 写入 notification_delivery.template_code 的模板编码。 */
    public String templateCode() {
        return templateCode;
    }
}
