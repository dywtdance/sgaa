package org.sgaa.notify.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 每小时把过期（72 小时）的临时密码通知正文改写为「已失效」，数据库里不长期留着临时密码明文。
 * 两次运行之间过期的，读取时已经按「已失效」显示（NotificationInboxService）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TempPasswordNoticeJob {

    private final NotificationService notifications;
    private final Clock clock;

    @Scheduled(cron = "0 7 * * * *")
    public void expireOverdue() {
        int n = notifications.expireOverdueTempPasswords(LocalDateTime.now(clock));
        if (n > 0) {
            log.info("临时密码通知已失效 {} 条（超过有效期）", n);
        }
    }
}
