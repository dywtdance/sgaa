package org.sgaa.notify.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.notify.dto.NotificationDto;
import org.sgaa.notify.entity.Notification;
import org.sgaa.notify.entity.NotificationRead;
import org.sgaa.notify.mapper.NotificationInboxMapper;
import org.sgaa.notify.mapper.NotificationMapper;
import org.sgaa.notify.mapper.NotificationReadMapper;
import org.sgaa.notify.rule.TempPasswordNotice;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

/**
 * 站内通知收件箱：会员与后台账号查看自己的通知、未读数，标记已读（docs/spec/SPEC.md 4.10，docs/database.md 4.6）。
 *
 * <p>谁能看到哪些通知：
 * <ul>
 *   <li>会员：发给自己的（audience = member）和全站公告（audience = all）；</li>
 *   <li>后台账号：audience = admin，且 required_permission 为空或是自己拥有的权限（如新的认证申请只给有 member:audit 的人）。</li>
 * </ul>
 * 已读记在 notification_read。账号创建之前发出的通知（全站公告、以前的后台通知）一律算已读，新账号不会一进来就有一堆未读。
 * 临时密码通知过期后，正文中的临时密码显示为「已失效」（TempPasswordNotice）。
 */
@Service
@RequiredArgsConstructor
public class NotificationInboxService {

    static final String READER_MEMBER = "member";
    static final String READER_ADMIN = "admin";
    /** 一次“全部已读”最多处理的条数；更早的未读下次再点一次即可 */
    static final int MARK_ALL_LIMIT = 500;

    /** 该通知是否已被当前读者读过；表名 notification 即主查询的表 */
    private static final String READ_EXISTS = "SELECT 1 FROM notification_read r WHERE r.notification_id = notification.id"
            + " AND r.reader_type = {0} AND r.reader_id = {1}";

    private final NotificationMapper mapper;
    private final NotificationReadMapper readMapper;
    private final NotificationInboxMapper inboxMapper;
    private final MemberMapper memberMapper;
    private final SysUserMapper sysUserMapper;
    private final Clock clock;

    // ------------------------------------------------------------------ 会员

    public PageResult<NotificationDto.Item> memberPage(long memberId, long page, long size) {
        return page(memberReader(memberId), page, size);
    }

    public long memberUnread(long memberId) {
        return mapper.selectCount(unread(memberReader(memberId)));
    }

    public void memberMarkRead(long memberId, List<Long> ids) {
        markRead(memberReader(memberId), ids);
    }

    // ------------------------------------------------------------------ 后台

    public PageResult<NotificationDto.Item> adminPage(AdminPrincipal admin, long page, long size) {
        return page(adminReader(admin), page, size);
    }

    public long adminUnread(AdminPrincipal admin) {
        return mapper.selectCount(unread(adminReader(admin)));
    }

    public void adminMarkRead(AdminPrincipal admin, List<Long> ids) {
        markRead(adminReader(admin), ids);
    }

    // ------------------------------------------------------------------ 内部

    /**
     * @param since   账号创建时间，在此之前的通知算已读
     * @param visible 这个读者能看到的通知（查询条件）
     */
    private record Reader(String type, long id, LocalDateTime since, Consumer<LambdaQueryWrapper<Notification>> visible) {

        LambdaQueryWrapper<Notification> query() {
            LambdaQueryWrapper<Notification> w = new LambdaQueryWrapper<>();
            visible.accept(w);
            return w;
        }

        boolean readBefore(Notification n) {
            return since != null && n.getCreateTime() != null && n.getCreateTime().isBefore(since);
        }
    }

    private Reader memberReader(long memberId) {
        Member m = memberMapper.selectById(memberId);
        if (m == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return new Reader(READER_MEMBER, memberId, m.getCreateTime(), w -> w.and(x -> x
                .nested(y -> y.eq(Notification::getAudience, NotificationService.AUDIENCE_MEMBER)
                        .eq(Notification::getTargetMemberId, memberId))
                .or()
                .eq(Notification::getAudience, NotificationService.AUDIENCE_ALL)));
    }

    private Reader adminReader(AdminPrincipal admin) {
        SysUser u = sysUserMapper.selectById(admin.id());
        if (u == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        Set<String> permissions = admin.permissions();
        return new Reader(READER_ADMIN, admin.id(), u.getCreateTime(), w -> {
            w.eq(Notification::getAudience, NotificationService.AUDIENCE_ADMIN);
            if (permissions.isEmpty()) {
                w.isNull(Notification::getRequiredPermission);
            } else {
                w.and(x -> x.isNull(Notification::getRequiredPermission)
                        .or()
                        .in(Notification::getRequiredPermission, permissions));
            }
        });
    }

    private PageResult<NotificationDto.Item> page(Reader reader, long page, long size) {
        Page<Notification> result = mapper.selectPage(new Page<>(page, size), reader.query()
                .orderByDesc(Notification::getCreateTime)
                .orderByDesc(Notification::getId));
        Set<Long> read = readIds(reader, result.getRecords().stream().map(Notification::getId).toList());
        LocalDateTime now = LocalDateTime.now(clock);
        return PageResult.of(result, n -> toItem(n, read.contains(n.getId()) || reader.readBefore(n), now));
    }

    /** 未读：能看到、账号创建之后发出、没有已读记录。 */
    private static LambdaQueryWrapper<Notification> unread(Reader reader) {
        return reader.query()
                .ge(reader.since() != null, Notification::getCreateTime, reader.since())
                .notExists(READ_EXISTS, reader.type(), reader.id());
    }

    /** ids 为空表示全部已读；只处理当前读者能看到的通知，别人的 id 直接忽略。 */
    private void markRead(Reader reader, List<Long> ids) {
        LambdaQueryWrapper<Notification> query;
        if (ids == null || ids.isEmpty()) {
            query = unread(reader).last("LIMIT " + MARK_ALL_LIMIT);
        } else {
            query = reader.query().in(Notification::getId, new LinkedHashSet<>(ids));
        }
        List<Long> targets = mapper.selectList(query.select(Notification::getId)).stream()
                .map(Notification::getId)
                .toList();
        if (!targets.isEmpty()) {
            inboxMapper.insertRead(reader.type(), reader.id(), targets);
        }
    }

    private Set<Long> readIds(Reader reader, List<Long> notificationIds) {
        if (notificationIds.isEmpty()) {
            return Set.of();
        }
        Set<Long> read = new HashSet<>();
        readMapper.selectList(new LambdaQueryWrapper<NotificationRead>()
                        .select(NotificationRead::getNotificationId)
                        .eq(NotificationRead::getReaderType, reader.type())
                        .eq(NotificationRead::getReaderId, reader.id())
                        .in(NotificationRead::getNotificationId, notificationIds))
                .forEach(r -> read.add(r.getNotificationId()));
        return read;
    }

    private static NotificationDto.Item toItem(Notification n, boolean read, LocalDateTime now) {
        String content = TempPasswordNotice.expired(n.getExpiresAt(), now)
                ? TempPasswordNotice.invalidate(n.getContent())
                : n.getContent();
        return new NotificationDto.Item(n.getId(), n.getType(), n.getTitle(), content, n.getLink(), read,
                n.getCreateTime());
    }
}
