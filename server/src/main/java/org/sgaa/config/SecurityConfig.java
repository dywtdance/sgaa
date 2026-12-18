package org.sgaa.config;

import java.util.Set;

import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.security.JwtAuthFilter;
import org.sgaa.auth.security.SecurityErrorWriter;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.member.service.MemberPrincipalService;
import org.sgaa.system.service.AdminPrincipalService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * 认证与授权（AGENTS.md 3.2、3.3）。前台与后台是两条独立的过滤链，令牌互不通用：
 *
 * <ul>
 *   <li>后台链：{@code /api/admin/**}，只认后台 access JWT。除登录相关接口外都要登录，
 *       具体到每个接口还要在方法上写 {@code @PreAuthorize("hasAuthority('<权限编码>')")}（AdminEndpointSecurityTest 检查）。</li>
 *   <li>前台链：其余所有接口，只认前台 access JWT。下面列出的公开接口游客可访问，其余要登录；
 *       已认证会员才能做的事在方法上写 {@code @PreAuthorize("hasAuthority('MEMBER_APPROVED')")}。
 *       新增游客可访问的接口（如文章列表）时，在 {@link #MEMBER_PUBLIC} 里登记。</li>
 * </ul>
 * 无状态：不建 HttpSession，不用表单登录。CSRF 防护由 SameSite Cookie 与 auth.web.SameOriginGuard 负责，
 * 只有登录、刷新、退出、改密这几个接口与 Cookie 有关，其余接口凭请求头里的令牌，不受 CSRF 影响。
 * 路径相对于 context-path（/api）。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    /** 后台不需要登录的接口。 */
    static final String[] ADMIN_PUBLIC = {
        "/admin/auth/captcha", "/admin/auth/captcha/check", "/admin/auth/login", "/admin/auth/refresh",
        "/admin/auth/logout"};

    /** 后台账号在修改初始密码或临时密码之前，只能访问这些接口。 */
    static final Set<String> ADMIN_ALLOWED_BEFORE_PASSWORD_CHANGE = Set.of(
            "/admin/auth/me", "/admin/auth/password", "/admin/auth/logout");

    /** 前台游客可访问的接口。 */
    static final String[] MEMBER_PUBLIC = {
        "/health", "/actuator/health", "/actuator/health/**", "/error",
        "/share/**",
        // 站点公开信息：页脚备案、品牌页（关于/加入/联系）、隐私政策（site.controller.SiteController）
        "/site/footer", "/site/brand", "/site/privacy",
        // 页脚备案信息（site.controller.SiteController）与首页聚合（site.controller.HomeController）
        "/site/footer", "/home",
        // 文章列表、详情、评论列表与阅读计数；点赞、收藏、发表评论在方法上要求 MEMBER_APPROVED（ArticleEndpointSecurityTest 检查）
        "/articles", "/articles/**",
        // 留言板列表、详情、主题标签与回复列表；发表留言与回复在方法上要求 MEMBER_APPROVED（GuestbookEndpointSecurityTest 检查）
        "/guestbook", "/guestbook/**",
        "/photos", "/photos/**",
        "/events", "/events/{id}",
        // 微信服务器的回调（地址校验与推送），靠签名而不是登录态（wechat.service.WechatInboundService）
        "/wechat/callback",
        "/auth/captcha", "/auth/captcha/check", "/auth/email-code",
        "/auth/password-reset/email-code", "/auth/password-reset",
        "/auth/login", "/auth/refresh", "/auth/logout", "/auth/apply",
        // 开发联调用的微信扫码模拟，只在 SGAA_WECHAT_SIMULATE=true 时存在（wechat.controller.DevWechatController）
        "/dev/wechat-ticket"};

    /**
     * 会员在修改临时密码之前，只能访问这些接口。通知也放行：微信内免密登录的会员要在站内信里看到管理员重置的临时密码，
     * 才能用它改密（docs/spec/PHASE1_REQUIREMENTS.md 3.4“重置密码”）。
     */
    static final Set<String> MEMBER_ALLOWED_BEFORE_PASSWORD_CHANGE = Set.of(
            "/auth/me", "/auth/password", "/auth/logout",
            "/me/notifications", "/me/notifications/unread-count", "/me/notifications/read");

    @Bean
    @Order(1)
    SecurityFilterChain adminFilterChain(HttpSecurity http, JwtTokenService tokens, AdminPrincipalService loader,
            SecurityErrorWriter errors) {
        JwtAuthFilter filter = new JwtAuthFilter(TokenRealm.ADMIN, tokens, loader, errors,
                ADMIN_ALLOWED_BEFORE_PASSWORD_CHANGE);
        stateless(http, errors)
                .securityMatcher("/admin/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(ADMIN_PUBLIC).permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(filter, AnonymousAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain memberFilterChain(HttpSecurity http, JwtTokenService tokens, MemberPrincipalService loader,
            SecurityErrorWriter errors) {
        JwtAuthFilter filter = new JwtAuthFilter(TokenRealm.MEMBER, tokens, loader, errors,
                MEMBER_ALLOWED_BEFORE_PASSWORD_CHANGE);
        stateless(http, errors)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(MEMBER_PUBLIC).permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(filter, AnonymousAuthenticationFilter.class);
        return http.build();
    }

    /**
     * 密码哈希：委托式编码器，当前算法为 BCrypt，存为 {@code {bcrypt}$2a$10$...}。
     * 以后要换算法或提高强度，旧哈希仍能校验。
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    private static HttpSecurity stateless(HttpSecurity http, SecurityErrorWriter errors) {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(errors).accessDeniedHandler(errors));
    }
}
