package org.sgaa.system.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 首个后台账号（application.yml 的 {@code sgaa.init-admin}，取自环境变量
 * {@code SGAA_INIT_ADMIN_USERNAME}、{@code SGAA_INIT_ADMIN_PASSWORD}）。只在 sys_user 为空时使用，见 {@link AdminBootstrap}。
 */
@ConfigurationProperties("sgaa.init-admin")
public record InitAdminProperties(String username, String password) {

    public boolean configured() {
        return username != null && !username.isBlank() && password != null && !password.isEmpty();
    }

    @Override
    public String toString() {
        return "InitAdminProperties[username=" + username + "]";
    }
}
