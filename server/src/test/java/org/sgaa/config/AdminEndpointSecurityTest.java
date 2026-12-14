package org.sgaa.config;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 守住 AGENTS.md 3.2 的约定：后台接口（/admin/**；登录相关的 /admin/auth/** 与当前账号自己数据的 /admin/me/** 除外）
 * 每一个都要写 {@code @PreAuthorize("hasAuthority('<权限编码>')")}。只登录、不校验权限的后台接口会让任何后台账号都能调用。
 */
class AdminEndpointSecurityTest {

    @Test
    void everyAdminEndpointDeclaresAPermission() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> missing = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents("org.sgaa")) {
            Class<?> controller = Class.forName(definition.getBeanClassName());
            if (controller.isMemberClass()) {
                continue; // 测试里的模拟控制器
            }
            String[] prefixes = classPaths(controller);
            boolean classSecured = AnnotatedElementUtils.hasAnnotation(controller, PreAuthorize.class);
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                for (String prefix : prefixes) {
                    for (String path : mapping.path().length == 0 ? new String[] {""} : mapping.path()) {
                        String full = prefix + path;
                        if (full.startsWith("/admin/") && !full.startsWith("/admin/auth/") && !full.startsWith("/admin/me/")) {
                            if (!classSecured && !AnnotatedElementUtils.hasAnnotation(method, PreAuthorize.class)) {
                                missing.add(controller.getSimpleName() + "#" + method.getName() + " " + full);
                            }
                        }
                    }
                }
            }
        }
        assertTrue(missing.isEmpty(), "以下后台接口缺少 @PreAuthorize：" + missing);
    }

    private static String[] classPaths(Class<?> controller) {
        RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        return mapping == null || mapping.path().length == 0 ? new String[] {""} : mapping.path();
    }
}
