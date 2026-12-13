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
        SpringApplication.run(SgaaApplication.class, args);
    }
}
