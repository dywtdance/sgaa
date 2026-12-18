package org.sgaa.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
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

    @Test
    void accessDeniedCodeSaysWhatTheCallerShouldDoNext() {
        assertEquals(ErrorCode.UNAUTHORIZED, GlobalExceptionHandler.deniedCode(null));
        assertEquals(ErrorCode.UNAUTHORIZED, GlobalExceptionHandler.deniedCode(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"))));
        assertEquals(ErrorCode.MEMBER_NOT_APPROVED, GlobalExceptionHandler.deniedCode(member("pending")));
        assertEquals(ErrorCode.MEMBER_NOT_APPROVED, GlobalExceptionHandler.deniedCode(member("rejected")));
        assertEquals(ErrorCode.ACCOUNT_DISABLED, GlobalExceptionHandler.deniedCode(member("disabled")));
        assertEquals(ErrorCode.FORBIDDEN, GlobalExceptionHandler.deniedCode(member("approved")));
        AdminPrincipal admin = new AdminPrincipal(3L, "editor", "编辑", false, Set.of("article:view"));
        assertEquals(ErrorCode.FORBIDDEN, GlobalExceptionHandler.deniedCode(
                new UsernamePasswordAuthenticationToken(admin, null, List.of())));
    }

    private static UsernamePasswordAuthenticationToken member(String status) {
        return new UsernamePasswordAuthenticationToken(new MemberPrincipal(12L, status, false), null, List.of());
    }
}
