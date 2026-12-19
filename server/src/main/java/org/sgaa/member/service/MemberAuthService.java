package org.sgaa.member.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.dto.ChangePasswordRequest;
import org.sgaa.auth.login.LoginAttemptGuard;
import org.sgaa.auth.rule.CredentialRules;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.auth.token.RefreshResult;
import org.sgaa.auth.token.RefreshTokenService;
import org.sgaa.auth.token.TokenHashes;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.log.LogMasks;
import org.sgaa.common.redis.RedisCounter;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.emailcode.EmailCodePurpose;
import org.sgaa.member.emailcode.EmailCodeService;
import org.sgaa.member.entity.Member;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.rule.EmailCodeRules;
import org.sgaa.member.rule.MemberProfileRules;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.notify.service.NotificationService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 前台登录（电脑端账号密码 + 拼图滑块安全验证）、刷新、退出、改密、当前会员。微信内静默登录、扫码登录在 M1-5 接入。
 *
 * <p>账号可以是登录名，也可以是验证过的邮箱（未验证的邮箱不能登录）。
 * 待审核、已驳回、已停用的会员也能登录，前台据此显示状态卡片，互动权限与游客相同（MemberPrincipal）。
 * 登录顺序与提示口径同后台（system.service.AdminAuthService）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAuthService {

    private static final TokenRealm REALM = TokenRealm.MEMBER;
    static final Duration RESET_SUBMIT_WINDOW = Duration.ofMinutes(15);
    static final int MAX_RESET_SUBMIT_PER_EMAIL = 10;
    static final int MAX_RESET_SUBMIT_PER_IP = 30;
    private static final String RESET_EMAIL_RATE_PREFIX = "sgaa:rate:password-reset:email:";
    private static final String RESET_IP_RATE_PREFIX = "sgaa:rate:password-reset:ip:";

    private final MemberMapper memberMapper;
    private final MemberWechatMapper wechatMapper;
    private final PasswordEncoder passwordEncoder;
    private final CaptchaService captchaService;
    private final EmailCodeService emailCodes;
    private final RedisCounter counter;
    private final LoginAttemptGuard attemptGuard;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final MemberPrincipalService principalService;
    private final NotificationService notifications;
    private final MemberAvatarResolver avatarResolver;
    private final Clock clock;

    private volatile String dummyHash;

    public AuthTokens login(MemberAuthDto.LoginRequest request, ClientInfo client) {
        String account = request.account().trim();
        attemptGuard.checkAllowed(REALM, account, client.ip());
        captchaService.verify(request.captchaToken());

        Member member = findByAccount(account);
        boolean matched = passwordEncoder.matches(request.password(),
                member == null ? dummyHash() : member.getPasswordHash());
        if (member == null || !matched) {
            log.info("前台登录失败 account={} ip={} reason={}", LogMasks.account(account), client.ip(),
                    member == null ? "no_user" : "bad_password");
            throw attemptGuard.recordFailure(REALM, account, client.ip());
        }
        LocalDateTime now = LocalDateTime.now(clock);
        boolean mustChange = Boolean.TRUE.equals(member.getMustChangePassword());
        if (mustChange && member.getTempPasswordExpiresAt() != null && !now.isBefore(member.getTempPasswordExpiresAt())) {
            log.info("前台登录被拒：临时密码已过期 memberId={}", member.getId());
            throw new BizException(ErrorCode.TEMP_PASSWORD_EXPIRED);
        }
        attemptGuard.reset(REALM, account);
        markLogin(member.getId(), now);
        log.info("前台登录成功 memberId={} status={} ip={}", member.getId(), member.getStatus(), client.ip());
        return issue(member.getId(), mustChange, client);
    }

    public AuthTokens refresh(String refreshToken, ClientInfo client) {
        RefreshResult result = refreshTokenService.rotate(REALM, refreshToken, client);
        if (!result.isValid()) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "登录已过期，请重新登录");
        }
        long memberId = result.subjectId();
        MemberPrincipal principal = principalService.load(memberId).orElse(null);
        if (principal == null) {
            refreshTokenService.revokeAll(REALM, memberId, RefreshTokenService.REASON_DISABLED);
            throw new BizException(ErrorCode.UNAUTHORIZED, "账号不存在");
        }
        return new AuthTokens(jwtTokenService.issue(REALM, memberId), result.newRefreshToken(), principal.mustChangePassword());
    }

    public void logout(String refreshToken) {
        refreshTokenService.revokeByToken(REALM, refreshToken, RefreshTokenService.REASON_LOGOUT);
    }

    public MemberAuthDto.Me me(MemberPrincipal principal) {
        Member m = memberMapper.selectById(principal.id());
        if (m == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        boolean wechatBound = wechatMapper.exists(new LambdaQueryWrapper<MemberWechat>().eq(MemberWechat::getMemberId, m.getId()));
        String avatarUrl = avatarResolver.resolve(m.getAvatarFileId());
        return new MemberAuthDto.Me(m.getId(), m.getUsername(), m.getNickname(), displayName(m.getNickname(), m.getGradYear()),
                m.getRealName(), m.getGradYear(), m.getMajor(), m.getStatus(), m.getRejectReason(),
                Boolean.TRUE.equals(m.getMustChangePassword()), m.getEmailVerifiedAt() != null, wechatBound, avatarUrl);
    }

    /** 修改自己的密码：作废全部 refresh token（其他设备需重新登录），为当前设备签发新令牌。 */
    @Transactional
    public AuthTokens changePassword(MemberPrincipal principal, ChangePasswordRequest request, ClientInfo client) {
        Member member = memberMapper.selectById(principal.id());
        if (member == null || !passwordEncoder.matches(request.oldPassword(), member.getPasswordHash())) {
            throw BizException.badRequest("原密码不正确");
        }
        String error = CredentialRules.checkPassword(request.newPassword(), member.getUsername());
        if (error != null) {
            throw BizException.badRequest(error);
        }
        if (request.newPassword().equals(request.oldPassword())) {
            throw BizException.badRequest("新密码不能与原密码相同");
        }
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getPasswordHash, passwordEncoder.encode(request.newPassword()))
                .set(Member::getMustChangePassword, false)
                .set(Member::getTempPasswordExpiresAt, null)
                .set(Member::getUpdateTime, LocalDateTime.now(clock))
                .eq(Member::getId, member.getId()));
        refreshTokenService.revokeAll(REALM, member.getId(), RefreshTokenService.REASON_PASSWORD_CHANGED);
        // 管理员重置时发的临时密码站内信，改密后立即失效
        notifications.expireTempPasswords(member.getId());
        log.info("会员已修改密码 memberId={}", member.getId());
        return issue(member.getId(), false, client);
    }

    /**
     * 找回密码时发送邮箱验证码。只对已验证的会员邮箱实际发信；未注册或未验证邮箱同样执行滑块校验、冷却与频控，
     * 并返回相同的响应，避免被用来探测账号。
     */
    public MemberAuthDto.EmailCodeSent sendPasswordResetCode(MemberAuthDto.EmailCodeRequest request, ClientInfo client) {
        return emailCodes.sendIfEligible(EmailCodePurpose.RESET_PASSWORD, request.email(), request.captchaToken(),
                client.ip(), () -> Optional.ofNullable(findByVerifiedEmail(request.email())).map(Member::getId));
    }

    /**
     * 通过邮箱验证码重置密码（docs/spec/PHASE1_REQUIREMENTS.md 3.4）。
     *
     * <p>验证码核对与作废在 Redis 原子完成，避免并发提交复用同一验证码；与账号相关的密码校验（不能与登录名或原密码相同）
     * 放在核销验证码之后，避免未持有验证码的请求借错误信息探测账号或猜测原密码。
     * 成功后作废该会员在全部设备上的 refresh token、清理临时密码通知与登录失败锁定计数，不自动签发新令牌。
     */
    @Transactional
    public void resetPassword(MemberAuthDto.ResetPasswordRequest request, ClientInfo client) {
        String emailError = MemberProfileRules.checkEmail(request.email());
        if (emailError != null) {
            throw BizException.badRequest(emailError);
        }
        String passwordError = CredentialRules.checkPassword(request.newPassword(), null);
        if (passwordError != null) {
            throw BizException.badRequest(passwordError);
        }
        if (!EmailCodeRules.isWellFormed(request.emailCode())) {
            throw new BizException(ErrorCode.EMAIL_CODE_INVALID, "请输入邮箱收到的 " + EmailCodeRules.LENGTH + " 位验证码");
        }
        String normalizedEmail = EmailCodeRules.normalizeEmail(request.email());
        String emailHash = TokenHashes.sha256Hex(normalizedEmail);
        if (counter.increment(RESET_IP_RATE_PREFIX + client.ip(), RESET_SUBMIT_WINDOW) > MAX_RESET_SUBMIT_PER_IP) {
            log.info("找回密码提交过于频繁 ip={}", client.ip());
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "操作过于频繁，请稍后再试");
        }
        if (counter.increment(RESET_EMAIL_RATE_PREFIX + emailHash, RESET_SUBMIT_WINDOW) > MAX_RESET_SUBMIT_PER_EMAIL) {
            log.info("找回密码提交次数已达上限 email={} ip={}", LogMasks.email(normalizedEmail), client.ip());
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS, "操作过于频繁，请稍后再试");
        }

        emailCodes.verifyAndConsume(EmailCodePurpose.RESET_PASSWORD, normalizedEmail, request.emailCode());

        Member member = findByVerifiedEmail(normalizedEmail);
        if (member == null) {
            throw new BizException(ErrorCode.EMAIL_CODE_INVALID, "邮箱验证码已失效，请重新获取");
        }
        String usernameCheck = CredentialRules.checkPassword(request.newPassword(), member.getUsername());
        if (usernameCheck != null) {
            throw BizException.badRequest(usernameCheck + "，请重新获取验证码");
        }
        if (passwordEncoder.matches(request.newPassword(), member.getPasswordHash())) {
            throw BizException.badRequest("新密码不能与原密码相同，请重新获取验证码");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getPasswordHash, passwordEncoder.encode(request.newPassword()))
                .set(Member::getMustChangePassword, false)
                .set(Member::getTempPasswordExpiresAt, null)
                .set(Member::getUpdateTime, now)
                .eq(Member::getId, member.getId()));
        refreshTokenService.revokeAll(REALM, member.getId(), RefreshTokenService.REASON_PASSWORD_RESET);
        notifications.expireTempPasswords(member.getId());
        attemptGuard.reset(REALM, member.getUsername());
        attemptGuard.reset(REALM, normalizedEmail);
        log.info("会员已通过邮箱找回密码 memberId={} ip={}", member.getId(), client.ip());
    }

    /** 认证申请提交后直接登录（MemberApplicationService）。 */
    AuthTokens issue(long memberId, boolean mustChangePassword, ClientInfo client) {
        return new AuthTokens(jwtTokenService.issue(REALM, memberId),
                refreshTokenService.issue(REALM, memberId, client), mustChangePassword);
    }

    /** 「昵称 · 2016 届」 */
    public static String displayName(String nickname, Integer gradYear) {
        return gradYear == null ? nickname : nickname + " · " + gradYear + " 届";
    }

    private Member findByAccount(String account) {
        if (account.contains("@")) {
            return findByVerifiedEmail(account);
        }
        return memberMapper.selectOne(new LambdaQueryWrapper<Member>().eq(Member::getUsername, account));
    }

    /** 只有验证过的邮箱能登录和找回密码；验证过的邮箱唯一（email_verified_key 唯一索引）。 */
    private Member findByVerifiedEmail(String email) {
        return memberMapper.selectOne(new LambdaQueryWrapper<Member>()
                .eq(Member::getEmail, EmailCodeRules.normalizeEmail(email))
                .isNotNull(Member::getEmailVerifiedAt));
    }

    /** 最近登录时间；update_time 保持原值，它只反映资料被改的时间。 */
    private void markLogin(long memberId, LocalDateTime now) {
        memberMapper.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getLastLoginTime, now)
                .setSql("update_time = update_time")
                .eq(Member::getId, memberId));
    }

    private String dummyHash() {
        String hash = dummyHash;
        if (hash == null) {
            hash = passwordEncoder.encode(UUID.randomUUID().toString());
            dummyHash = hash;
        }
        return hash;
    }
}
