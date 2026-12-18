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
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /articles/**} 在 {@link SecurityConfig#MEMBER_PUBLIC} 里整段对游客开放，写操作的门槛全靠方法上的注解。
 * 这里守住 AGENTS.md 3.2：除了记一次阅读（{@code POST /articles/{id}/view}），每个非 GET 接口都必须写
 * {@code @PreAuthorize("hasAuthority('MEMBER_APPROVED')")}，游客与未认证会员一律被拒。
 */
class ArticleEndpointSecurityTest {

    private static final List<String> OPEN_WRITES = List.of("/articles/{id}/view");

    @Test
    void everyArticleWriteEndpointRequiresAnApprovedMember() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> missing = new ArrayList<>();
        int checked = 0;
        for (BeanDefinition definition : scanner.findCandidateComponents("org.sgaa")) {
            Class<?> controller = Class.forName(definition.getBeanClassName());
            if (controller.isMemberClass()) {
                continue;
            }
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null || isReadOnly(mapping)) {
                    continue;
                }
                for (String prefix : paths(AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class))) {
                    for (String path : paths(mapping)) {
                        String full = prefix + path;
                        if (!full.equals("/articles") && !full.startsWith("/articles/") || OPEN_WRITES.contains(full)) {
                            continue;
                        }
                        checked++;
                        PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
                        if (rule == null || !rule.value().contains("'MEMBER_APPROVED'")) {
                            missing.add(controller.getSimpleName() + "#" + method.getName() + " " + full);
                        }
                    }
                }
            }
        }
        assertTrue(checked >= 5, "没有扫描到文章的写接口，检查扫描路径");
        assertTrue(missing.isEmpty(), "以下文章写接口没有要求 MEMBER_APPROVED：" + missing);
    }

    private static boolean isReadOnly(RequestMapping mapping) {
        RequestMethod[] methods = mapping.method();
        if (methods.length == 0) {
            return false; // 不限方法的映射同样会接住 POST
        }
        for (RequestMethod method : methods) {
            if (method != RequestMethod.GET && method != RequestMethod.HEAD) {
                return false;
            }
        }
        return true;
    }

    private static String[] paths(RequestMapping mapping) {
        return mapping == null || mapping.path().length == 0 ? new String[] {""} : mapping.path();
    }
}
