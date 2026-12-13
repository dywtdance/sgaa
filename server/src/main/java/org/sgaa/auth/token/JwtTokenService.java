package org.sgaa.auth.token;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * access JWT 的签发与校验（HS256）。
 *
 * <ul>
 *   <li>前台与后台各用一把密钥（{@code SGAA_JWT_SECRET}、{@code SGAA_ADMIN_JWT_SECRET}），至少 32 字节，且不能相同；</li>
 *   <li>声明：iss 固定为 sgaa，aud 为 member 或 admin，sub 为 member.id 或 sys_user.id；</li>
 *   <li>令牌里不放权限和个人信息。权限每次请求按账号现查（后台改了角色立即生效），见 auth.security.JwtAuthFilter。</li>
 * </ul>
 * 开发环境没配密钥时临时生成随机密钥并告警：重启后已发出的 access token 失效，前端会自动用 refresh token 换新的，
 * 用户无感。正式环境（prod）没配密钥直接启动失败。
 */
@Slf4j
@Component
public class JwtTokenService {

    static final String ISSUER = "sgaa";
    static final int MIN_SECRET_BYTES = 32;
    private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

    private final Map<TokenRealm, JwtEncoder> encoders = new EnumMap<>(TokenRealm.class);
    private final Map<TokenRealm, JwtDecoder> decoders = new EnumMap<>(TokenRealm.class);
    private final Duration ttl;
    private final Clock clock;

    @Autowired
    public JwtTokenService(AuthProperties properties, Clock clock, Environment environment) {
        this(properties, clock, !environment.matchesProfiles("prod"));
    }

    /** @param allowRandomSecret 未配置密钥时是否临时生成随机密钥（正式环境为 false）；测试也用这个构造器 */
    public JwtTokenService(AuthProperties properties, Clock clock, boolean allowRandomSecret) {
        this.ttl = properties.accessTokenTtl();
        this.clock = clock;
        byte[] member = secret(TokenRealm.MEMBER, properties.member().jwtSecret(), "SGAA_JWT_SECRET", allowRandomSecret);
        byte[] admin = secret(TokenRealm.ADMIN, properties.admin().jwtSecret(), "SGAA_ADMIN_JWT_SECRET", allowRandomSecret);
        if (Arrays.equals(member, admin)) {
            throw new IllegalStateException("SGAA_JWT_SECRET 与 SGAA_ADMIN_JWT_SECRET 不能相同：前台令牌不能用于后台");
        }
        init(TokenRealm.MEMBER, member);
        init(TokenRealm.ADMIN, admin);
    }

    public IssuedToken issue(TokenRealm realm, long subjectId) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .audience(List.of(realm.code()))
                .subject(Long.toString(subjectId))
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String value = encoders.get(realm).encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(value, ttl.toSeconds());
    }

    /**
     * 校验签名、类型、签发方、受众和有效期，返回账号 id。任何一项不通过都返回空：
     * 过期是常态（前端会自动刷新），只记 DEBUG。
     */
    public Optional<Long> verify(TokenRealm realm, String token) {
        try {
            Jwt jwt = decoders.get(realm).decode(token);
            return Optional.of(Long.valueOf(jwt.getSubject()));
        } catch (JwtException | NumberFormatException e) {
            log.debug("access token 无效 realm={}：{}", realm.code(), e.getMessage());
            return Optional.empty();
        }
    }

    private void init(TokenRealm realm, byte[] secret) {
        SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
        encoders.put(realm, NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build());
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTimestampValidator timestamp = new JwtTimestampValidator(CLOCK_SKEW);
        timestamp.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtTypeValidator.jwt(),
                timestamp,
                new JwtIssuerValidator(ISSUER),
                new JwtAudienceValidator(realm.code())));
        decoders.put(realm, decoder);
    }

    private static byte[] secret(TokenRealm realm, String configured, String envName, boolean allowRandom) {
        if (configured == null || configured.isBlank()) {
            if (!allowRandom) {
                throw new IllegalStateException("未配置 " + envName);
            }
            log.warn("未配置 {}，{} 令牌临时使用随机密钥：重启后需重新换取 access token。部署到服务器前请配置", envName, realm.code());
            byte[] random = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(random);
            return random;
        }
        byte[] bytes = configured.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(envName + " 至少 " + MIN_SECRET_BYTES + " 字节，可用 openssl rand -base64 48 生成");
        }
        return bytes;
    }
}
