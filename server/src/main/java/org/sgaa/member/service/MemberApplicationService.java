package org.sgaa.member.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.entity.Member;
import org.sgaa.member.entity.MemberAuditLog;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberAuditLogMapper;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.rule.MemberProfileRules;
import org.sgaa.member.rule.MemberStatusRules;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.site.service.SiteSettingService;
import org.sgaa.wechat.service.WechatIdentity;
import org.sgaa.wechat.service.WechatTicketService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 校友认证申请（sgaa/SPEC.md 2.2；一期流程见 PHASE1_REQUIREMENTS 3.4）。
 *
 * <ul>
 *   <li>网站账号（登录名 + 密码）是会员的身份，申请不需要微信。微信是可选的旁路：绑定后可在微信内免密登录、
 *       接收服务号模板消息。申请时已拿到微信身份凭据的（如在微信内打开网站），随申请一起绑定；一个微信只能绑一个会员；</li>
 *   <li>提交后会员为待审核并直接登录，同时给有 member:audit 权限的后台账号发通知；</li>
 *   <li>被驳回后可修改资料重新提交，回到待审核；每次提交都在审核记录里留一份资料快照。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberApplicationService {

    public static final String NOTIFY_APPLIED = "member.applied";

    private final MemberMapper memberMapper;
    private final MemberWechatMapper wechatMapper;
    private final MemberAuditLogMapper auditLogMapper;
    private final CaptchaService captchaService;
    private final WechatTicketService wechatTickets;
    private final PasswordEncoder passwordEncoder;
    private final SiteSettingService siteSettings;
    private final NotificationService notifications;
    private final MemberAuthService authService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    @Transactional
    public AuthTokens apply(MemberAuthDto.ApplyRequest request, ClientInfo client) {
        captchaService.verify(request.captchaId(), request.captchaCode());
        String username = TextRules.trim(request.username());
        require(CredentialRules.checkUsername(username));
        require(CredentialRules.checkPassword(request.password(), username));
        LocalDateTime now = LocalDateTime.now(clock);
        require(MemberProfileRules.checkApplication(request.realName(), request.gradYear(), request.major(),
                request.studentNo(), request.phone(), request.email(), request.recommender(), request.applyNote(),
                now.getYear()));
        if (!request.privacyAgreed()) {
            throw BizException.badRequest("请阅读并同意隐私政策");
        }
        if (memberMapper.exists(new LambdaQueryWrapper<Member>().eq(Member::getUsername, username))) {
            throw BizException.conflict("登录名已被使用，换一个吧");
        }
        // 微信可选；带了凭据就最后才作废：前面的格式问题改完还能接着用同一张凭据提交
        WechatIdentity wechat = null;
        String ticket = TextRules.trim(request.wechatTicket());
        if (!ticket.isEmpty()) {
            wechat = wechatTickets.consume(ticket)
                    .orElseThrow(() -> BizException.badRequest("微信关联已过期，请重新关联，或先不关联直接提交"));
            if (wechatMapper.exists(new LambdaQueryWrapper<MemberWechat>().eq(MemberWechat::getOpenid, wechat.openid()))) {
                throw BizException.conflict("该微信已绑定其他账号，请在微信中打开网站");
            }
        }

        Member member = new Member();
        member.setUsername(username);
        member.setNickname(TextRules.trim(request.realName()));
        member.setPasswordHash(passwordEncoder.encode(request.password()));
        member.setMustChangePassword(false);
        member.setStatus(MemberStatusRules.PENDING);
        member.setSubmittedAt(now);
        member.setPrivacyVersion(siteSettings.privacyVersion());
        member.setPrivacyAgreedAt(now);
        applyProfile(member, request.realName(), request.gradYear(), request.major(), request.studentNo(),
                request.phone(), request.email(), request.recommender(), request.applyNote());
        memberMapper.insert(member);

        if (wechat != null) {
            MemberWechat binding = new MemberWechat();
            binding.setMemberId(member.getId());
            binding.setOpenid(wechat.openid());
            binding.setUnionid(wechat.unionid());
            binding.setSubscribed(wechat.subscribed());
            binding.setSubscribedAt(wechat.subscribed() ? now : null);
            binding.setBoundAt(now);
            wechatMapper.insert(binding);
        }

        audit(member, "submit", null, MemberStatusRules.PENDING);
        notifyAdmins(member);
        log.info("收到认证申请 memberId={} gradYear={} wechat={}", member.getId(), member.getGradYear(), wechat != null);
        return authService.issue(member.getId(), false, client);
    }

    public MemberAuthDto.Application myApplication(MemberPrincipal principal) {
        Member m = memberMapper.selectById(principal.id());
        if (m == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return new MemberAuthDto.Application(m.getRealName(), m.getGradYear(), m.getMajor(), m.getStudentNo(),
                m.getPhone(), m.getEmail(), m.getRecommender(), m.getApplyNote(), m.getStatus(), m.getRejectReason(),
                m.getSubmittedAt());
    }

    /** 被驳回后修改资料重新提交。改了邮箱则需要重新验证。 */
    @Transactional
    public void resubmit(MemberPrincipal principal, MemberAuthDto.ResubmitRequest request) {
        Member member = memberMapper.selectById(principal.id());
        if (member == null || !MemberStatusRules.canResubmit(member.getStatus())) {
            throw BizException.conflict("当前状态不能重新提交申请");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        require(MemberProfileRules.checkApplication(request.realName(), request.gradYear(), request.major(),
                request.studentNo(), request.phone(), request.email(), request.recommender(), request.applyNote(),
                now.getYear()));
        String oldEmail = member.getEmail();
        String from = member.getStatus();
        applyProfile(member, request.realName(), request.gradYear(), request.major(), request.studentNo(),
                request.phone(), request.email(), request.recommender(), request.applyNote());
        boolean emailChanged = !Objects.equals(oldEmail, member.getEmail());
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getRealName, member.getRealName())
                .set(Member::getGradYear, member.getGradYear())
                .set(Member::getMajor, member.getMajor())
                .set(Member::getStudentNo, member.getStudentNo())
                .set(Member::getPhone, member.getPhone())
                .set(Member::getEmail, member.getEmail())
                .set(emailChanged, Member::getEmailVerifiedAt, null)
                .set(Member::getRecommender, member.getRecommender())
                .set(Member::getApplyNote, member.getApplyNote())
                .set(Member::getStatus, MemberStatusRules.PENDING)
                .set(Member::getRejectReason, null)
                .set(Member::getSubmittedAt, now)
                .set(Member::getUpdateTime, now)
                .eq(Member::getId, member.getId())
                .eq(Member::getStatus, from));
        member.setStatus(MemberStatusRules.PENDING);
        audit(member, "resubmit", from, MemberStatusRules.PENDING);
        notifyAdmins(member);
        log.info("会员重新提交认证申请 memberId={}", member.getId());
    }

    private void applyProfile(Member m, String realName, Integer gradYear, String major, String studentNo, String phone,
            String email, String recommender, String applyNote) {
        m.setRealName(TextRules.trim(realName));
        m.setGradYear(gradYear);
        m.setMajor(TextRules.trim(major));
        m.setStudentNo(blankToNull(studentNo));
        m.setPhone(blankToNull(phone));
        m.setEmail(blankToNull(email));
        m.setRecommender(blankToNull(recommender));
        m.setApplyNote(blankToNull(applyNote));
    }

    private void audit(Member m, String action, String from, String to) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("realName", m.getRealName());
        snapshot.put("gradYear", m.getGradYear());
        snapshot.put("major", m.getMajor());
        snapshot.put("studentNo", m.getStudentNo());
        snapshot.put("phone", m.getPhone());
        snapshot.put("email", m.getEmail());
        snapshot.put("recommender", m.getRecommender());
        snapshot.put("applyNote", m.getApplyNote());
        MemberAuditLog log = new MemberAuditLog();
        log.setMemberId(m.getId());
        log.setAction(action);
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setSnapshot(jsonMapper.writeValueAsString(snapshot));
        auditLogMapper.insert(log);
    }

    private void notifyAdmins(Member m) {
        notifications.toAdmins(NOTIFY_APPLIED, "member:audit", "新的认证申请",
                m.getRealName() + "（" + m.getGradYear() + " 届 · " + m.getMajor() + "）提交了校友认证申请，请审核。",
                "/members?status=pending", "member", m.getId());
    }

    private static String blankToNull(String s) {
        String t = TextRules.trim(s);
        return t.isEmpty() ? null : t;
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }
}
