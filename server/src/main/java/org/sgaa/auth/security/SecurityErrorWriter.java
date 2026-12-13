package org.sgaa.auth.security;

import java.io.IOException;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.ErrorCode;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 在 Spring Security 过滤器里直接写出错误响应，格式与控制器一致（{@link ApiResponse}），前端统一处理。
 *
 * <ul>
 *   <li>未登录访问需要登录的接口：401，前端收到后先尝试刷新令牌；</li>
 *   <li>按路径规则判定无权访问：403。方法上 {@code @PreAuthorize} 的拒绝由 GlobalExceptionHandler 处理。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SecurityErrorWriter implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        log.debug("未登录 {} {}", request.getMethod(), request.getRequestURI());
        write(response, ErrorCode.UNAUTHORIZED, null);
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        log.info("权限不足 {} {}", request.getMethod(), request.getRequestURI());
        write(response, ErrorCode.FORBIDDEN, null);
    }

    public void write(HttpServletResponse response, ErrorCode code, String message) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(code.httpStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(jsonMapper.writeValueAsString(ApiResponse.fail(code, message)));
    }
}
