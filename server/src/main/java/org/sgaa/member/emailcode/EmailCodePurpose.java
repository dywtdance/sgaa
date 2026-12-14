package org.sgaa.member.emailcode;

/**
 * 邮箱验证码的用途。不同用途的验证码分开存放，一个用途的验证码不能拿去做另一件事。
 *
 * <p>一期目前只有 {@link #BIND}。之后的“邮箱验证码登录”“邮箱找回密码”只发给已验证过的邮箱，届时在这里加用途。
 */
public enum EmailCodePurpose {

    /** 证明邮箱是自己的：申请认证时验证邮箱，被驳回后重新提交时改了邮箱再验证。 */
    BIND("bind", "验证邮箱");

    private final String key;
    private final String action;

    EmailCodePurpose(String key, String action) {
        this.key = key;
        this.action = action;
    }

    /** Redis 键名里的用途段。 */
    public String key() {
        return key;
    }

    /** 邮件正文里“你正在……”的动作。 */
    public String action() {
        return action;
    }
}
