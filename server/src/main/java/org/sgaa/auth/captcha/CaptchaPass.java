package org.sgaa.auth.captcha;

/**
 * 通过拼图滑块后发的一次性凭证：随后的登录或获取邮箱验证码请求带上它，用一次即作废。
 *
 * @param captchaToken 凭证
 * @param expiresIn    有效秒数
 */
public record CaptchaPass(String captchaToken, long expiresIn) {
}
