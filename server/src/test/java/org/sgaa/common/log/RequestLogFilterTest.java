package org.sgaa.common.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.ServletException;

class RequestLogFilterTest {

    private final RequestLogFilter filter = new RequestLogFilter(1000);

    @Test
    void generatesTraceIdVisibleDuringRequestAndInResponseHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/articles");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> seen.set(MDC.get(LogContext.TRACE_ID)));

        String header = response.getHeader(RequestLogFilter.TRACE_ID_HEADER);
        assertEquals(32, header.length());
        assertEquals(header, seen.get(), "请求处理期间日志能拿到同一个追踪号");
        assertNull(MDC.get(LogContext.TRACE_ID), "请求结束后清理，线程复用时不串号");
    }

    @Test
    void reusesValidRequestIdFromNginx() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.addHeader(RequestLogFilter.REQUEST_ID_HEADER, "0f8fad5bd9cb469fa16570867728950e");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertEquals("0f8fad5bd9cb469fa16570867728950e", response.getHeader(RequestLogFilter.TRACE_ID_HEADER));
    }

    @Test
    void rejectsMalformedRequestId() {
        String injected = RequestLogFilter.resolveTraceId("abc\nFAKE LOG LINE");
        assertNotEquals("abc\nFAKE LOG LINE", injected, "不接受带换行的请求号，防止伪造日志行");
        assertTrue(injected.matches("[0-9a-f]{32}"));
        assertTrue(RequestLogFilter.resolveTraceId("short").matches("[0-9a-f]{32}"));
        assertTrue(RequestLogFilter.resolveTraceId(null).matches("[0-9a-f]{32}"));
    }

    @Test
    void clearsContextEvenWhenRequestFails() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/boom");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(ServletException.class, () -> filter.doFilter(request, response, (req, res) -> {
            LogContext.putUser("member", 12L);
            throw new ServletException("boom");
        }));
        assertNull(MDC.get(LogContext.TRACE_ID));
        assertNull(MDC.get(LogContext.USER));
    }
}
