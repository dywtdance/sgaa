package org.sgaa;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * SGAA 校友会网站一期后端入口。
 *
 * <p>单体应用、按业务分包：auth、wechat、member、article、photo、event、
 * interaction、moderation、notify、site、system，各模块的 Mapper 放在 {@code org.sgaa.<模块>.mapper}。
 * {@code @ConfigurationProperties} 记录类（如 common.file.StorageProperties）由 {@code @ConfigurationPropertiesScan} 注册。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan("org.sgaa.**.mapper")
public class SgaaApplication {

    public static void main(String[] args) {
        SpringApplication.run(SgaaApplication.class, args);
    }
}
