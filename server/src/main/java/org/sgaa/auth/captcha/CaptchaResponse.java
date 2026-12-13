package org.sgaa.auth.captcha;

/**
 * 图形验证码。
 *
 * @param captchaId 提交登录（或注册、评论）时一起传回
 * @param image     SVG 的 data URL，前端直接放进 img 的 src
 * @param expiresIn 有效秒数
 */
public record CaptchaResponse(String captchaId, String image, long expiresIn) {
}
