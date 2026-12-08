package org.sgaa.site.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.sgaa.common.BizException;
import org.springframework.http.ResponseEntity;

class ShareControllerTest {

    private final ShareController controller = new ShareController("http://203.0.113.10/");

    @Test
    void sitePathBecomesSvg() {
        ResponseEntity<String> r = controller.qrcode("/articles/12");
        assertEquals(200, r.getStatusCode().value());
        assertEquals(ShareController.SVG, r.getHeaders().getContentType());
        assertTrue(r.getHeaders().getCacheControl().contains("max-age=86400"));
        assertTrue(r.getBody().startsWith("<svg"));
    }

    @Test
    void onlySitePaths() {
        for (String bad : new String[] {"https://evil.example/x", "//evil.example/x", "articles/12", "/a b", "/<script>"}) {
            assertThrows(BizException.class, () -> controller.qrcode(bad), bad);
        }
    }
}
