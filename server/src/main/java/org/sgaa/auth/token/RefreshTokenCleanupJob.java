package org.sgaa.auth.token;

import java.time.Clock;
import java.time.LocalDateTime;

import org.sgaa.auth.entity.RefreshToken;
import org.sgaa.auth.mapper.RefreshTokenMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 每天凌晨清理过期或作废超过 7 天的 refresh token。保留 7 天是为了排查“被判定盗用”之类的问题。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenCleanupJob {

    static final int KEEP_DAYS = 7;

    private final RefreshTokenMapper mapper;
    private final Clock clock;

    @Scheduled(cron = "0 23 3 * * *")
    public void cleanup() {
        LocalDateTime before = LocalDateTime.now(clock).minusDays(KEEP_DAYS);
        int n = mapper.delete(new LambdaQueryWrapper<RefreshToken>()
                .lt(RefreshToken::getExpiresAt, before)
                .or()
                .lt(RefreshToken::getRevokedAt, before));
        log.info("已清理 refresh token {} 条（过期或作废超过 {} 天）", n, KEEP_DAYS);
    }
}
