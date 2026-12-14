package org.sgaa.notify.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 发件人（application.yml 的 {@code sgaa.mail}）。SMTP 服务器、账号、授权码用 Spring Boot 自带的 {@code spring.mail.*}，
 * 在 application-dev.yml / application-prod.yml 里从环境变量读取。
 *
 * @param from     发件地址。QQ、163 等个人邮箱要求与 SMTP 登录账号一致，默认取 MAIL_USERNAME
 * @param fromName 发件人显示名，也用作邮件正文里的站点名
 */
@ConfigurationProperties("sgaa.mail")
public record MailFromProperties(String from, String fromName) {
}
