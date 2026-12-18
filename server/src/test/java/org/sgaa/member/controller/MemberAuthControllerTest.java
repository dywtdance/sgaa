package org.sgaa.member.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sgaa.auth.AuthProperties;
import org.sgaa.auth.captcha.CaptchaService;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.auth.web.RefreshCookies;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.GlobalExceptionHandler;
import org.sgaa.config.SecurityConfig;
import org.sgaa.member.dto.MemberAuthDto;
import org.sgaa.member.emailcode.EmailCodeService;
import org.sgaa.member.service.MemberApplicationService;
import org.sgaa.member.service.MemberAuthService;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.support.TestAuth;
import org.sgaa.system.service.AdminPrincipalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

/**
 * 找回密码 HTTP 接口在真实 Spring MVC + Spring Security 过滤链下的放行、同源校验、参数校验与响应头检查。
 */
@SpringJUnitWebConfig(MemberAuthControllerTest.TestConfig.class)
class MemberAuthControllerTest {

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorWriter.class, GlobalExceptionHandler.class, RefreshCookies.class,
        MemberAuthController.class})
    static class TestConfig {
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
        MemberAuthService memberAuthService() {
            return mock(MemberAuthService.class);
        }

        @Bean
        MemberApplicationService memberApplicationService() {
            return mock(MemberApplicationService.class);
        }

        @Bean
        CaptchaService captchaService() {
            return mock(CaptchaService.class);
        }

        @Bean
        EmailCodeService emailCodeService() {
            return mock(EmailCodeService.class);
        }
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private MemberAuthService authService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(authService);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void passwordResetEndpointsArePublicAndDisableCaching() throws Exception {
        when(authService.sendPasswordResetCode(any(), any())).thenReturn(new MemberAuthDto.EmailCodeSent(60, 600));
        mvc.perform(ajax(post("/api/auth/password-reset/email-code"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@example.invalid\",\"captchaToken\":\"c\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.cooldown").value(60))
                .andExpect(jsonPath("$.data.expiresIn").value(600));

        mvc.perform(ajax(post("/api/auth/password-reset"))
                        .cookie(new Cookie("sgaa_rt", "old-cookie"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@example.invalid\",\"emailCode\":\"123456\",\"newPassword\":\"newpass2026\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Set-Cookie", startsWith("sgaa_rt=;")))
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")))
                .andExpect(jsonPath("$.code").value(0));
        verify(authService).resetPassword(any(), any());
    }

    @Test
    void passwordResetEndpointsRequireSameOriginHeader() throws Exception {
        mvc.perform(post("/api/auth/password-reset/email-code").contextPath("/api")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@example.invalid\",\"captchaToken\":\"c\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        mvc.perform(post("/api/auth/password-reset").contextPath("/api")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Sec-Fetch-Site", "cross-site")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@example.invalid\",\"emailCode\":\"123456\",\"newPassword\":\"newpass2026\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
        verifyNoInteractions(authService);
    }

    @Test
    void passwordResetValidatesBlankFieldsAndMapsErrors() throws Exception {
        mvc.perform(ajax(post("/api/auth/password-reset"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"emailCode\":\"123456\",\"newPassword\":\"newpass2026\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请填写邮箱"));
        verifyNoInteractions(authService);

        when(authService.sendPasswordResetCode(any(), any()))
                .thenThrow(new BizException(ErrorCode.TOO_MANY_REQUESTS, "验证码已发送，请 45 秒后再获取"));
        mvc.perform(ajax(post("/api/auth/password-reset/email-code"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@example.invalid\",\"captchaToken\":\"c\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(42900))
                .andExpect(jsonPath("$.message").value("验证码已发送，请 45 秒后再获取"));

        doThrow(new BizException(ErrorCode.EMAIL_CODE_INVALID, "邮箱验证码已失效，请重新获取"))
                .when(authService).resetPassword(any(), any());
        mvc.perform(ajax(post("/api/auth/password-reset"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"demo@example.invalid\",\"emailCode\":\"000000\",\"newPassword\":\"newpass2026\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40006));
    }

    private static MockHttpServletRequestBuilder ajax(MockHttpServletRequestBuilder builder) {
        return builder.contextPath("/api")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Sec-Fetch-Site", "same-origin");
    }
}
