package org.sgaa.site.service;

import org.sgaa.site.entity.SiteSetting;
import org.sgaa.site.mapper.SiteSettingMapper;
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

    private JsonNode read(String key) {
        SiteSetting setting = mapper.selectOne(new LambdaQueryWrapper<SiteSetting>().eq(SiteSetting::getSettingKey, key));
        if (setting == null || setting.getSettingValue() == null) {
            return null;
        }
        return jsonMapper.readTree(setting.getSettingValue());
    }
}
