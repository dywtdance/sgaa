package org.sgaa.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 后台登录。 */
public record AdminLoginRequest(
        @NotBlank(message = "请输入登录名") @Size(max = 32, message = "用户名或密码错误") String username,
        @NotBlank(message = "请输入密码") @Size(max = 64, message = "用户名或密码错误") String password,
        @NotBlank(message = "请刷新验证码") String captchaId,
        @NotBlank(message = "请输入验证码") @Size(max = 8, message = "验证码错误或已过期") String captchaCode) {

    @Override
    public String toString() {
        // 密码不进日志
        return "AdminLoginRequest[username=" + username + "]";
    }
}
