package org.sgaa.auth.web;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 防跨站请求伪造（CSRF），用于登录、刷新、退出这类靠 Cookie 或会改变登录态的接口。
 *
 * <p>refresh Cookie 已是 SameSite=Strict，这里再加两道：
 * <ul>
 *   <li>必须带 {@code X-Requested-With: XMLHttpRequest}。跨站表单加不了自定义请求头，跨站脚本要加就会触发 CORS 预检，
 *       而后端不放行任何跨域请求。web 与 admin 的 api/http.ts 对每个请求都带上它。</li>
 *   <li>浏览器带了 {@code Sec-Fetch-Site} 时必须是 same-origin。不带（较老的微信内置浏览器）则只看上一条。</li>
 * </ul>
 */
public final class SameOriginGuard {

    public static final String REQUESTED_WITH = "X-Requested-With";
    public static final String REQUESTED_WITH_VALUE = "XMLHttpRequest";

    private SameOriginGuard() {
    }

    public static void check(HttpServletRequest request) {
        String requestedWith = request.getHeader(REQUESTED_WITH);
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        if (!REQUESTED_WITH_VALUE.equals(requestedWith) || (fetchSite != null && !"same-origin".equals(fetchSite))) {
            throw new BizException(ErrorCode.FORBIDDEN, "请求来源不正确，请刷新页面后重试");
        }
    }
}
