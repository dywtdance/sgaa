package org.sgaa.member.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.token.IssuedToken;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.entity.Member;
import org.sgaa.member.entity.MemberAuditLog;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberAuditLogMapper;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.site.service.SiteSettingService;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.sgaa.wechat.service.WechatIdentity;
import org.sgaa.wechat.service.WechatTicketService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import tools.jackson.databind.json.JsonMapper;

class MemberApplicationServiceTest {

    private static final PasswordEncoder ENCODER = PasswordEncoderFactories.createDelegatingPasswordEncoder();
    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.2", "JUnit");
    private static final String TICKET = "a".repeat(32);

    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final MemberWechatMapper wechatMapper = mock(MemberWechatMapper.class);
    private final MemberAuditLogMapper auditLogMapper = mock(MemberAuditLogMapper.class);
    private final CaptchaService captchaService = mock(CaptchaService.class);
    private final WechatTicketService tickets = mock(WechatTicketService.class);
    private final SiteSettingService siteSettings = mock(SiteSettingService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final MemberAuthService authService = mock(MemberAuthService.class);

    private final MemberApplicationService service = new MemberApplicationService(memberMapper, wechatMapper, auditLogMapper,
            captchaService, tickets, ENCODER, siteSettings, notifications, authService, JsonMapper.builder().build(),
            TestAuth.fixedClock());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(Member.class, MemberWechat.class, MemberAuditLog.class);
    }

    @BeforeEach
    void setUp() {
        when(memberMapper.insert(any(Member.class))).thenAnswer(inv -> {
            inv.<Member>getArgument(0).setId(30L);
            return 1;
        });
        when(tickets.consume(TICKET)).thenReturn(Optional.of(new WechatIdentity("oTestOpenid0001", null, true)));
        when(authService.issue(eq(30L), eq(false), any()))
                .thenReturn(new AuthTokens(new IssuedToken("a.b.c", 900), "refresh", false));
    }

    @Test
    void applyCreatesPendingMemberBindsWechatAndNotifiesAdmins() {
        when(siteSettings.privacyVersion()).thenReturn("2026-12");

        AuthTokens tokens = service.apply(apply("liming2016"), CLIENT);

        assertEquals("refresh", tokens.refreshToken());
        ArgumentCaptor<Member> member = ArgumentCaptor.forClass(Member.class);
        verify(memberMapper).insert(member.capture());
        Member m = member.getValue();
        assertEquals("pending", m.getStatus());
        assertEquals("李明", m.getNickname());
        assertEquals("计算机系", m.getMajor());
        assertNull(m.getStudentNo(), "空字符串存为 null");
        assertEquals("2026-12", m.getPrivacyVersion());
        assertTrue(ENCODER.matches("secret2026", m.getPasswordHash()));

        ArgumentCaptor<MemberWechat> wechat = ArgumentCaptor.forClass(MemberWechat.class);
        verify(wechatMapper).insert(wechat.capture());
        assertEquals("oTestOpenid0001", wechat.getValue().getOpenid());
        assertEquals(30L, wechat.getValue().getMemberId());

        ArgumentCaptor<MemberAuditLog> audit = ArgumentCaptor.forClass(MemberAuditLog.class);
        verify(auditLogMapper).insert(audit.capture());
        assertEquals("submit", audit.getValue().getAction());
        assertTrue(audit.getValue().getSnapshot().contains("\"major\":\"计算机系\""));
        assertTrue(!audit.getValue().getSnapshot().contains("secret2026"), "快照里不能有密码");

        verify(notifications).toAdmins(eq("member.applied"), eq("member:audit"), anyString(), anyString(), anyString(),
                eq("member"), eq(30L));
    }

    @Test
    void applyWithoutWechatCreatesTheAccountOnly() {
        for (String ticket : new String[] {null, "", "  "}) {
            service.apply(apply("liming2016", ticket), CLIENT);
        }
        verify(memberMapper, times(3)).insert(any(Member.class));
        verify(tickets, never()).consume(anyString());
        verify(wechatMapper, never()).insert(any(MemberWechat.class));
        verify(notifications, times(3)).toAdmins(eq("member.applied"), eq("member:audit"), anyString(), anyString(),
                anyString(), eq("member"), eq(30L));
    }

    @Test
    void takenUsernameDoesNotBurnTheWechatTicket() {
        when(memberMapper.exists(any())).thenReturn(true);
        BizException e = assertThrows(BizException.class, () -> service.apply(apply("liming2016"), CLIENT));
        assertEquals(ErrorCode.CONFLICT, e.getErrorCode());
        verify(tickets, never()).consume(anyString());
    }

    @Test
    void expiredTicketOrAlreadyBoundWechatIsRejected() {
        when(tickets.consume(TICKET)).thenReturn(Optional.empty());
        assertEquals("微信关联已过期，请重新关联，或先不关联直接提交",
                assertThrows(BizException.class, () -> service.apply(apply("liming2016"), CLIENT)).getMessage());

        when(tickets.consume(TICKET)).thenReturn(Optional.of(new WechatIdentity("oTestOpenid0001", null, true)));
        when(wechatMapper.exists(any())).thenReturn(true);
        assertEquals("该微信已绑定其他账号，请在微信中打开网站",
                assertThrows(BizException.class, () -> service.apply(apply("liming2016"), CLIENT)).getMessage());
        verify(memberMapper, never()).insert(any(Member.class));
    }

    @Test
    void invalidFieldsAndWrongCaptchaStopEarly() {
        assertEquals("登录名以字母开头，只能包含字母、数字和下划线",
                assertThrows(BizException.class, () -> service.apply(apply("2016liming"), CLIENT)).getMessage());
        doThrow(new BizException(ErrorCode.CAPTCHA_INVALID)).when(captchaService).verify(any(), any());
        assertEquals(ErrorCode.CAPTCHA_INVALID,
                assertThrows(BizException.class, () -> service.apply(apply("liming2016"), CLIENT)).getErrorCode());
        verify(tickets, never()).consume(anyString());
    }

    @Test
    void onlyRejectedMembersCanResubmit() {
        Member pending = new Member();
        pending.setId(30L);
        pending.setStatus("pending");
        when(memberMapper.selectById(30L)).thenReturn(pending);
        MemberPrincipal me = new MemberPrincipal(30L, "pending", false);
        assertEquals(ErrorCode.CONFLICT,
                assertThrows(BizException.class, () -> service.resubmit(me, resubmit())).getErrorCode());

        pending.setStatus("rejected");
        pending.setEmail("old@example.com");
        service.resubmit(me, resubmit());
        verify(memberMapper).update(isNull(), any());
        verify(notifications).toAdmins(eq("member.applied"), eq("member:audit"), anyString(), anyString(), anyString(),
                eq("member"), anyLong());
    }

    private static MemberAuthDto.ApplyRequest apply(String username) {
        return apply(username, TICKET);
    }

    private static MemberAuthDto.ApplyRequest apply(String username, String wechatTicket) {
        return new MemberAuthDto.ApplyRequest(wechatTicket, username, "secret2026", " 李明 ", 2016, "计算机系", "",
                "13800000000", null, null, null, true, "c".repeat(32), "A7K2");
    }

    private static MemberAuthDto.ResubmitRequest resubmit() {
        return new MemberAuthDto.ResubmitRequest("李明", 2016, "计算机系", "2012A01", null, "li@example.com", null, null);
    }
}
