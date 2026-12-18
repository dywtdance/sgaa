package org.sgaa.site.dto;

/**
 * 隐私政策公开展示（GET /api/site/privacy，PHASE1_REQUIREMENTS 3.4、3.6）。
 *
 * @param version       当前已确认版本号；尚未发布正式版本时为 null
 * @param effectiveDate 生效日期文本；未发布时为 null
 * @param contentHtml   经过白名单清洗后的富文本正文；未发布时为空串
 * @param published     true 表示校友会已确认并发布正式正文；false 时前台标示「待补充」
 * @param secretaryEmail 秘书处联系邮箱（取自 site.profile）
 */
public record PrivacyPolicyDto(
        String version,
        String effectiveDate,
        String contentHtml,
        boolean published,
        String secretaryEmail) {
}
