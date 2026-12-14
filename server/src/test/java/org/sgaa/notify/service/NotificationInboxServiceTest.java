package org.sgaa.notify.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.notify.dto.NotificationDto;
import org.sgaa.notify.entity.Notification;
import org.sgaa.notify.entity.NotificationRead;
import org.sgaa.notify.mapper.NotificationInboxMapper;
import org.sgaa.notify.mapper.NotificationMapper;
import org.sgaa.notify.mapper.NotificationReadMapper;
import org.sgaa.notify.rule.TempPasswordNotice;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

class NotificationInboxServiceTest {

    /** TestAuth 固定时钟的北京时间 2026-09-01 10:00 */
    private static final LocalDateTime NOW = LocalDateTime.now(TestAuth.fixedClock());
    private static final LocalDateTime JOINED = NOW.minusDays(10);

    private final NotificationMapper mapper = mock(NotificationMapper.class);
    private final NotificationReadMapper readMapper = mock(NotificationReadMapper.class);
    private final NotificationInboxMapper inboxMapper = mock(NotificationInboxMapper.class);
    private final MemberMapper memberMapper = mock(MemberMapper.class);
    private final SysUserMapper sysUserMapper = mock(SysUserMapper.class);

    private final NotificationInboxService service = new NotificationInboxService(mapper, readMapper, inboxMapper,
            memberMapper, sysUserMapper, TestAuth.fixedClock());

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(Notification.class, NotificationRead.class, Member.class, SysUser.class);
    }

    @BeforeEach
    void accountsExist() {
        Member m = new Member();
        m.setId(8L);
        m.setCreateTime(JOINED);
        when(memberMapper.selectById(8L)).thenReturn(m);
        SysUser u = new SysUser();
        u.setId(3L);
        u.setCreateTime(JOINED);
        when(sysUserMapper.selectById(3L)).thenReturn(u);
    }

    @Test
    void readFlagsComeFromReadRecordsAndJoinTime() {
        Notification readOne = notice(1, "member.approved", NOW.minusDays(2));
        Notification unreadOne = notice(2, "member.rejected", NOW.minusDays(1));
        Notification oldAnnouncement = notice(3, "announcement", JOINED.minusDays(30));
        Notification newAnnouncement = notice(4, "announcement", NOW.minusHours(1));
        pageReturns(readOne, unreadOne, oldAnnouncement, newAnnouncement);
        when(readMapper.selectList(any())).thenReturn(List.of(read(1)));

        Map<Long, Boolean> flags = service.memberPage(8L, 1, 20).records().stream()
                .collect(Collectors.toMap(NotificationDto.Item::id, NotificationDto.Item::read));

        assertEquals(Map.of(1L, true, 2L, false, 3L, true, 4L, false), flags);
    }

    @Test
    void memberSeesOwnNoticesAndAnnouncementsNewestFirst() {
        pageReturns();
        service.memberPage(8L, 1, 20);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<Notification>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectPage(any(), captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertTrue(sql.contains("target_member_id") && sql.contains(" OR "), sql);
        assertTrue(sql.contains("ORDER BY create_time DESC,id DESC"), sql);
        assertTrue(captor.getValue().getParamNameValuePairs().values().containsAll(List.of("member", 8L, "all")));
    }

    @Test
    void expiredTempPasswordIsHiddenWhenRead() {
        Notification n = notice(5, TempPasswordNotice.TYPE, NOW.minusDays(4));
        n.setContent(TempPasswordNotice.content("Ab3dEf7hJk9m", NOW.minusDays(1)));
        n.setExpiresAt(NOW.minusDays(1));
        Notification fresh = notice(6, TempPasswordNotice.TYPE, NOW.minusHours(1));
        fresh.setContent(TempPasswordNotice.content("Zx8cVb5nMq2w", NOW.plusHours(71)));
        fresh.setExpiresAt(NOW.plusHours(71));
        pageReturns(n, fresh);
        when(readMapper.selectList(any())).thenReturn(List.of());

        List<NotificationDto.Item> items = service.memberPage(8L, 1, 20).records();
        assertFalse(items.get(0).content().contains("Ab3dEf7hJk9m"));
        assertTrue(items.get(0).content().contains("临时密码：已失效"));
        assertTrue(items.get(1).content().contains("Zx8cVb5nMq2w"), "没过期的照常显示");
    }

    @Test
    void unreadCountSkipsReadAndOlderNotices() {
        when(mapper.selectCount(any())).thenReturn(3L);
        assertEquals(3L, service.memberUnread(8L));
        String sql = capturedCount().getSqlSegment();
        assertTrue(sql.contains("create_time >="), sql);
        assertTrue(sql.contains("NOT EXISTS (SELECT 1 FROM notification_read r"), sql);
    }

    @Test
    void adminSeesNoticesForTheirPermissionsOnly() {
        when(mapper.selectCount(any())).thenReturn(0L);
        service.adminUnread(admin("member:audit"));
        LambdaQueryWrapper<Notification> w = capturedCount();
        String sql = w.getSqlSegment();
        assertTrue(sql.contains("required_permission IS NULL OR required_permission IN"), sql);
        assertTrue(w.getParamNameValuePairs().values().containsAll(List.of("admin", "member:audit", 3L)));
    }

    @Test
    void adminWithoutPermissionsSeesOnlyGeneralNotices() {
        when(mapper.selectCount(any())).thenReturn(0L);
        service.adminUnread(admin());
        String sql = capturedCount().getSqlSegment();
        assertTrue(sql.contains("required_permission IS NULL"), sql);
        assertFalse(sql.contains(" IN "), sql);
    }

    @Test
    void markReadIgnoresNoticesTheReaderCannotSee() {
        when(mapper.selectList(any())).thenReturn(List.of(notice(5, "member.approved", NOW)));
        service.memberMarkRead(8L, List.of(5L, 6L, 5L));
        verify(inboxMapper).insertRead("member", 8L, List.of(5L));
    }

    @Test
    void markAllReadTakesTheUnreadOnes() {
        when(mapper.selectList(any())).thenReturn(List.of(notice(5, "member.applied", NOW), notice(7, "member.applied", NOW)));
        service.adminMarkRead(admin("member:audit"), null);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<Notification>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectList(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertTrue(sql.contains("NOT EXISTS") && sql.endsWith("LIMIT " + NotificationInboxService.MARK_ALL_LIMIT), sql);
        verify(inboxMapper).insertRead("admin", 3L, List.of(5L, 7L));
    }

    @Test
    void nothingToMark() {
        when(mapper.selectList(any())).thenReturn(List.of());
        service.memberMarkRead(8L, List.of(99L));
        verify(inboxMapper, never()).insertRead(anyString(), anyLong(), anyCollection());
    }

    @Test
    void unknownAccountIsUnauthorized() {
        BizException e = assertThrows(BizException.class, () -> service.memberUnread(404L));
        assertEquals(ErrorCode.UNAUTHORIZED, e.getErrorCode());
    }

    // ---------------------------------------------------------------- 工具

    private void pageReturns(Notification... records) {
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<Notification> page = inv.getArgument(0);
            page.setRecords(List.of(records));
            page.setTotal(records.length);
            return page;
        });
    }

    private LambdaQueryWrapper<Notification> capturedCount() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<Notification>> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectCount(captor.capture());
        return captor.getValue();
    }

    private static AdminPrincipal admin(String... permissions) {
        return new AdminPrincipal(3L, "admin", "测试管理员", false, Set.of(permissions));
    }

    private static Notification notice(long id, String type, LocalDateTime createTime) {
        Notification n = new Notification();
        n.setId(id);
        n.setType(type);
        n.setTitle("标题" + id);
        n.setContent("正文" + id);
        n.setCreateTime(createTime);
        return n;
    }

    private static NotificationRead read(long notificationId) {
        NotificationRead r = new NotificationRead();
        r.setReaderType("member");
        r.setReaderId(8L);
        r.setNotificationId(notificationId);
        return r;
    }
}
