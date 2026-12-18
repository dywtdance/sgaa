package org.sgaa.config;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.captcha.CaptchaPass;
import org.sgaa.auth.captcha.CaptchaResponse;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.AuthTokens;
import org.sgaa.auth.token.IssuedToken;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.auth.web.RefreshCookies;
import org.sgaa.common.ApiResponse;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.file.AdminImageController;
import org.sgaa.common.file.ImageUploadService;
import org.sgaa.member.controller.AdminMemberController;
import org.sgaa.member.dto.AdminMemberDto;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.AdminMemberService;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.support.TestAuth;
import org.sgaa.system.controller.AdminAuthController;
import org.sgaa.system.dto.AdminMeResponse;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.AdminAuthService;
import org.sgaa.system.service.AdminPrincipalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

/**
 * 两条过滤链、令牌校验、方法级权限、改密前限制、刷新接口的 Cookie 处理，在真实的 Spring MVC + Spring Security 里走一遍。
 * 不连数据库：账号加载与登录服务用 Mockito 替身。
 */
@SpringJUnitWebConfig(SecurityConfigTest.TestConfig.class)
class SecurityConfigTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class, RefreshCookies.class,
        AdminAuthController.class, AdminMemberController.class, AdminImageController.class, ProbeController.class})
    static class TestConfig {
        @Bean
        ImageUploadService imageUploadService() {
            return mock(ImageUploadService.class);
        }

        @Bean
        JsonMapper jsonMapper() {
            return JsonMapper.builder().build();
        }

        @Bean
        AuthProperties authProperties() {
            return TestAuth.properties();
        }

        @Bean
        JwtTokenService jwtTokenService() {
            return TestAuth.jwtTokenService();
        }

        @Bean
        AdminPrincipalService adminPrincipalService() {
            return mock(AdminPrincipalService.class);
        }

        @Bean
        MemberPrincipalService memberPrincipalService() {
            return mock(MemberPrincipalService.class);
        }

        @Bean
        AdminAuthService adminAuthService() {
            return mock(AdminAuthService.class);
        }

        @Bean
        AdminMemberService adminMemberService() {
            return mock(AdminMemberService.class);
        }

        @Bean
        CaptchaService captchaService() {
            return mock(CaptchaService.class);
        }
    }

    /** 模拟业务接口。 */
    @RestController
    static class ProbeController {
        @GetMapping("/admin/probe/view")
        @PreAuthorize("hasAuthority('member:view')")
        ApiResponse<Long> view(@AuthenticationPrincipal AdminPrincipal me) {
            // 返回请求期间的操作人，验证 OperatorContext 已设置
            return ApiResponse.ok(OperatorContext.adminUserId());
        }

        @GetMapping("/admin/probe/disable")
        @PreAuthorize("hasAuthority('member:disable')")
        ApiResponse<Void> disable() {
            return ApiResponse.ok();
        }

        @GetMapping("/health")
        ApiResponse<String> health() {
            return ApiResponse.ok("up");
        }

        @GetMapping("/me/probe")
        ApiResponse<Long> memberOnly(@AuthenticationPrincipal MemberPrincipal me) {
            return ApiResponse.ok(me.id());
        }

        @GetMapping("/me/notifications")
        ApiResponse<Long> notifications(@AuthenticationPrincipal MemberPrincipal me) {
            return ApiResponse.ok(me.id());
        }

        @GetMapping("/me/approved")
        @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
        ApiResponse<Void> approvedOnly() {
            return ApiResponse.ok();
        }
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JwtTokenService tokens;
    @Autowired
    private AdminPrincipalService adminPrincipals;
    @Autowired
    private MemberPrincipalService memberPrincipals;
    @Autowired
    private AdminAuthService adminAuthService;
    @Autowired
    private CaptchaService captchaService;
    @Autowired
    private AdminMemberService adminMemberService;

    @Autowired
    private ImageUploadService images;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(images, adminPrincipals, memberPrincipals, adminAuthService, captchaService, adminMemberService);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    // ---------------------------------------------------------------- 后台

    @Test
    void adminEndpointsNeedAnAdminToken() throws Exception {
        mvc.perform(api(get("/api/admin/auth/me")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40100));
    }

    @Test
    void loginRelatedEndpointsArePublic() throws Exception {
        when(captchaService.create(anyString())).thenReturn(new CaptchaResponse("c".repeat(32), "data:image/jpeg;base64,",
                "data:image/png;base64,", 320, 160, 56, 40, 120));
        mvc.perform(api(get("/api/admin/auth/captcha")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiresIn").value(120))
                .andExpect(jsonPath("$.data.pieceY").value(40))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        when(captchaService.check(eq("c".repeat(32)), eq(120), any(), anyString()))
                .thenReturn(new CaptchaPass("d".repeat(32), 120));
        mvc.perform(api(post("/api/admin/auth/captcha/check")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"captchaId\":\"" + "c".repeat(32) + "\",\"x\":120,\"track\":[[0,0],[200,60],[420,120]]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.captchaToken").value("d".repeat(32)));
    }

    private static MockMultipartHttpServletRequestBuilder imageRequest(String purpose) {
        return multipart("/api/admin/files/images").file(new MockMultipartFile("file", "demo.png", "image/png", new byte[]{1}))
                .param("bizType", purpose).contextPath("/api")
                .header("X-Requested-With", "XMLHttpRequest").header("Sec-Fetch-Site", "same-origin");
    }

    @Test
    void imageUploadRequiresEditPermissionForTheSelectedPurpose() throws Exception {
        mvc.perform(imageRequest("photo")).andExpect(status().isUnauthorized());
        adminLoads(admin(false, "photo:view", "article:edit"));
        String token = adminToken();
        for (String purpose : new String[]{"photo", "event_cover", "site", "avatar", "../article_content"}) {
            mvc.perform(imageRequest(purpose).header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40300));
        }
        verifyNoInteractions(images);
        mvc.perform(imageRequest("article_content")
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        verify(images).upload(eq("article_content"), any());
    }

    @Test
    void permissionCodesAreCheckedPerMethod() throws Exception {
        adminLoads(admin(false, "member:view"));
        String token = adminToken();
        mvc.perform(api(get("/api/admin/probe/view")).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(3));
        mvc.perform(api(get("/api/admin/probe/disable")).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        org.junit.jupiter.api.Assertions.assertNull(OperatorContext.adminUserId(), "请求结束后必须清除操作人");
    }

    @Test
    void viewingFullContactRequiresBothPermissionsAndDisablesCaching() throws Exception {
        String path = "/api/admin/members/30/contact";
        String bearer = "Bearer " + adminToken();
        adminLoads(admin(false, "member:view", "member:audit"));
        mvc.perform(ajax(post(path)).header("Authorization", bearer)).andExpect(status().isForbidden());
        adminLoads(admin(false, "member:view-contact"));
        mvc.perform(ajax(post(path)).header("Authorization", bearer)).andExpect(status().isForbidden());
        verifyNoInteractions(adminMemberService);

        AdminPrincipal reader = admin(false, "member:view", "member:view-contact");
        adminLoads(reader);
        when(adminMemberService.contact(eq(reader), eq(30L), any()))
                .thenReturn(new AdminMemberDto.Contact(null, "demo@example.invalid", "DEMO123"));
        mvc.perform(ajax(post(path)).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.email").value("demo@example.invalid"));
    }

    @Test
    void tokensDoNotCrossRealms() throws Exception {
        adminLoads(admin(false, "member:view"));
        when(memberPrincipals.load(anyLong())).thenReturn(Optional.of(new MemberPrincipal(3L, "approved", false)));
        String memberToken = tokens.issue(TokenRealm.MEMBER, 3).value();
        mvc.perform(api(get("/api/admin/probe/view")).header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(api(get("/api/me/probe")).header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidTokenIsRejectedEvenOnPublicEndpoints() throws Exception {
        mvc.perform(api(get("/api/admin/auth/captcha")).header("Authorization", "Bearer aaa.bbb.ccc"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("登录已过期，请重新登录"));
    }

    @Test
    void disabledAdminIsTreatedAsLoggedOut() throws Exception {
        when(adminPrincipals.load(anyLong())).thenReturn(Optional.empty());
        mvc.perform(api(get("/api/admin/probe/view")).header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号已停用或不存在"));
    }

    @Test
    void mustChangePasswordLimitsAccessToAuthEndpoints() throws Exception {
        AdminPrincipal me = admin(true, "member:view");
        adminLoads(me);
        when(adminAuthService.me(any())).thenReturn(new AdminMeResponse(3, "admin", "测试", true, List.of(), List.of(), List.of()));
        String token = adminToken();
        mvc.perform(api(get("/api/admin/probe/view")).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40303));
        mvc.perform(api(get("/api/admin/auth/me")).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mustChangePassword").value(true));
    }

    @Test
    void refreshNeedsSameOriginAjaxHeader() throws Exception {
        mvc.perform(api(post("/api/admin/auth/refresh")))
                .andExpect(status().isForbidden());
    }

    @Test
    void failedRefreshExpiresTheCookie() throws Exception {
        when(adminAuthService.refresh(any(), any())).thenThrow(new BizException(ErrorCode.UNAUTHORIZED, "登录已过期，请重新登录"));
        mvc.perform(ajax(post("/api/admin/auth/refresh")).cookie(new Cookie("sgaa_admin_rt", "old")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Set-Cookie", startsWith("sgaa_admin_rt=;")))
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
    }

    @Test
    void successfulRefreshRotatesTheCookie() throws Exception {
        when(adminAuthService.refresh(any(), any()))
                .thenReturn(new AuthTokens(new IssuedToken("new.access.token", 900), "next-refresh", false));
        mvc.perform(ajax(post("/api/admin/auth/refresh")).cookie(new Cookie("sgaa_admin_rt", "old")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("new.access.token"))
                .andExpect(header().string("Set-Cookie", startsWith("sgaa_admin_rt=next-refresh")))
                .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void graceRefreshLeavesTheCookieAlone() throws Exception {
        when(adminAuthService.refresh(any(), any()))
                .thenReturn(new AuthTokens(new IssuedToken("new.access.token", 900), null, false));
        mvc.perform(ajax(post("/api/admin/auth/refresh")).cookie(new Cookie("sgaa_admin_rt", "old")))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void loginValidatesInput() throws Exception {
        mvc.perform(ajax(post("/api/admin/auth/login"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"x\",\"captchaToken\":\"c\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请输入登录名"));
    }

    // ---------------------------------------------------------------- 前台

    @Test
    void publicMemberEndpointsNeedNoToken() throws Exception {
        mvc.perform(api(get("/api/health"))).andExpect(status().isOk()).andExpect(jsonPath("$.data").value("up"));
    }

    @Test
    void otherMemberEndpointsNeedLogin() throws Exception {
        mvc.perform(api(get("/api/me/probe"))).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyApprovedMembersPassApprovedChecks() throws Exception {
        String token = tokens.issue(TokenRealm.MEMBER, 8).value();
        when(memberPrincipals.load(8L)).thenReturn(Optional.of(new MemberPrincipal(8L, "pending", false)));
        mvc.perform(api(get("/api/me/probe")).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(8));
        mvc.perform(api(get("/api/me/approved")).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        when(memberPrincipals.load(8L)).thenReturn(Optional.of(new MemberPrincipal(8L, "approved", false)));
        mvc.perform(api(get("/api/me/approved")).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void memberWithTempPasswordCanStillReadNotifications() throws Exception {
        String token = tokens.issue(TokenRealm.MEMBER, 8).value();
        when(memberPrincipals.load(8L)).thenReturn(Optional.of(new MemberPrincipal(8L, "approved", true)));
        // 微信内免密登录的会员要从站内信里拿到临时密码，才能去改密
        mvc.perform(api(get("/api/me/notifications")).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(8));
        mvc.perform(api(get("/api/me/probe")).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40303));
    }

    @Test
    void securityHeadersAreSent() throws Exception {
        mvc.perform(api(get("/api/health")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("X-Frame-Options"));
    }

    // ---------------------------------------------------------------- 工具

    private void adminLoads(AdminPrincipal principal) {
        when(adminPrincipals.load(anyLong())).thenAnswer(inv -> Optional.of(principal));
    }

    private String adminToken() {
        return tokens.issue(TokenRealm.ADMIN, 3).value();
    }

    private static AdminPrincipal admin(boolean mustChange, String... permissions) {
        return new AdminPrincipal(3L, "admin", "测试管理员", mustChange, Set.of(permissions));
    }

    private static MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder builder) {
        return builder.contextPath("/api");
    }

    private static MockHttpServletRequestBuilder ajax(MockHttpServletRequestBuilder builder) {
        return api(builder).header("X-Requested-With", "XMLHttpRequest").header("Sec-Fetch-Site", "same-origin");
    }
}
