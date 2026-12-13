package org.sgaa.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 时钟与定时任务。
 *
 * <p>业务代码取“现在”一律用注入的 {@link Clock}（{@code LocalDateTime.now(clock)}），单元测试可换成固定时钟。
 * 服务器时区为 Asia/Shanghai（deploy/README.md），与库表 DATETIME 的约定一致。
 */
@Configuration
@EnableScheduling
public class TimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }
}
