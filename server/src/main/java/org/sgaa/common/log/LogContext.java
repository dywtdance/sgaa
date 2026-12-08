package org.sgaa.common.log;

import org.slf4j.MDC;

/**
 * 日志上下文（MDC）。每行日志都会带上请求追踪号和当前用户，日志格式见 application.yml 的 logging.pattern。
 *
 * <ul>
 *   <li>{@link #TRACE_ID}：由 {@link RequestLogFilter} 在请求开始时写入，同时通过响应头 X-Trace-Id 返回前端，
 *       用户报错时凭它在日志里找到这次请求的全部记录。</li>
 *   <li>{@link #USER}：由认证过滤器在识别出身份后写入（M1 实现），格式 {@code member:12} 或 {@code admin:3}。</li>
 * </ul>
 */
public final class LogContext {

    public static final String TRACE_ID = "traceId";
    public static final String USER = "user";

    private LogContext() {
    }

    public static void putTraceId(String traceId) {
        MDC.put(TRACE_ID, traceId);
    }

    public static String traceId() {
        return MDC.get(TRACE_ID);
    }

    /** @param type {@code member} 或 {@code admin} */
    public static void putUser(String type, Long id) {
        if (type != null && id != null) {
            MDC.put(USER, type + ":" + id);
        }
    }

    public static void clear() {
        MDC.remove(TRACE_ID);
        MDC.remove(USER);
    }
}
