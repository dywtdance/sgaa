package org.sgaa.common.file;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

class StorageConfigurationTest {

    private final Map<String, Object> secrets = new HashMap<>();
    private final MockEnvironment env = new MockEnvironment() {
        @Override public Map<String, Object> getSystemEnvironment() {
            return secrets;
        }
    };

    private FileStorage start(String profile) throws IOException {
        env.setActiveProfiles(profile);
        var loader = new YamlPropertySourceLoader();
        for (String file : new String[]{"application-" + profile + ".yml", "application.yml"}) {
            loader.load(file, new ClassPathResource(file)).forEach(env.getPropertySources()::addLast);
        }
        var props = Binder.get(env).bind("sgaa.storage", StorageProperties.class).get();
        return new StorageConfiguration().fileStorage(props, env);
    }

    private void configureTestBucket() {
        env.setProperty("COS_REGION", "ap-guangzhou");
        env.setProperty("COS_BUCKET", "demo-123456");
        env.setProperty("COS_PUBLIC_URL_PREFIX", "https://images.example.org/");
        secrets.put("COS_SECRET_ID", UUID.randomUUID().toString());
        secrets.put("COS_SECRET_KEY", UUID.randomUUID().toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "staging"})
    void defaultsToNginxBeforeSwitch(String profile) throws IOException {
        assertEquals("/uploads/photo/demo.jpg", start(profile).publicUrl("photo/demo.jpg"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "staging", "prod"})
    void initializesSdkWithoutConnectingToAnyBucket(String profile) throws Exception {
        configureTestBucket();
        if (!profile.equals("prod")) {
            env.setProperty("SGAA_STORAGE_TYPE", "cos");
        }
        try (var cos = assertInstanceOf(CosFileStorage.class, start(profile))) {
            assertEquals("https://images.example.org/photo/demo.jpg", cos.publicUrl("photo/demo.jpg"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"COS_SECRET_ID", "COS_SECRET_KEY", "COS_REGION", "COS_BUCKET", "COS_PUBLIC_URL_PREFIX"})
    void rejectsMissingCosSettingWithoutFallingBack(String name) {
        configureTestBucket();
        env.setProperty("SGAA_STORAGE_TYPE", "cos");
        env.setProperty(name, " ");
        if (secrets.remove(name) != null) {
            env.setProperty(name, "not-a-process-variable");
        }
        var error = assertThrows(IllegalStateException.class, () -> start("staging"));
        assertTrue(error.getMessage().contains(name));
    }

    @Test
    void prodCannotBeSwitchedToLocal() {
        env.setProperty("sgaa.storage.type", "local");
        assertThrows(IllegalStateException.class, () -> start("prod"));
    }

    @Test
    void rejectsUnsafePublicUrl() {
        configureTestBucket();
        env.setProperty("COS_PUBLIC_URL_PREFIX", "javascript:alert(1)");
        assertThrows(IllegalStateException.class, () -> start("prod"));
    }
}
