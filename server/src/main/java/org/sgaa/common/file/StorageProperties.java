package org.sgaa.common.file;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 文件存储配置，对应 application-*.yml 的 {@code sgaa.storage}。
 *
 * @param type  {@code local}（开发期）或 {@code cos}（正式环境）
 * @param local 本地存储：根目录与访问前缀
 * @param cos   腾讯云 COS（M5 实现）；密钥只从环境变量读取
 */
@ConfigurationProperties(prefix = "sgaa.storage")
public record StorageProperties(String type, Local local, Cos cos) {

    public record Local(String rootDir, String publicUrlPrefix) {
    }

    public record Cos(String region, String bucket, String secretId, String secretKey, String publicUrlPrefix) {

        /** 不在 toString 里输出密钥。 */
        @Override
        public String toString() {
            return "Cos[region=" + region + ", bucket=" + bucket + ", publicUrlPrefix=" + publicUrlPrefix + "]";
        }
    }
}
