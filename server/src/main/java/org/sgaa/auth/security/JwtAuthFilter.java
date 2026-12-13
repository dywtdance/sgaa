package org.sgaa.auth.security;

import java.io.IOException;
import java.util.Optional;
import java.util.Set;

import org.sgaa.auth.TokenRealm;
import org.sgaa.auth.token.JwtTokenService;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.log.LogContext;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * 认证过滤器：校验 {@code Authorization: Bearer <access JWT>}，识别出当前账号。前后台各一个实例（config.SecurityConfig），
 * 不注册为 Spring Bean，以免被 Spring Boot 当成全局 Servlet 过滤器再挂一遍。
 *
 * <ul>
 *   <li>没带令牌：放行，按游客处理，能否访问由 SecurityConfig 的路径规则决定；</li>
 *   <li>带了令牌但无效或过期：直接 401，前端会自动刷新令牌后重试；</li>
 *   <li>令牌有效但账号已删除或停用：401（后台），前端回到登录页，登录时会看到具体原因；</li>
 *   <li>初始密码或临时密码：除 {@code allowedBeforePasswordChange} 里的接口外一律 403 PASSWORD_CHANGE_REQUIRED；</li>
 *   <li>通过：写入 SecurityContext；日志上下文记下当前用户（如 {@code admin:3}）；后台请求还写入 {@link OperatorContext}，
 *       供 create_user / update_user 自动填充，请求结束时清除。</li>
 * </ul>
 * 权限不放在令牌里，每次请求由 {@link PrincipalLoader} 现查，后台改了角色或停用账号立即生效。
 */
@Slf4j
public class JwtAuthFilter extends OncePerRequestFilter {

    private final TokenRealm realm;
    private final JwtTokenService tokens;
    private final PrincipalLoader loader;
    private final SecurityErrorWriter errors;
    private final Set<String> allowedBeforePasswordChange;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    /**
     * @param allowedBeforePasswordChange 改密前也能访问的路径，相对于 context-path（不含 /api）
     */
    public JwtAuthFilter(TokenRealm realm, JwtTokenService tokens, PrincipalLoader loader, SecurityErrorWriter errors,
            Set<String> allowedBeforePasswordChange) {
        this.realm = realm;
        this.tokens = tokens;
        this.loader = loader;
        this.errors = errors;
        this.allowedBeforePasswordChange = Set.copyOf(allowedBeforePasswordChange);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || header.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        String token = BearerTokens.parse(header);
        Optional<Long> subjectId = token == null ? Optional.empty() : tokens.verify(realm, token);
        if (subjectId.isEmpty()) {
            errors.write(response, ErrorCode.UNAUTHORIZED, "登录已过期，请重新登录");
            return;
        }
        Optional<? extends AuthPrincipal> loaded = loader.load(subjectId.get());
        if (loaded.isEmpty()) {
            log.info("令牌有效但账号不可用 {}:{}", realm.code(), subjectId.get());
            errors.write(response, ErrorCode.UNAUTHORIZED, "账号已停用或不存在");
            return;
        }
        AuthPrincipal principal = loaded.get();
        LogContext.putUser(realm.code(), principal.id());
        if (principal.mustChangePassword() && !allowedBeforePasswordChange.contains(pathWithinApplication(request))) {
            log.debug("改密前访问被拒绝 {} {}", request.getMethod(), request.getRequestURI());
            errors.write(response, ErrorCode.PASSWORD_CHANGE_REQUIRED, null);
            return;
        }
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.authorities()));
        contextHolder.setContext(context);
        if (realm == TokenRealm.ADMIN) {
            OperatorContext.setAdminUserId(principal.id());
        }
        try {
            chain.doFilter(request, response);
        } finally {
            // SecurityContext 由 Spring Security 在请求结束时清除；日志里的 user 留到 RequestLogFilter 记完访问日志再清
            OperatorContext.clear();
        }
    }

    static String pathWithinApplication(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        return contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)
                ? uri.substring(contextPath.length())
                : uri;
    }
}
