package org.sgaa;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.web.RefreshCookies;
import org.sgaa.support.TestAuth;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

class SgaaApplicationTest {

    private final Map<String, Object> variables = new HashMap<>();

    SgaaApplicationTest() {
        for (String name : new String[] {"DB_PASSWORD", "REDIS_PASSWORD", "SGAA_JWT_SECRET", "SGAA_ADMIN_JWT_SECRET",
                "SGAA_SECRET_KEY", "MAIL_PASSWORD", "COS_SECRET_ID", "COS_SECRET_KEY"}) {
            variables.put(name, UUID.randomUUID().toString());
        }
    }

    private void validate(String... args) {
        var env = new StandardEnvironment() {
            @Override
            public Map<String, Object> getSystemEnvironment() {
                return variables;
            }
        };
        var sources = env.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        String name = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;
        sources.replace(name, new SystemEnvironmentPropertySource(name, variables));
        sources.addFirst(new SimpleCommandLinePropertySource(args));
        SgaaApplication.validateEnvironment(env);
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "staging", "prod"})
    void cookiesAreSecureByDefaultAndSqlParametersAreNotLogged(String profile) throws IOException {
        var env = new MockEnvironment();
        var loader = new YamlPropertySourceLoader();
        for (String file : new String[] {"application-" + profile + ".yml", "application.yml"}) {
            loader.load(file, new ClassPathResource(file)).forEach(env.getPropertySources()::addLast);
        }
        assertEquals("info", env.getProperty("logging.level.org.sgaa"));
        assertCookieFlags(env, true);
        env.setProperty("SGAA_COOKIE_SECURE", "false");
        assertCookieFlags(env, "prod".equals(profile));
    }

    private static void assertCookieFlags(MockEnvironment env, boolean secure) {
        var config = TestAuth.properties();
        var cookies = new RefreshCookies(new AuthProperties(config.accessTokenTtl(), config.refreshReuseGrace(),
                env.getRequiredProperty("sgaa.auth.cookie-secure", Boolean.class),
                config.cookieSameSite(), config.member(), config.admin()));
        for (TokenRealm realm : TokenRealm.values()) {
            assertEquals(secure, cookies.issue(realm, "demo").isSecure());
            assertEquals(secure, cookies.expire(realm).isSecure());
        }
    }

    @Test
    void rejectsMissingUnknownAndMixedProfiles() {
        assertThrows(IllegalStateException.class, () -> validate());
        assertThrows(IllegalStateException.class, () -> validate("--spring.profiles.active=other"));
        assertThrows(IllegalStateException.class, () -> validate("--spring.profiles.active=dev,prod"));
    }

    @Test
    void commandLineSelectsTheEffectiveProfile() {
        variables.remove("MAIL_PASSWORD");
        assertDoesNotThrow(() -> validate("--spring.profiles.active=dev"));
        variables.put("SPRING_PROFILES_ACTIVE", "prod");
        assertThrows(IllegalStateException.class, () -> validate());
        assertDoesNotThrow(() -> validate("--spring.profiles.active=staging"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"MAIL_PASSWORD", "COS_SECRET_ID", "COS_SECRET_KEY"})
    void prodRequiresEachSecretEvenWhenTheEnvironmentSaysDev(String name) {
        variables.put("SPRING_PROFILES_ACTIVE", "dev");
        variables.put(name, "   ");
        var error = assertThrows(IllegalStateException.class,
                () -> validate("--spring.profiles.active=prod", "--" + name + "=ignored"));
        assertTrue(error.getMessage().contains(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "staging", "prod"})
    void requiresSharedSecretsForEveryProfile(String profile) {
        variables.put("SPRING_PROFILES_ACTIVE", profile);
        assertDoesNotThrow(() -> validate());
        variables.remove("DB_PASSWORD");
        assertThrows(IllegalStateException.class, () -> validate());
    }
}
