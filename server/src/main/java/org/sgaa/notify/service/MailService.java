package org.sgaa.notify.service;

import java.io.UnsupportedEncodingException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.log.LogMasks;
import org.sgaa.notify.entity.NotificationDelivery;
import org.sgaa.notify.mapper.NotificationDeliveryMapper;
import org.sgaa.notify.rule.EmailCodeMail;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 发邮件（docs/database.md 4.6：外发渠道之一）。每封都在 notification_delivery 记一条：发给谁、成功与否；
 * 验证码本身不入库、不进日志。
 *
 * <p>同步发送：调用方（获取验证码）要马上告诉用户发出去没有。SMTP 超时在 application.yml 里设得较短。
 * SMTP 由 {@code spring.mail.*} 配置；开发时没配 MAIL_HOST 后端照常启动，发信时返回“邮件服务未配置”。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MailService {

    public static final String CHANNEL = "email";
    public static final String TEMPLATE_VERIFY_CODE = "email.verify";
    public static final String TEMPLATE_PASSWORD_RESET = "email.password_reset";

    private final ObjectProvider<JavaMailSender> senders;
    private final NotificationDeliveryMapper deliveryMapper;
    private final MailFromProperties from;
    private final Clock clock;

    /**
     * 发送邮箱验证码（默认模板 {@link #TEMPLATE_VERIFY_CODE}）。发不出去时记一条失败记录并抛出
     * {@link ErrorCode#MAIL_SEND_FAILED}。
     *
     * @param action   在做什么，写进正文
     * @param memberId 收件会员；申请认证时账号还没建，为 null
     */
    public void sendVerificationCode(String to, String code, String action, Duration ttl, Long memberId) {
        sendVerificationCode(to, code, action, EmailCodeMail.DEFAULT_IGNORE_HINT, TEMPLATE_VERIFY_CODE, ttl, memberId);
    }

    /**
     * 发送指定用途的邮箱验证码。发不出去时记一条失败记录并抛出 {@link ErrorCode#MAIL_SEND_FAILED}。
     *
     * @param action       在做什么，写进正文
     * @param ignoreHint   非本人操作时的说明，写进正文
     * @param templateCode 写入 notification_delivery.template_code 的模板编码
     * @param memberId     收件会员；申请认证时账号还没建，为 null
     */
    public void sendVerificationCode(String to, String code, String action, String ignoreHint, String templateCode,
            Duration ttl, Long memberId) {
        NotificationDelivery delivery = new NotificationDelivery();
        delivery.setChannel(CHANNEL);
        delivery.setRecipientType("member");
        delivery.setRecipientId(memberId);
        delivery.setToAddress(to);
        delivery.setTemplateCode(isBlank(templateCode) ? TEMPLATE_VERIFY_CODE : templateCode);
        delivery.setRetryCount(0);

        JavaMailSender sender = senders.getIfAvailable();
        if (sender == null || !configured(sender) || isBlank(from.from())) {
            fail(delivery, "not_configured", "未配置 SMTP 服务器或发件人");
            log.error("邮件服务未配置，发不出验证码：请设置 MAIL_HOST、MAIL_USERNAME、MAIL_PASSWORD（README.md“配置与环境”）");
            throw new BizException(ErrorCode.MAIL_SEND_FAILED, "邮件服务未配置，暂时无法发送验证码，请联系秘书处");
        }
        String siteName = isBlank(from.fromName()) ? "SGAA 校友会" : from.fromName();
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(from.from(), siteName);
            helper.setTo(to);
            helper.setSubject(EmailCodeMail.subject(siteName));
            helper.setText(EmailCodeMail.body(siteName, action, ignoreHint, code, ttl), false);
            sender.send(message);
        } catch (MailException | MessagingException | UnsupportedEncodingException e) {
            // 异常信息里可能带收件地址（如“Invalid Addresses”），记录前先打码；堆栈里也会有，所以不记堆栈
            String reason = LogMasks.emailsIn(rootMessage(e));
            fail(delivery, e.getClass().getSimpleName(), reason);
            log.error("验证码邮件发送失败 to={} error={}: {}", LogMasks.email(to), e.getClass().getName(), reason);
            throw new BizException(ErrorCode.MAIL_SEND_FAILED, "验证码邮件发送失败，请检查邮箱地址或稍后再试");
        }
        delivery.setStatus("sent");
        delivery.setSentAt(LocalDateTime.now(clock));
        deliveryMapper.insert(delivery);
    }

    /** SMTP 与发件人都配好时返回 SMTP 服务器地址，供服务监控页显示；没配返回空。不去连接 SMTP。 */
    public Optional<String> configuredHost() {
        JavaMailSender sender = senders.getIfAvailable();
        if (sender == null || !configured(sender) || isBlank(from.from())) {
            return Optional.empty();
        }
        return Optional.of(sender instanceof JavaMailSenderImpl impl ? impl.getHost() : "SMTP");
    }

    private void fail(NotificationDelivery delivery, String errorCode, String errorMsg) {
        delivery.setStatus("failed");
        delivery.setErrorCode(truncate(errorCode, 32));
        delivery.setErrorMsg(truncate(errorMsg, 500));
        deliveryMapper.insert(delivery);
    }

    /** Spring Boot 只要配置里出现 spring.mail.host 就会建发信器，哪怕值是空的；空的当作没配。 */
    private static boolean configured(JavaMailSender sender) {
        return !(sender instanceof JavaMailSenderImpl impl) || !isBlank(impl.getHost());
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        String msg = t == e ? e.getMessage() : e.getMessage() + " / " + t.getMessage();
        return msg == null ? e.getClass().getSimpleName() : msg;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
