package org.sgaa.common.file;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 仅绑定非敏感设置。COS 凭据由 StorageConfiguration 直接读取进程环境。 */
@ConfigurationProperties(prefix = "sgaa.storage")
public record StorageProperties(String type, Local local, Cos cos) {

    public record Local(String rootDir, String publicUrlPrefix) {}

    public record Cos(String region, String bucket, String publicUrlPrefix) {}
}
