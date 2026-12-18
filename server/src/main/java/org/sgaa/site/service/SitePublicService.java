package org.sgaa.site.service;

import java.util.ArrayList;
import java.util.List;

import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.FileUrlCodec;
import org.sgaa.common.html.RichTextSanitizer;
import org.sgaa.common.text.TextRules;
import org.sgaa.site.dto.PrivacyPolicyDto;
import org.sgaa.site.dto.SiteBrandDto;
import org.sgaa.site.entity.SiteSetting;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.SiteSettingRules;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 前台公开站点信息查询（品牌页关于/加入/联系与隐私政策，SPEC 4.9、PHASE1_REQUIREMENTS 3.4/3.6）。
 *
 * <p>图片仅在数据库存 {@code upload_file.id}，对外按 {@link FileStorage#publicUrl} 解析地址；
 * 隐私政策富文本输出前经 {@link FileUrlCodec#fromPlaceholders} 与 {@link RichTextSanitizer#sanitize} 清洗。
 */
@Service
@RequiredArgsConstructor
public class SitePublicService {

    private static final String DEFAULT_SITE_NAME = "SGAA 校友会";
    private static final String DEFAULT_REVIEW_ETA = "一般在 1–2 个工作日内完成审核";
    private static final String SITE_BIZ_TYPE = "site";

    private final SiteSettingMapper settings;
    private final UploadFileMapper files;
    private final FileStorage storage;
    private final JsonMapper jsonMapper;

    public SiteBrandDto brand() {
        JsonNode profile = read(SiteSettingRules.KEY_PROFILE);
        String siteName = textOrFallback(profile, "siteName", DEFAULT_SITE_NAME);
        String slogan = text(profile, "slogan");
        String intro = text(profile, "intro");
        String secretaryEmail = text(profile, "secretaryEmail");
        String reviewEtaText = textOrFallback(profile, "reviewEtaText", DEFAULT_REVIEW_ETA);
        String wechatQrUrl = resolveSiteImageUrl(longOrNull(profile, "wechatQrFileId"));

        return new SiteBrandDto(
                siteName,
                slogan,
                intro,
                secretaryEmail,
                wechatQrUrl,
                reviewEtaText,
                readAbout(),
                readJoin(),
                readContact());
    }

    public PrivacyPolicyDto privacy() {
        JsonNode policy = read(SiteSettingService.PRIVACY_POLICY);
        JsonNode profile = read(SiteSettingRules.KEY_PROFILE);
        String secretaryEmail = text(profile, "secretaryEmail");
        String version = nullableText(policy, "version");
        String effectiveDate = nullableText(policy, "effectiveDate");
        String rawHtml = text(policy, "contentHtml");
        String sanitized = rawHtml.isEmpty() ? ""
                : RichTextSanitizer.sanitize(FileUrlCodec.fromPlaceholders(rawHtml, storage.urlPrefix()));
        boolean published = version != null && !sanitized.isBlank();
        return new PrivacyPolicyDto(
                published ? version : null,
                published ? effectiveDate : null,
                published ? sanitized : "",
                published,
                secretaryEmail);
    }

    private SiteBrandDto.About readAbout() {
        JsonNode node = read(SiteSettingRules.KEY_BRAND_ABOUT);
        String mission = text(node, "mission");
        List<SiteBrandDto.OrgItem> orgs = new ArrayList<>();
        if (node != null && node.has("orgStructure") && node.get("orgStructure").isArray()) {
            for (JsonNode item : node.get("orgStructure")) {
                String name = text(item, "name");
                String desc = text(item, "desc");
                if (!name.isEmpty()) {
                    orgs.add(new SiteBrandDto.OrgItem(name, desc));
                }
            }
        }
        List<SiteBrandDto.MilestoneItem> milestones = new ArrayList<>();
        if (node != null && node.has("milestones") && node.get("milestones").isArray()) {
            for (JsonNode item : node.get("milestones")) {
                String year = text(item, "year");
                String txt = text(item, "text");
                if (!year.isEmpty() || !txt.isEmpty()) {
                    milestones.add(new SiteBrandDto.MilestoneItem(year, txt));
                }
            }
        }
        return new SiteBrandDto.About(mission, List.copyOf(orgs), List.copyOf(milestones));
    }

    private SiteBrandDto.Join readJoin() {
        JsonNode node = read(SiteSettingRules.KEY_BRAND_JOIN);
        return new SiteBrandDto.Join(
                stringArray(node, "conditions"),
                stringArray(node, "steps"),
                stringArray(node, "benefits"));
    }

    private SiteBrandDto.Contact readContact() {
        JsonNode node = read(SiteSettingRules.KEY_BRAND_CONTACT);
        List<SiteBrandDto.ChapterItem> chapters = new ArrayList<>();
        if (node != null && node.has("chapters") && node.get("chapters").isArray()) {
            for (JsonNode item : node.get("chapters")) {
                String name = text(item, "name");
                String contact = text(item, "contact");
                if (!name.isEmpty() || !contact.isEmpty()) {
                    chapters.add(new SiteBrandDto.ChapterItem(name, contact));
                }
            }
        }
        return new SiteBrandDto.Contact(List.copyOf(chapters));
    }

    private String resolveSiteImageUrl(Long fileId) {
        if (fileId == null) {
            return null;
        }
        UploadFile file = files.selectById(fileId);
        if (file == null || !SITE_BIZ_TYPE.equals(file.getBizType())) {
            return null;
        }
        return storage.publicUrl(file.getPath());
    }

    private JsonNode read(String key) {
        SiteSetting setting = settings.selectOne(
                new LambdaQueryWrapper<SiteSetting>().eq(SiteSetting::getSettingKey, key));
        if (setting == null || setting.getSettingValue() == null || setting.getSettingValue().isBlank()) {
            return null;
        }
        return jsonMapper.readTree(setting.getSettingValue());
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v == null || v.isNull() ? "" : TextRules.trim(v.asString());
    }

    private static String nullableText(JsonNode node, String field) {
        String s = text(node, field);
        return s.isEmpty() ? null : s;
    }

    private static String textOrFallback(JsonNode node, String field, String fallback) {
        String s = text(node, field);
        return s.isEmpty() ? fallback : s;
    }

    private static Long longOrNull(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v == null || !v.isIntegralNumber() ? null : v.asLong();
    }

    private static List<String> stringArray(JsonNode node, String field) {
        if (node == null || !node.has(field) || !node.get(field).isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node.get(field)) {
            if (item != null && !item.isNull()) {
                String trimmed = TextRules.trim(item.asString());
                if (!trimmed.isEmpty()) {
                    out.add(trimmed);
                }
            }
        }
        return List.copyOf(out);
    }
}
