package org.sgaa.common.file;

import java.net.URI;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.http.HttpProtocol;
import com.qcloud.cos.region.Region;

@Configuration(proxyBeanMethods = false)
class StorageConfiguration {

    @Bean
    FileStorage fileStorage(StorageProperties properties, ConfigurableEnvironment env) {
        if ("local".equals(properties.type()) && !env.matchesProfiles("prod")) {
            return new LocalFileStorage(properties);
        }
        if (!"cos".equals(properties.type())) {
            throw new IllegalStateException("SGAA_STORAGE_TYPE 仅支持 local 或 cos，prod 必须使用 cos");
        }

        var cos = properties.cos();
        if (cos == null || cos.region() == null || !cos.region().matches("[a-z]+(-[a-z0-9]+)+")) {
            throw new IllegalStateException("请配置有效的 COS_REGION");
        }
        if (cos.bucket() == null || !cos.bucket().matches("[a-z0-9][a-z0-9-]*-[0-9]+")) {
            throw new IllegalStateException("请配置包含 APPID 的 COS_BUCKET");
        }
        checkPrefix(cos.publicUrlPrefix());
        var credentials = new BasicCOSCredentials(secret(env, "COS_SECRET_ID"), secret(env, "COS_SECRET_KEY"));
        var config = new ClientConfig(new Region(cos.region()));
        config.setHttpProtocol(HttpProtocol.https);
        config.setConnectionTimeout(5000);
        config.setSocketTimeout(15000);
        config.setMaxErrorRetry(1);
        return new CosFileStorage(cos, new COSClient(credentials, config));
    }

    private static String secret(ConfigurableEnvironment env, String key) {
        if (env.getSystemEnvironment().get(key) instanceof String secret && !secret.isBlank()) {
            return secret;
        }
        throw new IllegalStateException("未配置环境变量 " + key);
    }

    private static void checkPrefix(String prefix) {
        if (prefix != null) {
            try {
                var uri = URI.create(prefix);
                if ("https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                        && uri.getQuery() == null && uri.getFragment() == null) {
                    return;
                }
            } catch (IllegalArgumentException ignored) {
                // 不回显可能包含敏感信息的错误地址。
            }
        }
        throw new IllegalStateException("请配置有效的 COS_PUBLIC_URL_PREFIX（HTTPS 地址，不含凭据、查询串或片段）");
    }
}
