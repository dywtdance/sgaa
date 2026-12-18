package org.sgaa.notify.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.notify.entity.NotificationDelivery;
import org.sgaa.notify.mapper.NotificationDeliveryMapper;
import org.sgaa.support.TestAuth;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

/** 邮件内容与外发记录。发信器用替身，不连真实的 SMTP；邮箱地址均为虚构。 */
class MailServiceTest {

    private static final Duration TTL = Duration.ofMinutes(10);
    private static final MailFromProperties FROM = new MailFromProperties("noreply@example.com", "SGAA 校友会");

    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final NotificationDeliveryMapper deliveries = mock(NotificationDeliveryMapper.class);

    @SuppressWarnings("unchecked")
    private MailService service(JavaMailSender available, MailFromProperties from) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(available);
        return new MailService(provider, deliveries, from, TestAuth.fixedClock());
    }

    @Test
    void sendsThePlainTextCodeAndRecordsTheDelivery() throws Exception {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        service(sender, FROM).sendVerificationCode("li.ming@example.com", "012345", "验证邮箱", TTL, null);

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(sent.capture());
        MimeMessage message = sent.getValue();
        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertEquals("noreply@example.com", from.getAddress());
        assertEquals("SGAA 校友会", from.getPersonal());
        assertEquals("li.ming@example.com", ((InternetAddress) message.getAllRecipients()[0]).getAddress());
        assertEquals("SGAA 校友会 邮箱验证码", message.getSubject());
        assertFalse(message.getSubject().contains("012345"), "验证码不放进标题");
        String body = (String) message.getContent();
        assertTrue(body.contains("你正在 SGAA 校友会网站验证邮箱"), body);
        assertTrue(body.contains("012345"));
        assertTrue(body.contains("10 分钟内有效"));

        ArgumentCaptor<NotificationDelivery> record = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveries).insert(record.capture());
        NotificationDelivery d = record.getValue();
        assertEquals("email", d.getChannel());
        assertEquals("email.verify", d.getTemplateCode());
        assertEquals("member", d.getRecipientType());
        assertNull(d.getRecipientId(), "申请时账号还没建");
        assertEquals("li.ming@example.com", d.getToAddress());
        assertEquals("sent", d.getStatus());
        assertEquals(LocalDateTime.now(TestAuth.fixedClock()), d.getSentAt());
        assertNull(d.getNotificationId());
    }

    @Test
    void smtpFailureIsRecordedWithoutTheAddressAndReportedAs503() {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new MailSendException("550 Invalid Addresses: <li.ming@example.com>")).when(sender).send(any(MimeMessage.class));

        BizException e = assertThrows(BizException.class,
                () -> service(sender, FROM).sendVerificationCode("li.ming@example.com", "012345", "验证邮箱", TTL, 30L));
        assertEquals(ErrorCode.MAIL_SEND_FAILED, e.getErrorCode());
        assertEquals(503, e.getErrorCode().httpStatus());

        ArgumentCaptor<NotificationDelivery> record = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveries).insert(record.capture());
        NotificationDelivery d = record.getValue();
        assertEquals("failed", d.getStatus());
        assertEquals(30L, d.getRecipientId());
        assertEquals("MailSendException", d.getErrorCode());
        assertFalse(d.getErrorMsg().contains("li.ming@"), d.getErrorMsg());
        assertFalse(d.getErrorMsg().contains("012345"));
        assertNull(d.getSentAt());
    }

    @Test
    void missingSmtpConfigurationIsReportedClearly() {
        // 开发时没设 MAIL_HOST：Spring Boot 仍会建一个 host 为空的发信器
        JavaMailSenderImpl blankHost = new JavaMailSenderImpl();
        blankHost.setHost("");
        for (MailService s : new MailService[] {service(null, FROM), service(blankHost, FROM),
            service(sender, new MailFromProperties(" ", "SGAA 校友会"))}) {
            BizException e = assertThrows(BizException.class,
                    () -> s.sendVerificationCode("li.ming@example.com", "012345", "验证邮箱", TTL, null));
            assertEquals(ErrorCode.MAIL_SEND_FAILED, e.getErrorCode());
            assertEquals("邮件服务未配置，暂时无法发送验证码，请联系秘书处", e.getMessage());
        }
        verify(sender, never()).send(any(MimeMessage.class));
        ArgumentCaptor<NotificationDelivery> record = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveries, org.mockito.Mockito.times(3)).insert(record.capture());
        assertEquals("not_configured", record.getValue().getErrorCode());
    }

    @Test
    void sendsPasswordResetTemplateWithResetWording() throws Exception {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        service(sender, FROM).sendVerificationCode("li.ming@example.com", "654321", "找回密码", "你的密码不会被修改",
                MailService.TEMPLATE_PASSWORD_RESET, TTL, 30L);

        ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(sent.capture());
        MimeMessage message = sent.getValue();
        assertFalse(message.getSubject().contains("654321"), "验证码不放进标题");
        String body = (String) message.getContent();
        assertTrue(body.contains("你正在 SGAA 校友会网站找回密码"), body);
        assertTrue(body.contains("你的密码不会被修改"), body);
        assertFalse(body.contains("不会被绑定"), body);

        ArgumentCaptor<NotificationDelivery> record = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveries).insert(record.capture());
        assertEquals(MailService.TEMPLATE_PASSWORD_RESET, record.getValue().getTemplateCode());
        assertEquals(30L, record.getValue().getRecipientId());
        assertEquals("sent", record.getValue().getStatus());
    }
}
