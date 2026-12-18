package org.sgaa.site.dto;

/**
 * 前台页脚的备案信息（{@code GET /api/site/footer}，游客可读）。
 *
 * <p>备案号为空串时前台不显示该行；链接已按 {@link org.sgaa.site.rule.SiteSettingRules#icpLink} 与
 * {@link org.sgaa.site.rule.SiteSettingRules#psbLink} 处理，前台直接使用，不再拼接。
 */
public record SiteFooterDto(String icpNumber, String icpLink, String psbNumber, String psbLink) {
}
