package org.sgaa.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 修改自己的密码（前台、后台共用）。新密码规则见 auth.rule.CredentialRules。 */
public record ChangePasswordRequest(
        @NotBlank(message = "请输入原密码") @Size(max = 64, message = "原密码不正确") String oldPassword,
        @NotBlank(message = "请输入新密码") String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[]";
    }
}
