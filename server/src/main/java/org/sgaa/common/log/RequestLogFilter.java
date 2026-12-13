package org.sgaa.common.log;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 请求日志：为每个请求分配追踪号，结束时记一行访问日志。
 *
 * <ul>
 *   <li>追踪号优先用 Nginx 传来的 X-Request-Id（deploy/nginx/sgaa.conf），这样 Nginx 日志和后端日志能对上；
 *       没有或格式不对时自己生成。通过响应头 X-Trace-Id 返回前端。</li>
 *   <li>访问日志写到独立的 {@code sgaa.access} 日志器：方法、路径（不含查询参数，避免记下微信 code 等）、
 *       状态码、耗时、客户端 IP。不记请求体和响应体。</li>
 *   <li>超过 {@code sgaa.log.slow-request-ms}（默认 1000 毫秒）的请求按 WARN 记录；健康检查按 DEBUG 记录，避免刷屏。</li>
 * </ul>
 * 排在 Spring 的 ForwardedHeaderFilter（{@code HIGHEST_PRECEDENCE}，按 X-Forwarded-For 还原客户端 IP）之后、
 * 其他过滤器（含 Spring Security）之前：访问日志里的 IP 是真实客户端 IP，后面的认证、异常处理产生的日志都能带上追踪号。
 */
@Component
@Order(RequestLogFilter.ORDER)
public class RequestLogFilter extends OncePerRequestFilter {

    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    private static final Logger ACCESS = LoggerFactory.getLogger("sgaa.access");
    private static final Pattern VALID_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    private final long slowRequestMs;

    public RequestLogFilter(@Value("${sgaa.log.slow-request-ms:1000}") long slowRequestMs) {
        this.slowRequestMs = slowRequestMs;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String traceId = resolveTraceId(request.getHeader(REQUEST_ID_HEADER));
        LogContext.putTraceId(traceId);
        response.setHeader(TRACE_ID_HEADER, traceId);
        long start = System.nanoTime();
        boolean failed = false;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            // 一直抛到这里的异常由 Servlet 容器返回 500，此时 response 里的状态码还没改，按 500 记
            failed = true;
            throw e;
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000;
            logAccess(request, failed ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : response.getStatus(), ms);
            LogContext.clear();
        }
    }

    static String resolveTraceId(String incoming) {
        if (incoming != null && VALID_ID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    private void logAccess(HttpServletRequest request, int status, long ms) {
        String method = request.getMethod();
        String uri = request.getRequestURI();
        String ip = request.getRemoteAddr();
        if (ms >= slowRequestMs) {
            ACCESS.warn("慢请求 {} {} -> {} {}ms ip={}", method, uri, status, ms, ip);
        } else if (uri.endsWith("/health")) {
            ACCESS.debug("{} {} -> {} {}ms ip={}", method, uri, status, ms, ip);
        } else {
            ACCESS.info("{} {} -> {} {}ms ip={}", method, uri, status, ms, ip);
        }
    }
}
