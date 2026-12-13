package org.sgaa.notify.service;

import org.sgaa.notify.entity.Notification;
import org.sgaa.notify.mapper.NotificationMapper;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 站内通知（docs/database.md 4.6）：业务只调用这里发布事件，通知模块写 notification；
 * 微信模板消息、邮件的外发在接通微信（M1-5）和邮件（M3）后由这里一并触发，外发失败不影响站内通知。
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
