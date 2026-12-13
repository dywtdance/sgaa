package org.sgaa.auth.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.sgaa.auth.TokenRealm;
import org.sgaa.common.BizException;
import org.sgaa.support.TestAuth;
import org.springframework.mock.web.MockHttpServletRequest;

import jakarta.servlet.http.Cookie;

class RefreshCookiesTest {

    private final RefreshCookies cookies = new RefreshCookies(TestAuth.properties());

    @Test
    void adminCookieIsHttpOnlyStrictAndScopedToAdminAuth() {
        String header = cookies.issue(TokenRealm.ADMIN, "token-value").toString();
        assertTrue(header.startsWith("sgaa_admin_rt=token-value"), header);
        assertTrue(header.contains("Path=/api/admin/auth"), header);
        assertTrue(header.contains("HttpOnly"), header);
        assertTrue(header.contains("SameSite=Strict"), header);
        assertTrue(header.contains("Max-Age=604800"), header);
        assertFalse(header.contains("Secure"), "测试配置关闭了 Secure");
    }

    @Test
    void memberCookieUsesItsOwnNameAndPath() {
        String header = cookies.issue(TokenRealm.MEMBER, "v").toString();
        assertTrue(header.startsWith("sgaa_rt=v"), header);
        assertTrue(header.contains("Path=/api/auth"), header);
        assertTrue(header.contains("Max-Age=2592000"), header);
    }

    @Test
    void expireClearsTheSameCookie() {
        String header = cookies.expire(TokenRealm.ADMIN).toString();
        assertTrue(header.startsWith("sgaa_admin_rt=;"), header);
        assertTrue(header.contains("Max-Age=0"), header);
        assertTrue(header.contains("Path=/api/admin/auth"), header);
    }

    @Test
    void readsOnlyTheRealmsCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("sgaa_rt", "member-token"), new Cookie("other", "x"));
        assertEquals("member-token", cookies.read(request, TokenRealm.MEMBER));
        assertNull(cookies.read(request, TokenRealm.ADMIN));
        assertNull(cookies.read(new MockHttpServletRequest(), TokenRealm.ADMIN));
    }

    @Test
    void sameOriginGuardNeedsAjaxHeaderAndSameSiteFetch() {
        MockHttpServletRequest ok = new MockHttpServletRequest("POST", "/api/admin/auth/refresh");
        ok.addHeader("X-Requested-With", "XMLHttpRequest");
        SameOriginGuard.check(ok);
        ok.addHeader("Sec-Fetch-Site", "same-origin");
        SameOriginGuard.check(ok);

        MockHttpServletRequest noHeader = new MockHttpServletRequest("POST", "/api/admin/auth/refresh");
        assertThrows(BizException.class, () -> SameOriginGuard.check(noHeader));

        MockHttpServletRequest crossSite = new MockHttpServletRequest("POST", "/api/admin/auth/refresh");
        crossSite.addHeader("X-Requested-With", "XMLHttpRequest");
        crossSite.addHeader("Sec-Fetch-Site", "cross-site");
        assertThrows(BizException.class, () -> SameOriginGuard.check(crossSite));
    }
}
