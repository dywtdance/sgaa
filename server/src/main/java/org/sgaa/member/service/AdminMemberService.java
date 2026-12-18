package org.sgaa.member.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.rule.TempPasswords;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.log.LogMasks;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.AdminMemberDto;
import org.sgaa.member.entity.Member;
import org.sgaa.member.entity.MemberAuditLog;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberAuditLogMapper;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.rule.MemberStatusRules;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 后台会员管理：认证审核（通过、驳回）、停用与恢复（docs/spec/SPEC.md 2.1、2.2），重置密码（docs/spec/PHASE1_REQUIREMENTS.md 3.4）。
 *
 * <p>每次状态变更都写审核记录（member_audit_log）和操作日志，并给会员发站内通知；驳回必须填原因。
 * 停用后作废该会员全部 refresh token（AGENTS.md 3.3）；停用的会员仍能登录看到“已停用”提示，互动权限同游客。
 * 状态变更用条件更新（WHERE status = 原状态），两个管理员同时操作时后到的会失败，提示刷新。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminMemberService {

    /** 查看完整联系方式与学号的权限编码（V5 迁移）。 */
    static final String VIEW_CONTACT = "member:view-contact";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final MemberMapper memberMapper;
    private final MemberWechatMapper wechatMapper;
    private final MemberAuditLogMapper auditLogMapper;
    private final SysUserMapper sysUserMapper;
    private final RefreshTokenService refreshTokenService;
    private final NotificationService notifications;
    private final OperationLogService operationLog;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final JsonMapper jsonMapper;

    /**
     * 会员列表。按手机号、邮箱、学号精确查找仅限有 {@value #VIEW_CONTACT} 的账号：
     * 否则只看脱敏列表的人也能拿完整号码逐个试，反查出是谁（AGENTS.md 3.3 后台会员默认脱敏）。
     */
    public PageResult<AdminMemberDto.Item> page(AdminPrincipal me, String keyword, String status, Integer gradYear,
            long page, long size) {
        String kw = TextRules.trim(keyword);
        boolean contactSearch = me != null && me.hasPermission(VIEW_CONTACT);
        boolean pendingFirst = MemberStatusRules.PENDING.equals(status);
        LambdaQueryWrapper<Member> query = new LambdaQueryWrapper<Member>()
                .and(!kw.isEmpty(), w -> w.like(Member::getRealName, kw).or().like(Member::getUsername, kw)
                        .or().like(Member::getNickname, kw)
                        .or(contactSearch, c -> c.eq(Member::getPhone, kw).or().eq(Member::getEmail, kw)
                                .or().eq(Member::getStudentNo, kw)))
                .eq(!TextRules.isBlank(status), Member::getStatus, status)
                .eq(gradYear != null, Member::getGradYear, gradYear);
        // 待审核按提交先后处理，其他按最近提交在前
        if (pendingFirst) {
            query.orderByAsc(Member::getSubmittedAt);
        } else {
            query.orderByDesc(Member::getSubmittedAt);
        }
        query.orderByDesc(Member::getId);
        Page<Member> result = memberMapper.selectPage(new Page<>(page, size), query);
        Set<Long> bound = boundMemberIds(result.getRecords().stream().map(Member::getId).toList());
        return PageResult.of(result, m -> new AdminMemberDto.Item(m.getId(), m.getUsername(), m.getNickname(),
                m.getRealName(), m.getGradYear(), m.getMajor(), maskedPhone(m), maskedEmail(m), m.getStatus(),
                m.getSubmittedAt(), m.getApprovedAt(), bound.contains(m.getId())));
    }

    public AdminMemberDto.Detail detail(long id) {
        Member m = mustExist(id);
        MemberWechat w = wechatMapper.selectOne(new LambdaQueryWrapper<MemberWechat>().eq(MemberWechat::getMemberId, id));
        List<MemberAuditLog> logs = auditLogMapper.selectList(new LambdaQueryWrapper<MemberAuditLog>()
                .eq(MemberAuditLog::getMemberId, id)
                .orderByDesc(MemberAuditLog::getId));
        Map<Long, String> operators = operatorNames(logs);
        return new AdminMemberDto.Detail(m.getId(), m.getUsername(), m.getNickname(), m.getRealName(), m.getGradYear(),
                m.getMajor(), m.getStudentNo() == null ? null : "****", maskedPhone(m), maskedEmail(m),
                m.getEmailVerifiedAt() != null,
                m.getRecommender(), m.getApplyNote(), m.getStatus(), m.getRejectReason(), m.getSubmittedAt(),
                m.getApprovedAt(), m.getLastLoginTime(), m.getCreateTime(),
                w == null ? null : new AdminMemberDto.Wechat(Boolean.TRUE.equals(w.getSubscribed()), w.getBoundAt()),
                logs.stream().map(l -> new AdminMemberDto.AuditLog(l.getId(), l.getAction(), l.getFromStatus(),
                        l.getToStatus(), l.getReason(), l.getCreateUser() == null ? null : operators.get(l.getCreateUser()),
                        filteredSnapshot(l.getSnapshot()), l.getCreateTime())).toList());
    }

    private static String maskedPhone(Member m) {
        return m.getPhone() == null ? null : LogMasks.phone(m.getPhone());
    }

    private static String maskedEmail(Member m) {
        return m.getEmail() == null ? null : LogMasks.email(m.getEmail());
    }

    private String filteredSnapshot(String json) {
        if (json == null) {
            return null;
        }
        try {
            var snapshot = jsonMapper.readValue(json, AdminMemberDto.ApplicationSnapshot.class);
            return snapshot == null ? null : jsonMapper.writeValueAsString(snapshot);
        } catch (JacksonException ex) {
            // 旧格式无法解析时不能回退到原文，异常消息也可能包含原文。
            return null;
        }
    }

    @Transactional
    public AdminMemberDto.Contact contact(AdminPrincipal me, long id, ClientInfo client) {
        Member m = mustExist(id);
        operationLog.record(me.id(), "member", "view_contact", "member", id, null, client);
        return new AdminMemberDto.Contact(m.getPhone(), m.getEmail(), m.getStudentNo());
    }

    @Transactional
    public void approve(AdminPrincipal me, long id, ClientInfo client) {
        Member m = mustExist(id);
        if (!MemberStatusRules.canApprove(m.getStatus())) {
            throw stale(m);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        change(m, MemberStatusRules.APPROVED, w -> w.set(Member::getApprovedAt, now).set(Member::getRejectReason, null));
        audit(id, "approve", m.getStatus(), MemberStatusRules.APPROVED, null);
        notifications.toMember("member.approved", id, "认证已通过",
                "欢迎加入校友会！你现在可以报名活动、点赞收藏和参与留言。", "/me", "member", id);
        operationLog.record(me.id(), "member", "approve", "member", id, null, client);
        log.info("认证通过 memberId={}", id);
    }

    @Transactional
    public void reject(AdminPrincipal me, long id, String reason, ClientInfo client) {
        String why = TextRules.trim(reason);
        if (why.isEmpty()) {
            throw BizException.badRequest("请填写驳回原因");
        }
        Member m = mustExist(id);
        if (!MemberStatusRules.canReject(m.getStatus())) {
            throw stale(m);
        }
        change(m, MemberStatusRules.REJECTED, w -> w.set(Member::getRejectReason, why));
        audit(id, "reject", m.getStatus(), MemberStatusRules.REJECTED, why);
        notifications.toMember("member.rejected", id, "认证申请未通过",
                "原因：" + why + "。你可以修改资料后重新提交。", "/me", "member", id);
        operationLog.record(me.id(), "member", "reject", "member", id, Map.of("reason", why), client);
        log.info("认证驳回 memberId={}", id);
    }

    @Transactional
    public void disable(AdminPrincipal me, long id, String reason, ClientInfo client) {
        String why = blankToNull(reason);
        Member m = mustExist(id);
        if (!MemberStatusRules.canDisable(m.getStatus())) {
            throw stale(m);
        }
        change(m, MemberStatusRules.DISABLED, w -> { });
        audit(id, "disable", m.getStatus(), MemberStatusRules.DISABLED, why);
        refreshTokenService.revokeAll(TokenRealm.MEMBER, id, RefreshTokenService.REASON_DISABLED);
        notifications.toMember("member.disabled", id, "账号已停用",
                (why == null ? "" : "原因：" + why + "。") + "如有疑问请联系秘书处。", null, "member", id);
        operationLog.record(me.id(), "member", "disable", "member", id, why == null ? null : Map.of("reason", why), client);
        log.info("停用会员 memberId={}", id);
    }

    @Transactional
    public void restore(AdminPrincipal me, long id, ClientInfo client) {
        Member m = mustExist(id);
        if (!MemberStatusRules.canRestore(m.getStatus())) {
            throw stale(m);
        }
        String to = MemberStatusRules.restoredStatus(m.getApprovedAt() != null);
        change(m, to, w -> { });
        audit(id, "restore", m.getStatus(), to, null);
        notifications.toMember("member.restored", id, "账号已恢复",
                MemberStatusRules.APPROVED.equals(to) ? "你的账号已恢复正常使用。" : "你的账号已恢复，认证申请重新进入审核。",
                "/me", "member", id);
        operationLog.record(me.id(), "member", "restore", "member", id, null, client);
        log.info("恢复会员 memberId={} status={}", id, to);
    }

    /**
     * 重置密码：生成临时密码（72 小时有效，登录后必须修改），作废该会员全部登录，临时密码通过站内信发给会员，
     * 同时返回给操作人一次（只在电脑上用、又忘了密码的会员看不到站内信，需要管理员线下告知）。任何状态的会员都可以重置。
     */
    @Transactional
    public AdminMemberDto.TempPassword resetPassword(AdminPrincipal me, long id, ClientInfo client) {
        Member m = mustExist(id);
        String tempPassword = TempPasswords.generate(RANDOM);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime expiresAt = now.plus(TempPasswords.VALIDITY);
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getPasswordHash, passwordEncoder.encode(tempPassword))
                .set(Member::getMustChangePassword, true)
                .set(Member::getTempPasswordExpiresAt, expiresAt)
                .set(Member::getUpdateUser, OperatorContext.adminUserId())
                .set(Member::getUpdateTime, now)
                .eq(Member::getId, id));
        audit(id, "reset_password", m.getStatus(), m.getStatus(), null);
        refreshTokenService.revokeAll(TokenRealm.MEMBER, id, RefreshTokenService.REASON_PASSWORD_RESET);
        notifications.sendTempPassword(id, tempPassword, expiresAt);
        operationLog.record(me.id(), "member", "reset_password", "member", id, null, client);
        log.info("已重置会员密码 memberId={}", id);
        return new AdminMemberDto.TempPassword(id, m.getUsername(), tempPassword, expiresAt);
    }

    // ------------------------------------------------------------------ 内部

    private void change(Member m, String to, Consumer<LambdaUpdateWrapper<Member>> extra) {
        LambdaUpdateWrapper<Member> w = new LambdaUpdateWrapper<Member>()
                .set(Member::getStatus, to)
                .set(Member::getUpdateUser, OperatorContext.adminUserId())
                .set(Member::getUpdateTime, LocalDateTime.now(clock))
                .eq(Member::getId, m.getId())
                .eq(Member::getStatus, m.getStatus());
        extra.accept(w);
        if (memberMapper.update(null, w) == 0) {
            throw BizException.conflict("会员状态已被其他人修改，请刷新后重试");
        }
    }

    private void audit(long memberId, String action, String from, String to, String reason) {
        MemberAuditLog l = new MemberAuditLog();
        l.setMemberId(memberId);
        l.setAction(action);
        l.setFromStatus(from);
        l.setToStatus(to);
        l.setReason(reason);
        auditLogMapper.insert(l);
    }

    private Member mustExist(long id) {
        Member m = memberMapper.selectById(id);
        if (m == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "会员不存在");
        }
        return m;
    }

    private static BizException stale(Member m) {
        return BizException.conflict("会员当前为「" + MemberStatusRules.label(m.getStatus()) + "」，不能执行这个操作，请刷新后重试");
    }

    private Set<Long> boundMemberIds(List<Long> memberIds) {
        if (memberIds.isEmpty()) {
            return Set.of();
        }
        Set<Long> bound = new HashSet<>();
        wechatMapper.selectList(new LambdaQueryWrapper<MemberWechat>()
                        .select(MemberWechat::getMemberId)
                        .in(MemberWechat::getMemberId, memberIds))
                .forEach(w -> bound.add(w.getMemberId()));
        return bound;
    }

    private Map<Long, String> operatorNames(List<MemberAuditLog> logs) {
        List<Long> ids = logs.stream().map(MemberAuditLog::getCreateUser).filter(Objects::nonNull).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            for (SysUser u : sysUserMapper.selectByIds(ids)) {
                names.put(u.getId(), u.getRealName());
            }
        }
        return names;
    }

    private static String blankToNull(String s) {
        String t = TextRules.trim(s);
        return t.isEmpty() ? null : t;
    }
}
