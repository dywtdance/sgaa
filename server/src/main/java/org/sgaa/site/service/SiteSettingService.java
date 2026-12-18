package org.sgaa.site.service;

import org.sgaa.common.text.TextRules;
import org.sgaa.site.dto.SiteFooterDto;
import org.sgaa.site.entity.SiteSetting;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.rule.SiteSettingRules;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 站点设置（表 site_setting，键值对，值为 JSON）。 */
@Service
@RequiredArgsConstructor
public class SiteSettingService {

    public static final String PRIVACY_POLICY = "privacy.policy";

    private final SiteSettingMapper mapper;
    private final JsonMapper jsonMapper;

    /** 当前隐私政策版本；还没发布正式版本时为 null（会员同意时照样记录时间）。 */
    public String privacyVersion() {
        JsonNode value = read(PRIVACY_POLICY);
        if (value == null) {
            return null;
        }
        JsonNode version = value.get("version");
        return version == null || version.isNull() ? null : version.asString();
    }

    /** 站点基本信息里的公众号二维码（upload_file.id）；未设置时为 null。文章末尾“关注公众号”区块用。 */
    public Long wechatQrFileId() {
        JsonNode value = read(SiteSettingRules.KEY_PROFILE);
        JsonNode id = value == null ? null : value.get("wechatQrFileId");
        return id == null || !id.isIntegralNumber() ? null : id.asLong();
    }

    /** 页脚备案信息（site.icp）。未设置或备案号为空时对应字段为空串，前台据此隐藏。 */
    public SiteFooterDto footer() {
        JsonNode value = read(SiteSettingRules.KEY_ICP);
        String icpNumber = text(value, "icpNumber");
        String psbNumber = text(value, "psbNumber");
        return new SiteFooterDto(
                icpNumber, SiteSettingRules.icpLink(icpNumber, text(value, "icpLink")),
                psbNumber, SiteSettingRules.psbLink(psbNumber, text(value, "psbLink")));
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v == null || v.isNull() ? "" : TextRules.trim(v.asString());
    }

    private JsonNode read(String key) {
        SiteSetting setting = mapper.selectOne(new LambdaQueryWrapper<SiteSetting>().eq(SiteSetting::getSettingKey, key));
        if (setting == null || setting.getSettingValue() == null) {
            return null;
        }
        return jsonMapper.readTree(setting.getSettingValue());
    }
}
