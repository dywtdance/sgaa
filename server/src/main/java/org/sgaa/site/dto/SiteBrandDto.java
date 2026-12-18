package org.sgaa.site.dto;

import java.util.List;

/**
 * 前台品牌页与页脚共用的公开站点信息（GET /api/site/brand，SPEC 4.9）。
 * 口号、简介、秘书处邮箱、公众号二维码、预计审核时长与三个品牌页内容均取自 site_setting，后台修改后前台同步更新。
 */
public record SiteBrandDto(
        String siteName,
        String slogan,
        String intro,
        String secretaryEmail,
        String wechatQrUrl,
        String reviewEtaText,
        About about,
        Join join,
        Contact contact) {

    public record OrgItem(String name, String desc) {
    }

    public record MilestoneItem(String year, String text) {
    }

    public record About(String mission, List<OrgItem> orgStructure, List<MilestoneItem> milestones) {
    }

    public record Join(List<String> conditions, List<String> steps, List<String> benefits) {
    }

    public record ChapterItem(String name, String contact) {
    }

    public record Contact(List<ChapterItem> chapters) {
    }
}
