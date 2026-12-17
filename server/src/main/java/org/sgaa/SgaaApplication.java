package org.sgaa;

import java.util.Set;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.core.env.ConfigurableEnvironment;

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
        SpringApplication app = new SpringApplication(SgaaApplication.class);
        // 配置文件、命令行和环境变量已合并，尚未创建数据源或执行 Flyway。
        app.addInitializers(context -> validateEnvironment(context.getEnvironment()));
        app.run(args);
    }

    static void validateEnvironment(ConfigurableEnvironment environment) {
        String[] profiles = environment.getActiveProfiles();
        if (profiles.length != 1 || !Set.of("dev", "staging", "prod").contains(profiles[0])) {
            throw new IllegalStateException("请通过 SPRING_PROFILES_ACTIVE 或 --spring.profiles.active 选择唯一环境 dev、staging 或 prod");
        }
        requireSecrets(environment, "DB_PASSWORD", "REDIS_PASSWORD", "SGAA_JWT_SECRET", "SGAA_ADMIN_JWT_SECRET",
                "SGAA_SECRET_KEY");
        if ("prod".equals(profiles[0])) {
            requireSecrets(environment, "MAIL_PASSWORD", "COS_SECRET_ID", "COS_SECRET_KEY");
        }
    }

    private static void requireSecrets(ConfigurableEnvironment environment, String... names) {
        for (String name : names) {
            // 不允许在命令行传入的同名参数代替环境变量。
            Object value = environment.getSystemEnvironment().get(name);
            if (!(value instanceof String secret) || secret.isBlank()) {
                throw new IllegalStateException("未配置环境变量 " + name);
            }
        }
    }
}
