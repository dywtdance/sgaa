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
 * 守住第 09 步两条安全与边界约定：
 * 1. {@code /guestbook/**} 在 {@link SecurityConfig#MEMBER_PUBLIC} 里对游客开放浏览，所有非 GET 写接口都必须写
 *    {@code @PreAuthorize("hasAuthority('MEMBER_APPROVED')")}；
 * 2. 照片墙保持纯展示（AGENTS.md 3.2、docs/plan/09-moderation.md），不得出现照片评论接口。
 */
class GuestbookEndpointSecurityTest {

    @Test
    void everyGuestbookWriteEndpointRequiresApprovedMemberAndPhotosHaveNoCommentEndpoint() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> missingAuth = new ArrayList<>();
        List<String> photoCommentEndpoints = new ArrayList<>();
        int checkedWrites = 0;

        for (BeanDefinition definition : scanner.findCandidateComponents("org.sgaa")) {
            Class<?> controller = Class.forName(definition.getBeanClassName());
            if (controller.isMemberClass()) {
                continue;
            }
            String[] prefixes = paths(AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class));
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                for (String prefix : prefixes) {
                    for (String path : paths(mapping)) {
                        String full = prefix + path;
                        if (full.contains("/photos") && full.contains("comment")) {
                            photoCommentEndpoints.add(controller.getSimpleName() + "#" + method.getName() + " " + full);
                        }
                        if (!full.equals("/guestbook") && !full.startsWith("/guestbook/")) {
                            continue;
                        }
                        if (isReadOnly(mapping)) {
                            continue;
                        }
                        checkedWrites++;
                        PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
                        if (rule == null || !rule.value().contains("'MEMBER_APPROVED'")) {
                            missingAuth.add(controller.getSimpleName() + "#" + method.getName() + " " + full);
                        }
                    }
                }
            }
        }
        assertTrue(checkedWrites >= 2, "没有扫描到留言板的写接口，检查扫描路径");
        assertTrue(missingAuth.isEmpty(), "以下留言板写接口没有要求 MEMBER_APPROVED：" + missingAuth);
        assertTrue(photoCommentEndpoints.isEmpty(), "照片墙不得开放评论接口：" + photoCommentEndpoints);
    }

    private static boolean isReadOnly(RequestMapping mapping) {
        RequestMethod[] methods = mapping.method();
        if (methods.length == 0) {
            return false;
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
