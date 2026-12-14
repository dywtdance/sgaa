package org.sgaa.config;

import org.sgaa.common.crypto.SecretCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import lombok.extern.slf4j.Slf4j;

/**
 * 数据库里密钥类配置的加解密（common.crypto.SecretCipher）。主密钥 {@code sgaa.secret-key} 来自环境变量 SGAA_SECRET_KEY：
 * 正式环境不配无法启动（application-prod.yml）；测试与本机开发可以不配，此时后台保存微信 AppSecret 等会提示先配置。
 */
@Slf4j
@Configuration
public class CryptoConfig {

    @Bean
    SecretCipher secretCipher(@Value("${sgaa.secret-key:}") String base64Key) {
        SecretCipher cipher = new SecretCipher(base64Key);
        if (!cipher.available()) {
            log.warn("没有配置 SGAA_SECRET_KEY：不能保存或读取微信 AppSecret 等加密配置");
        }
        return cipher;
    }
}
