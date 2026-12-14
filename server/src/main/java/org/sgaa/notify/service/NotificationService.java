package org.sgaa.notify.service;

import java.time.LocalDateTime;
import java.util.List;

import org.sgaa.notify.entity.Notification;
import org.sgaa.notify.mapper.NotificationMapper;
import org.sgaa.notify.rule.TempPasswordNotice;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 站内通知（docs/database.md 4.6）：业务只调用这里发布事件，通知模块写 notification；
 * 微信模板消息在接通微信（M1-5）后由这里一并触发，外发失败不影响站内通知。邮件目前只发验证码（MailService），
 * 由 member.emailcode 直接调用，不经过站内通知。
 *
 * <p>受众：member 某个会员；admin 按权限发给后台账号（如新的认证申请发给有 member:audit 的人）；all 全站公告。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    public static final String AUDIENCE_ALL = "all";
    public static final String AUDIENCE_MEMBER = "member";
    public static final String AUDIENCE_ADMIN = "admin";

    private final NotificationMapper mapper;

    /**
     * 发给某个会员。
     *
     * @param type 事件编码，如 member.approved
     * @param link 点击后跳转的前台路径，可为空
     */
    public long toMember(String type, long memberId, String title, String content, String link, String bizType, Long bizId) {
        Notification n = base(type, AUDIENCE_MEMBER, title, content, link, bizType, bizId);
        n.setTargetMemberId(memberId);
        mapper.insert(n);
        log.debug("站内通知 type={} memberId={} id={}", type, memberId, n.getId());
        return n.getId();
    }

    /**
     * 发给拥有某个权限的后台账号。
     *
     * @param link 点击后跳转的后台路径，可为空
     */
    public long toAdmins(String type, String requiredPermission, String title, String content, String link, String bizType,
            Long bizId) {
        Notification n = base(type, AUDIENCE_ADMIN, title, content, link, bizType, bizId);
        n.setRequiredPermission(requiredPermission);
        mapper.insert(n);
        log.debug("后台通知 type={} permission={} id={}", type, requiredPermission, n.getId());
        return n.getId();
    }

    /**
     * 管理员重置密码后发给会员的站内信，正文含临时密码（TempPasswordNotice）。该会员以前的临时密码通知先失效。
     * 微信模板消息（M1-5）只提示到站内信查看，不带密码。
     */
    public long sendTempPassword(long memberId, String tempPassword, LocalDateTime expiresAt) {
        expireTempPasswords(memberId);
        Notification n = base(TempPasswordNotice.TYPE, AUDIENCE_MEMBER, TempPasswordNotice.TITLE,
                TempPasswordNotice.content(tempPassword, expiresAt), TempPasswordNotice.LINK, "member", memberId);
        n.setTargetMemberId(memberId);
        n.setExpiresAt(expiresAt);
        mapper.insert(n);
        log.debug("站内通知 type={} memberId={} id={}", TempPasswordNotice.TYPE, memberId, n.getId());
        return n.getId();
    }

    /** 会员改了密码，或管理员再次重置：该会员还带着临时密码的通知立即失效。返回改写的条数。 */
    public int expireTempPasswords(long memberId) {
        return invalidate(mapper.selectList(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getAudience, AUDIENCE_MEMBER)
                .eq(Notification::getTargetMemberId, memberId)
                .eq(Notification::getType, TempPasswordNotice.TYPE)
                .isNotNull(Notification::getExpiresAt)));
    }

    /** 已过期的临时密码通知改写正文（TempPasswordNoticeJob 每小时调用）。返回改写的条数。 */
    public int expireOverdueTempPasswords(LocalDateTime now) {
        return invalidate(mapper.selectList(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getType, TempPasswordNotice.TYPE)
                .isNotNull(Notification::getExpiresAt)
                .le(Notification::getExpiresAt, now)));
    }

    /** 正文里的临时密码换成「已失效」，并清空 expires_at，表示这条已经处理过。 */
    private int invalidate(List<Notification> notices) {
        for (Notification n : notices) {
            mapper.update(null, new LambdaUpdateWrapper<Notification>()
                    .set(Notification::getContent, TempPasswordNotice.invalidate(n.getContent()))
                    .set(Notification::getExpiresAt, null)
                    .eq(Notification::getId, n.getId()));
        }
        return notices.size();
    }

    private static Notification base(String type, String audience, String title, String content, String link,
            String bizType, Long bizId) {
        Notification n = new Notification();
        n.setType(type);
        n.setAudience(audience);
        n.setTitle(title);
        n.setContent(content);
        n.setLink(link);
        n.setBizType(bizType);
        n.setBizId(bizId);
        return n;
    }
}
