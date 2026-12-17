package org.sgaa;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * SGAA 校友会网站一期后端入口。
 *
 * <p>单体应用、按业务分包：auth、wechat、member、article、photo、event、
 * interaction、moderation、notify、site、system，各模块的 Mapper 放在 {@code org.sgaa.<模块>.mapper}。
 * {@code @ConfigurationProperties} 记录类（如 common.file.StorageProperties）由 {@code @ConfigurationPropertiesScan} 注册。
 * 登录认证用自己的 JWT 过滤器（config.SecurityConfig），不用 Spring Boot 默认生成的内存账号，所以排除
 * {@link UserDetailsServiceAutoConfiguration}，启动日志里也就不会出现“Using generated security password”。
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
@MapperScan("org.sgaa.**.mapper")
public class SgaaApplication {

    public static void main(String[] args) {
        // 在 Flyway 或其他外部连接初始化前拒绝缺失的环境配置，避免误连或退回临时密钥。
        String profile = System.getenv("SPRING_PROFILES_ACTIVE");
        if (!"dev".equals(profile) && !"prod".equals(profile)) {
            throw new IllegalStateException("请设置 SPRING_PROFILES_ACTIVE 为 dev 或 prod");
        }
        requireSecrets("DB_PASSWORD", "REDIS_PASSWORD", "SGAA_JWT_SECRET", "SGAA_ADMIN_JWT_SECRET", "SGAA_SECRET_KEY");
        if ("prod".equals(profile)) {
            requireSecrets("MAIL_PASSWORD", "COS_SECRET_ID", "COS_SECRET_KEY");
        }
        SpringApplication.run(SgaaApplication.class, args);
    }

    private static void requireSecrets(String... names) {
        for (String name : names) {
            String value = System.getenv(name);
            if (value == null || value.isBlank()) {
                throw new IllegalStateException("未配置环境变量 " + name);
            }
        }
    }
}
