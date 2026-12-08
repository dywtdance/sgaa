package org.sgaa.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/events/1/registrations");

    @Test
    void bizExceptionMapsToHttpStatusAndBody() {
        ResponseEntity<ApiResponse<Void>> r = handler.handleBiz(new BizException(ErrorCode.EVENT_CAPACITY_EXCEEDED), request);
        assertEquals(409, r.getStatusCode().value());
        assertEquals(40901, r.getBody().code());
        assertEquals("剩余名额不足", r.getBody().message());
    }

    @Test
    void forbiddenIsLoggedAndReturned() {
        ResponseEntity<ApiResponse<Void>> r = handler.handleBiz(new BizException(ErrorCode.MEMBER_NOT_APPROVED), request);
        assertEquals(403, r.getStatusCode().value());
        assertEquals("请先完成校友认证", r.getBody().message());
    }

    @Test
    void unexpectedExceptionHidesInternalMessage() {
        ResponseEntity<ApiResponse<Void>> r = handler.handleUnexpected(
                new IllegalStateException("SELECT * FROM member WHERE ..."), request);
        assertEquals(500, r.getStatusCode().value());
        assertEquals("服务器开小差了，请稍后再试", r.getBody().message());
    }
}
