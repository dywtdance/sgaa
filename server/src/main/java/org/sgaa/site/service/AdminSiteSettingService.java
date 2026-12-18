package org.sgaa.site.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.sgaa.common.BizException;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.site.dto.AdminSiteSettingDto;
import org.sgaa.site.entity.SiteSetting;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.SiteSettingRules;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 后台站点设置与品牌页内容管理（表 site_setting，SPEC 4.9、4.12）。
 *
 * <p>各配置键以 JSON 存库：site.profile、home.banner、brand.about、brand.join、brand.contact、site.icp
 * （ICP 备案号与公安联网备案号，前台页脚经 {@link SiteSettingService#footer()} 读取）。
 * 图片仅存 upload_file.id，读取时经 {@link FileStorage#publicUrl} 解析访问地址，供管理后台 ImageUpload 组件直接回显。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminSiteSettingService {

    private static final String SITE_BIZ_TYPE = "site";
    private static final String DEFAULT_SITE_NAME = "SGAA 校友会";
    private static final String DEFAULT_REVIEW_ETA = "一般在 1–2 个工作日内完成审核";
    private static final String DEFAULT_HEADLINE_PREFIX = "校友活动快讯";

    private final SiteSettingMapper settingMapper;
    private final UploadFileMapper fileMapper;
    private final FileStorage storage;
    private final OperationLogService operationLog;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public AdminSiteSettingDto.AllSettingsView getAll() {
        return new AdminSiteSettingDto.AllSettingsView(
                getProfile(),
                getBanner(),
                getAbout(),
                getJoin(),
                getContact(),
                getIcp());
    }

    public AdminSiteSettingDto.ProfileView getProfile() {
        JsonNode node = readJson(SiteSettingRules.KEY_PROFILE);
        String siteName = text(node, "siteName", DEFAULT_SITE_NAME);
        String slogan = text(node, "slogan", "");
        String intro = text(node, "intro", "");
        String secretaryEmail = text(node, "secretaryEmail", "");
        Long qrFileId = longOrNull(node, "wechatQrFileId");
        String reviewEtaText = text(node, "reviewEtaText", DEFAULT_REVIEW_ETA);
        boolean showStats = bool(node, "showStats", true);
        return new AdminSiteSettingDto.ProfileView(siteName, slogan, intro, secretaryEmail, qrFileId,
                resolveImage(qrFileId), reviewEtaText, showStats);
    }

    public AdminSiteSettingDto.BannerView getBanner() {
        JsonNode node = readJson(SiteSettingRules.KEY_BANNER);
        boolean enabled = bool(node, "enabled", true);
        String style = text(node, "style", SiteSettingRules.STYLE_TICKER);
        if (!SiteSettingRules.BANNER_STYLES.contains(style)) {
            style = SiteSettingRules.STYLE_TICKER;
        }
        int autoplaySeconds = integer(node, "autoplaySeconds", 4);
        String headlinePrefix = text(node, "headlinePrefix", DEFAULT_HEADLINE_PREFIX);
        Long bannerFileId = longOrNull(node, "bannerFileId");
        return new AdminSiteSettingDto.BannerView(enabled, style, autoplaySeconds, headlinePrefix, bannerFileId,
                resolveImage(bannerFileId));
    }

    public AdminSiteSettingDto.AboutView getAbout() {
        JsonNode node = readJson(SiteSettingRules.KEY_BRAND_ABOUT);
        String mission = text(node, "mission", "");
        List<AdminSiteSettingDto.OrgItem> orgs = new ArrayList<>();
        if (node != null && node.has("orgStructure") && node.get("orgStructure").isArray()) {
            for (JsonNode item : node.get("orgStructure")) {
                orgs.add(new AdminSiteSettingDto.OrgItem(text(item, "name", ""), text(item, "desc", "")));
            }
        }
        List<AdminSiteSettingDto.MilestoneItem> milestones = new ArrayList<>();
        if (node != null && node.has("milestones") && node.get("milestones").isArray()) {
            for (JsonNode item : node.get("milestones")) {
                milestones.add(new AdminSiteSettingDto.MilestoneItem(text(item, "year", ""), text(item, "text", "")));
            }
        }
        return new AdminSiteSettingDto.AboutView(mission, List.copyOf(orgs), List.copyOf(milestones));
    }

    public AdminSiteSettingDto.JoinView getJoin() {
        JsonNode node = readJson(SiteSettingRules.KEY_BRAND_JOIN);
        return new AdminSiteSettingDto.JoinView(
                stringArray(node, "conditions"),
                stringArray(node, "steps"),
                stringArray(node, "benefits"));
    }

    public AdminSiteSettingDto.ContactView getContact() {
        JsonNode node = readJson(SiteSettingRules.KEY_BRAND_CONTACT);
        List<AdminSiteSettingDto.ChapterItem> chapters = new ArrayList<>();
        if (node != null && node.has("chapters") && node.get("chapters").isArray()) {
            for (JsonNode item : node.get("chapters")) {
                chapters.add(new AdminSiteSettingDto.ChapterItem(text(item, "name", ""), text(item, "contact", "")));
            }
        }
        return new AdminSiteSettingDto.ContactView(List.copyOf(chapters));
    }

    public AdminSiteSettingDto.IcpView getIcp() {
        JsonNode node = readJson(SiteSettingRules.KEY_ICP);
        return new AdminSiteSettingDto.IcpView(
                text(node, "icpNumber", ""),
                text(node, "icpLink", SiteSettingRules.DEFAULT_ICP_LINK),
                text(node, "psbNumber", ""),
                text(node, "psbLink", ""));
    }

    @Transactional
    public AdminSiteSettingDto.ProfileView updateProfile(AdminPrincipal me, AdminSiteSettingDto.ProfileRequest req,
            ClientInfo client) {
        String siteName = TextRules.trim(req.siteName());
        String slogan = TextRules.trim(req.slogan());
        String intro = TextRules.trim(req.intro());
        String secretaryEmail = TextRules.trim(req.secretaryEmail());
        String reviewEtaText = TextRules.trim(req.reviewEtaText());
        require(SiteSettingRules.checkProfile(siteName, slogan, intro, secretaryEmail, reviewEtaText));

        AdminSiteSettingDto.ImageView qrImage = req.wechatQrFileId() == null ? null : requireSiteImage(req.wechatQrFileId());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("siteName", siteName);
        payload.put("slogan", slogan);
        payload.put("intro", intro);
        payload.put("secretaryEmail", secretaryEmail);
        payload.put("wechatQrFileId", req.wechatQrFileId());
        payload.put("reviewEtaText", reviewEtaText);
        payload.put("showStats", req.showStats());

        long settingId = upsert(SiteSettingRules.KEY_PROFILE, payload, "站点基本信息；siteName 须与备案的网站名称一致");
        operationLog.record(me.id(), "site", "update", "site_setting", settingId,
                Map.of("key", SiteSettingRules.KEY_PROFILE, "siteName", siteName, "showStats", req.showStats(),
                        "hasQr", req.wechatQrFileId() != null),
                client);
        log.info("已更新站点基本信息 settingId={} siteName={}", settingId, siteName);
        return new AdminSiteSettingDto.ProfileView(siteName, slogan, intro, secretaryEmail, req.wechatQrFileId(),
                qrImage, reviewEtaText, req.showStats());
    }

    @Transactional
    public AdminSiteSettingDto.BannerView updateBanner(AdminPrincipal me, AdminSiteSettingDto.BannerRequest req,
            ClientInfo client) {
        String style = TextRules.trim(req.style());
        String headlinePrefix = TextRules.trim(req.headlinePrefix());
        require(SiteSettingRules.checkBanner(style, req.autoplaySeconds(), headlinePrefix));

        AdminSiteSettingDto.ImageView bannerImage = req.bannerFileId() == null ? null : requireSiteImage(req.bannerFileId());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("enabled", req.enabled());
        payload.put("style", style);
        payload.put("autoplaySeconds", req.autoplaySeconds());
        payload.put("headlinePrefix", headlinePrefix);
        payload.put("bannerFileId", req.bannerFileId());

        long settingId = upsert(SiteSettingRules.KEY_BANNER, payload, "首页轮播：style 为 ticker 滚动消息条或 banner 大图");
        operationLog.record(me.id(), "site", "update", "site_setting", settingId,
                Map.of("key", SiteSettingRules.KEY_BANNER, "enabled", req.enabled(), "style", style,
                        "autoplaySeconds", req.autoplaySeconds(), "hasBannerImage", req.bannerFileId() != null),
                client);
        log.info("已更新首页轮播配置 settingId={} enabled={} style={}", settingId, req.enabled(), style);
        return new AdminSiteSettingDto.BannerView(req.enabled(), style, req.autoplaySeconds(), headlinePrefix,
                req.bannerFileId(), bannerImage);
    }

    @Transactional
    public AdminSiteSettingDto.AboutView updateAbout(AdminPrincipal me, AdminSiteSettingDto.AboutRequest req,
            ClientInfo client) {
        String mission = TextRules.trim(req.mission());
        List<AdminSiteSettingDto.OrgItem> rawOrgs = req.orgStructure() == null ? List.of() : req.orgStructure();
        List<AdminSiteSettingDto.MilestoneItem> rawMilestones = req.milestones() == null ? List.of() : req.milestones();

        List<SiteSettingRules.OrgPair> orgPairs = rawOrgs.stream()
                .map(i -> i == null ? null : new SiteSettingRules.OrgPair(i.name(), i.desc()))
                .toList();
        List<SiteSettingRules.MilestonePair> milestonePairs = rawMilestones.stream()
                .map(i -> i == null ? null : new SiteSettingRules.MilestonePair(i.year(), i.text()))
                .toList();
        require(SiteSettingRules.checkAbout(mission, orgPairs, milestonePairs));

        List<AdminSiteSettingDto.OrgItem> orgs = rawOrgs.stream()
                .map(i -> new AdminSiteSettingDto.OrgItem(TextRules.trim(i.name()), TextRules.trim(i.desc())))
                .toList();
        List<AdminSiteSettingDto.MilestoneItem> milestones = rawMilestones.stream()
                .map(i -> new AdminSiteSettingDto.MilestoneItem(TextRules.trim(i.year()), TextRules.trim(i.text())))
                .toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("mission", mission);
        payload.put("orgStructure", orgs);
        payload.put("milestones", milestones);

        long settingId = upsert(SiteSettingRules.KEY_BRAND_ABOUT, payload,
                "关于我们：orgStructure 为 [{name, desc}]，milestones 为 [{year, text}]");
        operationLog.record(me.id(), "site", "update", "site_setting", settingId,
                Map.of("key", SiteSettingRules.KEY_BRAND_ABOUT, "orgCount", orgs.size(),
                        "milestoneCount", milestones.size()),
                client);
        log.info("已更新关于我们内容 settingId={} orgCount={} milestoneCount={}", settingId, orgs.size(), milestones.size());
        return new AdminSiteSettingDto.AboutView(mission, orgs, milestones);
    }

    @Transactional
    public AdminSiteSettingDto.JoinView updateJoin(AdminPrincipal me, AdminSiteSettingDto.JoinRequest req,
            ClientInfo client) {
        require(SiteSettingRules.checkJoin(req.conditions(), req.steps(), req.benefits()));
        List<String> conditions = SiteSettingRules.trimStrings(req.conditions());
        List<String> steps = SiteSettingRules.trimStrings(req.steps());
        List<String> benefits = SiteSettingRules.trimStrings(req.benefits());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("conditions", conditions);
        payload.put("steps", steps);
        payload.put("benefits", benefits);

        long settingId = upsert(SiteSettingRules.KEY_BRAND_JOIN, payload, "加入我们");
        operationLog.record(me.id(), "site", "update", "site_setting", settingId,
                Map.of("key", SiteSettingRules.KEY_BRAND_JOIN, "conditions", conditions.size(),
                        "steps", steps.size(), "benefits", benefits.size()),
                client);
        log.info("已更新加入我们内容 settingId={}", settingId);
        return new AdminSiteSettingDto.JoinView(conditions, steps, benefits);
    }

    @Transactional
    public AdminSiteSettingDto.ContactView updateContact(AdminPrincipal me, AdminSiteSettingDto.ContactRequest req,
            ClientInfo client) {
        List<AdminSiteSettingDto.ChapterItem> rawChapters = req.chapters() == null ? List.of() : req.chapters();
        List<SiteSettingRules.ChapterPair> pairs = rawChapters.stream()
                .map(i -> i == null ? null : new SiteSettingRules.ChapterPair(i.name(), i.contact()))
                .toList();
        require(SiteSettingRules.checkContact(pairs));

        List<AdminSiteSettingDto.ChapterItem> chapters = rawChapters.stream()
                .map(i -> new AdminSiteSettingDto.ChapterItem(TextRules.trim(i.name()), TextRules.trim(i.contact())))
                .toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chapters", chapters);

        long settingId = upsert(SiteSettingRules.KEY_BRAND_CONTACT, payload, "联系我们：chapters 为 [{name, contact}]");
        operationLog.record(me.id(), "site", "update", "site_setting", settingId,
                Map.of("key", SiteSettingRules.KEY_BRAND_CONTACT, "chapterCount", chapters.size()),
                client);
        log.info("已更新联系我们内容 settingId={} chapterCount={}", settingId, chapters.size());
        return new AdminSiteSettingDto.ContactView(chapters);
    }

    @Transactional
    public AdminSiteSettingDto.IcpView updateIcp(AdminPrincipal me, AdminSiteSettingDto.IcpRequest req,
            ClientInfo client) {
        String icpNumber = TextRules.trim(req.icpNumber());
        String icpLink = TextRules.trim(req.icpLink());
        require(SiteSettingRules.checkIcp(icpNumber, icpLink));
        // 公安备案号：请求里没带（null）就保留库里的原值
        AdminSiteSettingDto.IcpView current = getIcp();
        String psbNumber = req.psbNumber() == null ? current.psbNumber() : TextRules.trim(req.psbNumber());
        String psbLink = req.psbLink() == null ? current.psbLink() : TextRules.trim(req.psbLink());
        require(SiteSettingRules.checkPsb(psbNumber, psbLink));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("icpNumber", icpNumber);
        payload.put("icpLink", icpLink);
        payload.put("psbNumber", psbNumber);
        payload.put("psbLink", psbLink);

        long settingId = upsert(SiteSettingRules.KEY_ICP, payload, "页脚备案号，链接到工信部备案官网");
        operationLog.record(me.id(), "site", "update", "site_setting", settingId,
                Map.of("key", SiteSettingRules.KEY_ICP, "hasIcpNumber", !icpNumber.isEmpty(),
                        "hasPsbNumber", !psbNumber.isEmpty()),
                client);
        log.info("已更新页脚备案信息 settingId={}", settingId);
        return new AdminSiteSettingDto.IcpView(icpNumber, icpLink, psbNumber, psbLink);
    }

    private long upsert(String key, Object payload, String defaultRemark) {
        String json = jsonMapper.writeValueAsString(payload);
        SiteSetting existing = settingMapper.selectOne(
                new LambdaQueryWrapper<SiteSetting>().eq(SiteSetting::getSettingKey, key));
        LocalDateTime now = LocalDateTime.now(clock);
        if (existing != null) {
            settingMapper.update(null, new LambdaUpdateWrapper<SiteSetting>()
                    .set(SiteSetting::getSettingValue, json)
                    .set(SiteSetting::getUpdateUser, OperatorContext.adminUserId())
                    .set(SiteSetting::getUpdateTime, now)
                    .eq(SiteSetting::getId, existing.getId()));
            return existing.getId();
        }
        SiteSetting created = new SiteSetting();
        created.setSettingKey(key);
        created.setSettingValue(json);
        created.setRemark(defaultRemark);
        settingMapper.insert(created);
        return created.getId();
    }

    private AdminSiteSettingDto.ImageView requireSiteImage(long fileId) {
        UploadFile file = fileMapper.selectById(fileId);
        if (file == null || !SITE_BIZ_TYPE.equals(file.getBizType())) {
            throw BizException.badRequest("所选图片不存在或用途不符，请重新上传");
        }
        return toImageView(file);
    }

    private AdminSiteSettingDto.ImageView resolveImage(Long fileId) {
        if (fileId == null) {
            return null;
        }
        UploadFile file = fileMapper.selectById(fileId);
        if (file == null) {
            return null;
        }
        return toImageView(file);
    }

    private AdminSiteSettingDto.ImageView toImageView(UploadFile file) {
        String url = storage.publicUrl(file.getPath());
        String thumbUrl = TextRules.isBlank(file.getThumbPath()) ? url : storage.publicUrl(file.getThumbPath());
        return new AdminSiteSettingDto.ImageView(
                file.getId(),
                url,
                thumbUrl,
                file.getWidth() == null ? 0 : file.getWidth(),
                file.getHeight() == null ? 0 : file.getHeight(),
                file.getSizeBytes() == null ? 0L : file.getSizeBytes(),
                file.getMimeType() == null ? "" : file.getMimeType());
    }

    private JsonNode readJson(String key) {
        SiteSetting setting = settingMapper.selectOne(
                new LambdaQueryWrapper<SiteSetting>().eq(SiteSetting::getSettingKey, key));
        if (setting == null || setting.getSettingValue() == null || setting.getSettingValue().isBlank()) {
            return null;
        }
        return jsonMapper.readTree(setting.getSettingValue());
    }

    private static String text(JsonNode node, String field, String fallback) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return fallback;
        }
        return node.get(field).asString();
    }

    private static boolean bool(JsonNode node, String field, boolean fallback) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return fallback;
        }
        return node.get(field).asBoolean();
    }

    private static int integer(JsonNode node, String field, int fallback) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return fallback;
        }
        return node.get(field).asInt();
    }

    private static Long longOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        return node.get(field).asLong();
    }

    private static List<String> stringArray(JsonNode node, String field) {
        if (node == null || !node.has(field) || !node.get(field).isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : node.get(field)) {
            if (item != null && !item.isNull()) {
                out.add(item.asString());
            }
        }
        return List.copyOf(out);
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }
}
