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

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.token.IssuedToken;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.emailcode.EmailCodePurpose;
import org.sgaa.member.emailcode.EmailCodeService;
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
    private static final String EMAIL = "li.ming@example.com";
    private static final String CODE = "012345";
    private static final LocalDateTime NOW = LocalDateTime.now(TestAuth.fixedClock());

    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final MemberWechatMapper wechatMapper = mock(MemberWechatMapper.class);
    private final MemberAuditLogMapper auditLogMapper = mock(MemberAuditLogMapper.class);
    private final EmailCodeService emailCodes = mock(EmailCodeService.class);
    private final WechatTicketService tickets = mock(WechatTicketService.class);
    private final SiteSettingService siteSettings = mock(SiteSettingService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final MemberAuthService authService = mock(MemberAuthService.class);

    private final MemberApplicationService service = new MemberApplicationService(memberMapper, wechatMapper, auditLogMapper,
            emailCodes, tickets, ENCODER, siteSettings, notifications, authService, JsonMapper.builder().build(),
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
        assertEquals(EMAIL, m.getEmail());
        assertEquals(NOW, m.getEmailVerifiedAt(), "核对过验证码，邮箱即为已验证");
        assertEquals("13800000000", m.getPhone());
        verify(emailCodes).verify(EmailCodePurpose.BIND, EMAIL, CODE);
        verify(emailCodes).consume(EmailCodePurpose.BIND, EMAIL);

        ArgumentCaptor<MemberWechat> wechat = ArgumentCaptor.forClass(MemberWechat.class);
        verify(wechatMapper).insert(wechat.capture());
        assertEquals("oTestOpenid0001", wechat.getValue().getOpenid());
        assertEquals(30L, wechat.getValue().getMemberId());

        ArgumentCaptor<MemberAuditLog> audit = ArgumentCaptor.forClass(MemberAuditLog.class);
        verify(auditLogMapper).insert(audit.capture());
        assertEquals("submit", audit.getValue().getAction());
        assertTrue(audit.getValue().getSnapshot().contains("\"major\":\"计算机系\""));
        assertOnlyEducation(audit.getValue());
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
    void takenUsernameDoesNotBurnTheWechatTicketOrTryTheEmailCode() {
        when(memberMapper.exists(any())).thenReturn(true);
        BizException e = assertThrows(BizException.class, () -> service.apply(apply("liming2016"), CLIENT));
        assertEquals(ErrorCode.CONFLICT, e.getErrorCode());
        assertEquals("登录名已被使用，换一个吧", e.getMessage());
        verify(tickets, never()).consume(anyString());
        verify(emailCodes, never()).verify(any(), any(), any());
    }

    @Test
    void wrongEmailCodeCreatesNothing() {
        doThrow(new BizException(ErrorCode.EMAIL_CODE_INVALID, "邮箱验证码错误，还可以再试 4 次"))
                .when(emailCodes).verify(EmailCodePurpose.BIND, EMAIL, CODE);
        assertEquals(ErrorCode.EMAIL_CODE_INVALID,
                assertThrows(BizException.class, () -> service.apply(apply("liming2016"), CLIENT)).getErrorCode());
        verify(tickets, never()).consume(anyString());
        verify(memberMapper, never()).insert(any(Member.class));
        verify(emailCodes, never()).consume(any(), any());
    }

    @Test
    void emailVerifiedByAnotherAccountIsRejectedAfterTheCodeIsChecked() {
        // 第一次 exists 查登录名（未占用），第二次查已验证的邮箱（已被占用）
        when(memberMapper.exists(any())).thenReturn(false, true);
        BizException e = assertThrows(BizException.class, () -> service.apply(apply("liming2016"), CLIENT));
        assertEquals("这个邮箱已经注册过账号，可以用它直接登录；忘记密码请联系秘书处", e.getMessage());
        verify(emailCodes).verify(EmailCodePurpose.BIND, EMAIL, CODE);
        verify(tickets, never()).consume(anyString());
        verify(memberMapper, never()).insert(any(Member.class));
    }

    @Test
    void emailIsRequiredAndPhoneIsOptional() {
        MemberAuthDto.ApplyRequest noEmail = new MemberAuthDto.ApplyRequest(null, "liming2016", "secret2026", "李明", 2016,
                "计算机系", null, "13800000000", " ", CODE, null, null, true);
        assertEquals("请填写邮箱", assertThrows(BizException.class, () -> service.apply(noEmail, CLIENT)).getMessage());

        MemberAuthDto.ApplyRequest noPhone = new MemberAuthDto.ApplyRequest(null, "liming2016", "secret2026", "李明", 2016,
                "计算机系", null, "", EMAIL, CODE, null, null, true);
        service.apply(noPhone, CLIENT);
        ArgumentCaptor<Member> member = ArgumentCaptor.forClass(Member.class);
        verify(memberMapper).insert(member.capture());
        assertNull(member.getValue().getPhone());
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
    void invalidFieldsStopBeforeTheEmailCodeIsTried() {
        assertEquals("登录名以字母开头，只能包含字母、数字和下划线",
                assertThrows(BizException.class, () -> service.apply(apply("2016liming"), CLIENT)).getMessage());
        verify(emailCodes, never()).verify(any(), any(), any());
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
                assertThrows(BizException.class, () -> service.resubmit(me, resubmit(null))).getErrorCode());

        pending.setStatus("rejected");
        pending.setEmail("li@example.com");
        pending.setEmailVerifiedAt(NOW.minusDays(3));
        service.resubmit(me, resubmit(null));
        ArgumentCaptor<MemberAuditLog> audit = ArgumentCaptor.forClass(MemberAuditLog.class);
        verify(auditLogMapper).insert(audit.capture());
        assertOnlyEducation(audit.getValue());
        verify(memberMapper).update(isNull(), any());
        verify(notifications).toAdmins(eq("member.applied"), eq("member:audit"), anyString(), anyString(), anyString(),
                eq("member"), anyLong());
    }

    @Test
    void resubmitKeepsAVerifiedEmailWithoutANewCode() {
        Member rejected = rejected("LI@Example.com", NOW.minusDays(3));
        service.resubmit(new MemberPrincipal(30L, "rejected", false), resubmit(null));
        verify(emailCodes, never()).verify(any(), any(), any());
        verify(emailCodes, never()).consume(any(), any());
        verify(memberMapper).update(isNull(), any());
        assertEquals("li@example.com", rejected.getEmail(), "大小写不同仍是同一个邮箱，按新填的写入");
    }

    @Test
    void resubmitWithANewOrUnverifiedEmailNeedsItsCode() {
        MemberPrincipal me = new MemberPrincipal(30L, "rejected", false);
        // 改了邮箱
        rejected("old@example.com", NOW.minusDays(3));
        doThrow(new BizException(ErrorCode.EMAIL_CODE_INVALID, "请输入邮箱收到的 6 位验证码"))
                .when(emailCodes).verify(EmailCodePurpose.BIND, "li@example.com", null);
        assertEquals(ErrorCode.EMAIL_CODE_INVALID,
                assertThrows(BizException.class, () -> service.resubmit(me, resubmit(null))).getErrorCode());
        verify(memberMapper, never()).update(any(), any());

        service.resubmit(me, resubmit(CODE));
        verify(emailCodes).verify(EmailCodePurpose.BIND, "li@example.com", CODE);
        verify(emailCodes).consume(EmailCodePurpose.BIND, "li@example.com");
        verify(memberMapper).update(isNull(), any());

        // 邮箱没改，但邮箱验证上线前申请的，从没验证过
        rejected("li@example.com", null);
        service.resubmit(me, resubmit(CODE));
        verify(emailCodes, times(2)).verify(EmailCodePurpose.BIND, "li@example.com", CODE);
    }

    @Test
    void resubmitRejectsAnEmailVerifiedByAnotherAccount() {
        rejected("old@example.com", null);
        when(memberMapper.exists(any())).thenReturn(true);
        assertEquals("这个邮箱已被其他账号使用，请换一个邮箱", assertThrows(BizException.class,
                () -> service.resubmit(new MemberPrincipal(30L, "rejected", false), resubmit(CODE))).getMessage());
        verify(memberMapper, never()).update(any(), any());
        verify(emailCodes, never()).consume(any(), any());
    }

    private Member rejected(String email, LocalDateTime emailVerifiedAt) {
        Member m = new Member();
        m.setId(30L);
        m.setStatus("rejected");
        m.setEmail(email);
        m.setEmailVerifiedAt(emailVerifiedAt);
        when(memberMapper.selectById(30L)).thenReturn(m);
        return m;
    }

    private static void assertOnlyEducation(MemberAuditLog log) {
        var snapshot = JsonMapper.builder().build().readTree(log.getSnapshot());
        assertEquals(2, snapshot.size());
        assertTrue(snapshot.has("gradYear") && snapshot.has("major"));
    }

    private static MemberAuthDto.ApplyRequest apply(String username) {
        return apply(username, TICKET);
    }

    private static MemberAuthDto.ApplyRequest apply(String username, String wechatTicket) {
        return new MemberAuthDto.ApplyRequest(wechatTicket, username, "secret2026", " 李明 ", 2016, "计算机系", "",
                "13800000000", " " + EMAIL + " ", CODE, null, null, true);
    }

    private static MemberAuthDto.ResubmitRequest resubmit(String emailCode) {
        return new MemberAuthDto.ResubmitRequest("李明", 2016, "计算机系", "2012A01", null, "li@example.com", emailCode,
                null, null);
    }
}
