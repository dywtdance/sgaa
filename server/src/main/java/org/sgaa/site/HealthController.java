package org.sgaa.site;

import java.util.Map;

import org.sgaa.common.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查，供 Nginx、部署脚本和前端联调确认后端已启动。
 * 完整路径为 {@code /api/health}（context-path 为 /api）。
 */
@RestController
public class HealthController {

    private final String profile;

    public HealthController(@Value("${spring.profiles.active:default}") String profile) {
        this.profile = profile;
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, String>> health() {
        return ApiResponse.ok(Map.of("status", "UP", "profile", profile));
    }
}
