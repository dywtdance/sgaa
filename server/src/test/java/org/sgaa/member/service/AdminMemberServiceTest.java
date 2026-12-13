package org.sgaa.member.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.web.ClientInfo;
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

class AdminMemberServiceTest {

    private static final ClientInfo CLIENT = new ClientInfo("10.0.0.3", "JUnit");
    private static final AdminPrincipal ME = new AdminPrincipal(1, "admin", "管理员", false,
            Set.of("member:view", "member:audit", "member:disable"));

    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final MemberAuditLogMapper auditLogMapper = mock(MemberAuditLogMapper.class);
    private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final OperationLogService operationLog = mock(OperationLogService.class);

    private final AdminMemberService service = new AdminMemberService(memberMapper, mock(MemberWechatMapper.class),
            auditLogMapper, mock(SysUserMapper.class), refreshTokenService, notifications, operationLog, TestAuth.fixedClock());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(Member.class, MemberWechat.class, MemberAuditLog.class);
    }

    @BeforeEach
    void updatesSucceed() {
        when(memberMapper.update(isNull(), any())).thenReturn(1);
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
