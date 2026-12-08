package org.sgaa.site.controller;

import java.time.Duration;
import java.util.regex.Pattern;

import org.sgaa.common.BizException;
import org.sgaa.common.qr.QrCodeSvg;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 分享面板的二维码：{@code GET /api/share/qrcode?path=/articles/12}，返回 SVG。
 *
 * <p>只为本站页面生成二维码：参数是站内路径，完整地址由 {@code sgaa.public-base-url} 拼出，
 * 不接受任意网址，避免被拿来生成指向外站的二维码。游客可访问，结果可缓存一天。
 */
@RestController
public class ShareController {

    /** 站内路径：以单个斜杠开头，只含常见 URL 字符，不超过 200 字符。 */
    private static final Pattern SITE_PATH = Pattern.compile("^/(?!/)[A-Za-z0-9/_\\-.~?=&%]{0,199}$");

    public static final MediaType SVG = MediaType.parseMediaType("image/svg+xml");

    private final String publicBaseUrl;

    public ShareController(@Value("${sgaa.public-base-url}") String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl.endsWith("/")
                ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
    }

    @GetMapping("/share/qrcode")
    public ResponseEntity<String> qrcode(@RequestParam String path) {
        if (!SITE_PATH.matcher(path).matches()) {
            throw BizException.badRequest("只能为本站页面生成二维码");
        }
        String svg = QrCodeSvg.render(publicBaseUrl + path);
        return ResponseEntity.ok()
                .contentType(SVG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                .body(svg);
    }
}
