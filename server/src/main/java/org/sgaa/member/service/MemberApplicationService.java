package org.sgaa.member.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.text.TextRules;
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
import org.sgaa.member.rule.EmailCodeRules;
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
 *   <li>邮箱必填，提交时带上邮箱收到的验证码（member.emailcode.EmailCodeService），通过后邮箱即为已验证；
 *       已验证的邮箱可以登录，所以全站唯一。手机号选填、不验证（docs/database.md 第 7 节 2026-12-14）；</li>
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
    private final EmailCodeService emailCodes;
    private final WechatTicketService wechatTickets;
    private final PasswordEncoder passwordEncoder;
    private final SiteSettingService siteSettings;
    private final NotificationService notifications;
    private final MemberAuthService authService;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    @Transactional
    public AuthTokens apply(MemberAuthDto.ApplyRequest request, ClientInfo client) {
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
        // 邮箱验证码：核对通过才查邮箱是否被占用，只有邮箱的主人才能知道它注册过没有；验证码等账号建好才作废
        String email = TextRules.trim(request.email());
        emailCodes.verify(EmailCodePurpose.BIND, email, request.emailCode());
        checkEmailFree(email, null);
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
        member.setEmailVerifiedAt(now);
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
        emailCodes.consume(EmailCodePurpose.BIND, email);
        log.info("收到认证申请 memberId={} gradYear={} wechat={}", member.getId(), member.getGradYear(), wechat != null);
        return authService.issue(member.getId(), false, client);
    }

    public MemberAuthDto.Application myApplication(MemberPrincipal principal) {
        Member m = memberMapper.selectById(principal.id());
        if (m == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return new MemberAuthDto.Application(m.getRealName(), m.getGradYear(), m.getMajor(), m.getStudentNo(),
                m.getPhone(), m.getEmail(), m.getEmailVerifiedAt() != null, m.getRecommender(), m.getApplyNote(),
                m.getStatus(), m.getRejectReason(), m.getSubmittedAt());
    }

    /**
     * 被驳回后修改资料重新提交。邮箱没改且已验证过的，不用再收验证码；改了邮箱、或原邮箱还没验证过（邮箱验证上线前的申请），
     * 要带上新邮箱的验证码。
     */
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
        String email = TextRules.trim(request.email());
        boolean keepVerified = member.getEmailVerifiedAt() != null && EmailCodeRules.sameEmail(member.getEmail(), email);
        if (!keepVerified) {
            emailCodes.verify(EmailCodePurpose.BIND, email, request.emailCode());
            checkEmailFree(email, member.getId());
        }
        LocalDateTime emailVerifiedAt = keepVerified ? member.getEmailVerifiedAt() : now;
        String from = member.getStatus();
        applyProfile(member, request.realName(), request.gradYear(), request.major(), request.studentNo(),
                request.phone(), request.email(), request.recommender(), request.applyNote());
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getRealName, member.getRealName())
                .set(Member::getGradYear, member.getGradYear())
                .set(Member::getMajor, member.getMajor())
                .set(Member::getStudentNo, member.getStudentNo())
                .set(Member::getPhone, member.getPhone())
                .set(Member::getEmail, member.getEmail())
                .set(Member::getEmailVerifiedAt, emailVerifiedAt)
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
        if (!keepVerified) {
            emailCodes.consume(EmailCodePurpose.BIND, email);
        }
        log.info("会员重新提交认证申请 memberId={}", member.getId());
    }

    /**
     * 已验证的邮箱全站唯一（member.email_verified_key 唯一索引），也是登录账号。申请时被占用就提示去登录：
     * 走到这里时已经核对过验证码，看到这句话的只会是邮箱的主人。
     *
     * @param selfId 重新提交时为本人 id，自己的邮箱不算被占用
     */
    private void checkEmailFree(String email, Long selfId) {
        boolean taken = memberMapper.exists(new LambdaQueryWrapper<Member>()
                .eq(Member::getEmail, email)
                .isNotNull(Member::getEmailVerifiedAt)
                .ne(selfId != null, Member::getId, selfId));
        if (taken) {
            throw BizException.conflict(selfId == null
                    ? "这个邮箱已经注册过账号，可以用它直接登录；忘记密码请联系秘书处"
                    : "这个邮箱已被其他账号使用，请换一个邮箱");
        }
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
