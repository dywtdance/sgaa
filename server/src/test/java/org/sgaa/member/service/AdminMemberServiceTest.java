package org.sgaa.member.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.auth.rule.TempPasswords;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.AdminMemberDto;
import org.sgaa.member.entity.Member;
import org.sgaa.member.entity.MemberAuditLog;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberAuditLogMapper;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import tools.jackson.databind.json.JsonMapper;

class AdminMemberServiceTest {

    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.3", "JUnit");
    private static final AdminPrincipal ME = new AdminPrincipal(1, "admin", "管理员", false,
            Set.of("member:view", "member:audit", "member:disable"));

    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final MemberAuditLogMapper auditLogMapper = mock(MemberAuditLogMapper.class);
    private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final OperationLogService operationLog = mock(OperationLogService.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

    private final AdminMemberService service = new AdminMemberService(memberMapper, mock(MemberWechatMapper.class),
            auditLogMapper, mock(SysUserMapper.class), refreshTokenService, notifications, operationLog, passwordEncoder,
            TestAuth.fixedClock(), JsonMapper.builder().build());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(Member.class, MemberWechat.class, MemberAuditLog.class);
    }

    @BeforeEach
    void updatesSucceed() {
        when(memberMapper.update(isNull(), any())).thenReturn(1);
    }

    @Test
    void keywordMatchesContactFieldsOnlyWithViewContactPermission() {
        when(memberMapper.selectPage(ArgumentMatchers.<Page<Member>>any(), any())).thenReturn(new Page<>(1, 20, 0));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Member>> query =
                ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper.class);

        service.page(ME, "10000000000", null, null, 1, 20);
        AdminPrincipal contactViewer = new AdminPrincipal(2, "viewer", "查看者", false,
                Set.of("member:view", "member:view-contact"));
        service.page(contactViewer, "10000000000", null, null, 1, 20);
        verify(memberMapper, org.mockito.Mockito.times(2)).selectPage(ArgumentMatchers.<Page<Member>>any(), query.capture());

        String masked = query.getAllValues().get(0).getSqlSegment();
        assertTrue(masked.contains("real_name"), masked);
        for (String column : List.of("phone", "email", "student_no")) {
            assertFalse(masked.contains(column), "无 member:view-contact 时不应按 " + column + " 查找：" + masked);
        }
        String full = query.getAllValues().get(1).getSqlSegment();
        for (String column : List.of("phone", "email", "student_no")) {
            assertTrue(full.contains(column), full);
        }
    }

    @Test
    void listAndDetailMaskContactsAndFilterHistoricalSnapshots() {
        Member m = member("pending", null);
        m.setGradYear(2020);
        m.setPhone("10000000000");
        m.setEmail("demo@example.invalid");
        m.setStudentNo("DEMO123");
        Page<Member> page = new Page<>(1, 20, 1);
        page.setRecords(List.of(m));
        when(memberMapper.selectPage(ArgumentMatchers.<Page<Member>>any(), any())).thenReturn(page);
        var row = service.page(ME, "", null, null, 1, 20).records().getFirst();
        assertEquals("100****0000", row.phone());
        assertEquals("d***@example.invalid", row.email());

        MemberAuditLog old = new MemberAuditLog();
        old.setId(1L);
        old.setSnapshot("""
                {"gradYear":2020,"major":"示例专业","studentNo":"DEMO123","phone":"10000000000",
                 "realName":"示例","email":"demo@example.invalid","applyNote":"私人备注","other":"未知字段"}
                """);
        when(memberMapper.selectById(30L)).thenReturn(m);
        when(auditLogMapper.selectList(any())).thenReturn(List.of(old));
        var detail = service.detail(30L);
        assertEquals(row.phone(), detail.phone());
        assertEquals(row.email(), detail.email());
        assertEquals("****", detail.studentNo());
        assertEquals("{\"gradYear\":2020,\"major\":\"示例专业\"}", detail.logs().getFirst().snapshot());

        old.setSnapshot("malformed");
        m.setPhone(null);
        var missing = service.detail(30L);
        assertNull(missing.phone());
        assertNull(missing.logs().getFirst().snapshot());
    }

    @Test
    void contactRequiresAnAuditEntryBeforeReturningPlaintext() {
        Member m = member("approved", null);
        m.setEmail("demo@example.invalid");
        m.setStudentNo("DEMO123");
        when(memberMapper.selectById(30L)).thenReturn(m);
        var contact = service.contact(ME, 30L, CLIENT);
        assertEquals(m.getEmail(), contact.email());
        assertEquals(m.getStudentNo(), contact.studentNo());
        assertFalse(contact.toString().contains(m.getEmail()));
        verify(operationLog).record(1L, "member", "view_contact", "member", 30L, null, CLIENT);

        doThrow(new IllegalStateException()).when(operationLog)
                .record(1L, "member", "view_contact", "member", 30L, null, CLIENT);
        assertThrows(IllegalStateException.class, () -> service.contact(ME, 30L, CLIENT));
        assertThrows(BizException.class, () -> service.contact(ME, 99L, CLIENT));
    }

    @Test
    void approvePendingApplication() {
        when(memberMapper.selectById(30L)).thenReturn(member("pending", null));
        service.approve(ME, 30L, CLIENT);
        MemberAuditLog log = capturedAudit();
        assertEquals("approve", log.getAction());
        assertEquals("pending", log.getFromStatus());
        assertEquals("approved", log.getToStatus());
        verify(notifications).toMember(eq("member.approved"), eq(30L), anyString(), anyString(), eq("/me"), eq("member"), eq(30L));
        verify(operationLog).record(1L, "member", "approve", "member", 30L, null, CLIENT);
    }

    @Test
    void reviewingANonPendingMemberIsAConflict() {
        when(memberMapper.selectById(30L)).thenReturn(member("approved", LocalDateTime.now()));
        BizException e = assertThrows(BizException.class, () -> service.approve(ME, 30L, CLIENT));
        assertEquals(ErrorCode.CONFLICT, e.getErrorCode());
        verify(memberMapper, never()).update(any(), any());
    }

    @Test
    void rejectNeedsAReasonAndSendsIt() {
        assertThrows(BizException.class, () -> service.reject(ME, 30L, "  ", CLIENT));
        when(memberMapper.selectById(30L)).thenReturn(member("pending", null));
        service.reject(ME, 30L, "毕业年份与学号不符", CLIENT);
        assertEquals("毕业年份与学号不符", capturedAudit().getReason());
        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        verify(notifications).toMember(eq("member.rejected"), eq(30L), anyString(), content.capture(), any(), any(), any());
        assertEquals("原因：毕业年份与学号不符。你可以修改资料后重新提交。", content.getValue());
    }

    @Test
    void disableRevokesTokens() {
        when(memberMapper.selectById(30L)).thenReturn(member("approved", LocalDateTime.now()));
        service.disable(ME, 30L, null, CLIENT);
        verify(refreshTokenService).revokeAll(TokenRealm.MEMBER, 30L, RefreshTokenService.REASON_DISABLED);
        assertEquals("disabled", capturedAudit().getToStatus());
    }

    @Test
    void restoreReturnsToApprovedOnlyIfEverApproved() {
        when(memberMapper.selectById(30L)).thenReturn(member("disabled", LocalDateTime.now()));
        service.restore(ME, 30L, CLIENT);
        assertEquals("approved", capturedAudit().getToStatus());

        AdminMemberServiceTest other = new AdminMemberServiceTest();
        other.updatesSucceed();
        when(other.memberMapper.selectById(31L)).thenReturn(member("disabled", null));
        other.service.restore(ME, 31L, CLIENT);
        assertEquals("pending", other.capturedAudit().getToStatus());
    }

    @Test
    void concurrentChangeIsReported() {
        when(memberMapper.selectById(30L)).thenReturn(member("pending", null));
        when(memberMapper.update(isNull(), any())).thenReturn(0);
        assertEquals("会员状态已被其他人修改，请刷新后重试",
                assertThrows(BizException.class, () -> service.approve(ME, 30L, CLIENT)).getMessage());
        verify(auditLogMapper, never()).insert(any(MemberAuditLog.class));
    }

    @Test
    void resetPasswordIssuesATempPasswordAndSendsItToTheMember() {
        Member m = member("approved", LocalDateTime.now());
        m.setUsername("liming2016");
        when(memberMapper.selectById(30L)).thenReturn(m);
        when(passwordEncoder.encode(anyString())).thenReturn("{bcrypt}hash");

        AdminMemberDto.TempPassword result = service.resetPassword(ME, 30L, CLIENT);

        String temp = result.tempPassword();
        LocalDateTime expiresAt = LocalDateTime.now(TestAuth.fixedClock()).plus(TempPasswords.VALIDITY);
        assertEquals(TempPasswords.LENGTH, temp.length());
        assertNull(CredentialRules.checkPassword(temp, "liming2016"));
        assertEquals("liming2016", result.username());
        assertEquals(expiresAt, result.expiresAt());
        assertFalse(result.toString().contains(temp), "toString 不能带出临时密码");

        verify(passwordEncoder).encode(temp);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<Member>> update = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(memberMapper).update(isNull(), update.capture());
        String sqlSet = update.getValue().getSqlSet();
        assertTrue(sqlSet.contains("must_change_password") && sqlSet.contains("temp_password_expires_at"), sqlSet);
        assertTrue(update.getValue().getParamNameValuePairs().containsValue(true));

        verify(refreshTokenService).revokeAll(TokenRealm.MEMBER, 30L, RefreshTokenService.REASON_PASSWORD_RESET);
        verify(notifications).sendTempPassword(30L, temp, expiresAt);
        verify(operationLog).record(1L, "member", "reset_password", "member", 30L, null, CLIENT);
        MemberAuditLog log = capturedAudit();
        assertEquals("reset_password", log.getAction());
        assertEquals("approved", log.getFromStatus());
        assertEquals("approved", log.getToStatus());
    }

    @Test
    void resetPasswordOfAMissingMemberIsNotFound() {
        BizException e = assertThrows(BizException.class, () -> service.resetPassword(ME, 99L, CLIENT));
        assertEquals(ErrorCode.NOT_FOUND, e.getErrorCode());
        verify(notifications, never()).sendTempPassword(anyLong(), anyString(), any());
    }

    private MemberAuditLog capturedAudit() {
        ArgumentCaptor<MemberAuditLog> captor = ArgumentCaptor.forClass(MemberAuditLog.class);
        verify(auditLogMapper).insert(captor.capture());
        return captor.getValue();
    }

    private static Member member(String status, LocalDateTime approvedAt) {
        Member m = new Member();
        m.setId(30L);
        m.setStatus(status);
        m.setApprovedAt(approvedAt);
        m.setRealName("李明");
        return m;
    }
}
