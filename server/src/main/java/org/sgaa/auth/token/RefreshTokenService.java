package org.sgaa.auth.token;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.entity.RefreshToken;
import org.sgaa.auth.mapper.RefreshTokenMapper;
import org.sgaa.auth.rule.RefreshTokenRules;
import org.sgaa.common.web.ClientInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * refresh token 的签发、轮换与作废（表 refresh_token，前后台共用，按 subject_type 区分）。
 *
 * <p>处理规则见 {@link RefreshTokenRules}。作废原因写入 revoke_reason：
 * logout / reuse_detected / password_changed / disabled / role_changed / password_reset。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    public static final String REASON_LOGOUT = "logout";
    public static final String REASON_REUSE_DETECTED = "reuse_detected";
    public static final String REASON_PASSWORD_CHANGED = "password_changed";
    public static final String REASON_DISABLED = "disabled";
    public static final String REASON_PASSWORD_RESET = "password_reset";

    private final RefreshTokenMapper mapper;
    private final AuthProperties properties;
    private final Clock clock;

    /** 登录成功：开一条新的令牌链。返回令牌原文，由调用方写入 Cookie。 */
    public String issue(TokenRealm realm, long subjectId, ClientInfo client) {
        return insert(realm, subjectId, UUID.randomUUID().toString(), client, LocalDateTime.now(clock));
    }

    @Transactional
    public RefreshResult rotate(TokenRealm realm, String rawToken, ClientInfo client) {
        RefreshToken token = find(realm, rawToken);
        if (token == null) {
            return RefreshResult.invalid();
        }
        LocalDateTime now = LocalDateTime.now(clock);
        RefreshTokenRules.Decision decision = RefreshTokenRules.decide(
                token.getExpiresAt(), token.getUsedAt(), token.getRevokedAt(), now, properties.refreshReuseGrace());
        return switch (decision) {
            case REVOKED, EXPIRED -> {
                log.debug("refresh token 已失效 realm={} subjectId={} decision={}", realm.code(), token.getSubjectId(), decision);
                yield RefreshResult.invalid();
            }
            case REUSE_DETECTED -> {
                // AGENTS.md 3.3：旧令牌被重复使用时作废该账号的全部令牌，所有设备都要重新登录
                log.warn("refresh token 被重复使用，判定为盗用 realm={} subjectId={} familyId={} ip={}",
                        realm.code(), token.getSubjectId(), token.getFamilyId(), client.ip());
                revokeAll(realm, token.getSubjectId(), REASON_REUSE_DETECTED);
                yield RefreshResult.invalid();
            }
            case GRACE -> {
                log.debug("宽限期内的并发刷新 realm={} subjectId={}", realm.code(), token.getSubjectId());
                yield RefreshResult.accessOnly(token.getSubjectId());
            }
            case ROTATE -> rotate(realm, token, client, now);
        };
    }

    private RefreshResult rotate(TokenRealm realm, RefreshToken token, ClientInfo client, LocalDateTime now) {
        // 条件更新保证同一令牌只能被轮换一次：并发的另一个请求抢先轮换了，就按宽限期处理
        int updated = mapper.update(null, new LambdaUpdateWrapper<RefreshToken>()
                .set(RefreshToken::getUsedAt, now)
                .eq(RefreshToken::getId, token.getId())
                .isNull(RefreshToken::getUsedAt)
                .isNull(RefreshToken::getRevokedAt));
        if (updated == 0) {
            RefreshToken latest = mapper.selectById(token.getId());
            if (latest == null || latest.getRevokedAt() != null) {
                return RefreshResult.invalid();
            }
            return RefreshResult.accessOnly(token.getSubjectId());
        }
        String next = insert(realm, token.getSubjectId(), token.getFamilyId(), client, now);
        return RefreshResult.rotated(token.getSubjectId(), next);
    }

    /** 退出登录：作废这个令牌所在的整条令牌链。令牌无效时什么也不做。 */
    public void revokeByToken(TokenRealm realm, String rawToken, String reason) {
        RefreshToken token = find(realm, rawToken);
        if (token != null) {
            revokeFamily(token.getFamilyId(), reason, LocalDateTime.now(clock));
        }
    }

    /** 作废某个账号的全部令牌（改密、停用、重置密码），所有设备都要重新登录。 */
    public int revokeAll(TokenRealm realm, long subjectId, String reason) {
        int n = mapper.update(null, new LambdaUpdateWrapper<RefreshToken>()
                .set(RefreshToken::getRevokedAt, LocalDateTime.now(clock))
                .set(RefreshToken::getRevokeReason, reason)
                .eq(RefreshToken::getSubjectType, realm.code())
                .eq(RefreshToken::getSubjectId, subjectId)
                .isNull(RefreshToken::getRevokedAt));
        log.info("已作废账号的全部 refresh token realm={} subjectId={} reason={} count={}", realm.code(), subjectId, reason, n);
        return n;
    }

    private RefreshToken find(TokenRealm realm, String rawToken) {
        if (!TokenHashes.isWellFormed(rawToken)) {
            return null;
        }
        RefreshToken token = mapper.selectOne(new LambdaQueryWrapper<RefreshToken>()
                .eq(RefreshToken::getTokenHash, TokenHashes.sha256Hex(rawToken)));
        if (token == null) {
            log.debug("refresh token 不存在 realm={}", realm.code());
            return null;
        }
        if (!realm.code().equals(token.getSubjectType())) {
            log.info("refresh token 领域不符 expected={} actual={}", realm.code(), token.getSubjectType());
            return null;
        }
        return token;
    }

    private int revokeFamily(String familyId, String reason, LocalDateTime now) {
        return mapper.update(null, new LambdaUpdateWrapper<RefreshToken>()
                .set(RefreshToken::getRevokedAt, now)
                .set(RefreshToken::getRevokeReason, reason)
                .eq(RefreshToken::getFamilyId, familyId)
                .isNull(RefreshToken::getRevokedAt));
    }

    private String insert(TokenRealm realm, long subjectId, String familyId, ClientInfo client, LocalDateTime now) {
        String raw = TokenHashes.newRefreshToken();
        RefreshToken token = new RefreshToken();
        token.setSubjectType(realm.code());
        token.setSubjectId(subjectId);
        token.setTokenHash(TokenHashes.sha256Hex(raw));
        token.setFamilyId(familyId);
        token.setExpiresAt(now.plus(properties.realm(realm).refreshTokenTtl()));
        token.setIp(client.ip());
        token.setUserAgent(client.userAgent());
        mapper.insert(token);
        return raw;
    }
}
