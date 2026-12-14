package org.sgaa.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 后台登录。
 *
 * @param captchaToken 拼图滑块通过后的一次性凭证（auth.captcha.CaptchaService）
 */
public record AdminLoginRequest(
        @NotBlank(message = "请输入登录名") @Size(max = 32, message = "用户名或密码错误") String username,
        @NotBlank(message = "请输入密码") @Size(max = 64, message = "用户名或密码错误") String password,
        @NotBlank(message = "请先完成安全验证") String captchaToken) {

    @Override
    public String toString() {
        // 密码不进日志
        return "AdminLoginRequest[username=" + username + "]";
    }
}
