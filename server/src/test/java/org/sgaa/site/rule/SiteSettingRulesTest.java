package org.sgaa.site.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

class SiteSettingRulesTest {

    @Test
    void profileRequiresSiteNameSloganAndIntroAndValidatesEmail() {
        assertNull(SiteSettingRules.checkProfile("SGAA 校友会", "同行致远", "凝聚校友情谊", "", "1-2 个工作日"));
        assertNull(SiteSettingRules.checkProfile("SGAA 校友会", "同行致远", "凝聚校友情谊", "demo@example.invalid", ""));

        assertEquals("请填写网站名称", SiteSettingRules.checkProfile(" ", "口号", "简介", "", ""));
        assertEquals("请填写校友会口号", SiteSettingRules.checkProfile("站名", " ", "简介", "", ""));
        assertEquals("请填写一句话简介", SiteSettingRules.checkProfile("站名", "口号", "", "", ""));
        assertEquals("请输入有效的邮箱地址", SiteSettingRules.checkProfile("站名", "口号", "简介", "bad-email", ""));
        assertNotNull(SiteSettingRules.checkProfile("a".repeat(65), "口号", "简介", "", ""));
        assertNotNull(SiteSettingRules.checkProfile("站名", "a".repeat(121), "简介", "", ""));
        assertNotNull(SiteSettingRules.checkProfile("站名", "口号", "a".repeat(501), "", ""));
        assertNotNull(SiteSettingRules.checkProfile("站名", "口号", "简介", "", "a".repeat(101)));
    }

    @Test
    void bannerValidatesStyleIntervalAndPrefix() {
        assertNull(SiteSettingRules.checkBanner("ticker", 4, "校友活动快讯"));
        assertNull(SiteSettingRules.checkBanner("banner", 2, ""));
        assertNull(SiteSettingRules.checkBanner("banner", 30, "a".repeat(40)));

        assertNotNull(SiteSettingRules.checkBanner("carousel", 4, ""));
        assertNotNull(SiteSettingRules.checkBanner("ticker", 1, ""));
        assertNotNull(SiteSettingRules.checkBanner("ticker", 31, ""));
        assertNotNull(SiteSettingRules.checkBanner("ticker", null, ""));
        assertNotNull(SiteSettingRules.checkBanner("ticker", 4, "a".repeat(41)));
    }

    @Test
    void brandPagesAndIcpValidation() {
        assertNull(SiteSettingRules.checkAbout("连接校友",
                List.of(new SiteSettingRules.OrgPair("秘书处", "日常联络")),
                List.of(new SiteSettingRules.MilestonePair("2016", "成立校友会"))));
        assertNotNull(SiteSettingRules.checkAbout("连接校友",
                List.of(new SiteSettingRules.OrgPair(" ", "说明")), List.of()));
        assertNotNull(SiteSettingRules.checkAbout("连接校友", List.of(),
                List.of(new SiteSettingRules.MilestonePair("2016", " "))));

        assertNull(SiteSettingRules.checkJoin(List.of("应届或往届毕业生"), List.of("在线提交申请"), List.of("参加活动")));
        assertNotNull(SiteSettingRules.checkJoin(List.of(" "), List.of(), List.of()));

        assertNull(SiteSettingRules.checkContact(List.of(new SiteSettingRules.ChapterPair("示例分会", "demo@example.invalid"))));
        assertNotNull(SiteSettingRules.checkContact(List.of(new SiteSettingRules.ChapterPair("示例分会", " "))));

        assertNull(SiteSettingRules.checkIcp("", ""));
        assertNull(SiteSettingRules.checkIcp("示例备00000001号", "https://beian.miit.gov.cn/"));
        assertNotNull(SiteSettingRules.checkIcp("示例备00000001号", "javascript:alert(1)"));
    }

    @Test
    void icpLinkIsParsedAsHttpUrlWithHost() {
        for (String ok : List.of("https://beian.miit.gov.cn/", "http://beian.miit.gov.cn", "HTTPS://Beian.Miit.Gov.Cn/#/",
                "  https://beian.miit.gov.cn/  ")) {
            assertNull(SiteSettingRules.checkIcp("", ok), ok);
        }
        for (String bad : List.of("https://", "https:///path", "http:beian.miit.gov.cn", "ftp://beian.miit.gov.cn/",
                "https://beian.miit.gov.cn/\u0000x", "https://beian.miit.gov.cn/\nSet-Cookie:x", "https://bei an.cn/",
                "https://beian.miit.gov.cn/\u007f", "//beian.miit.gov.cn/", "https://[bad/")) {
            assertEquals(SiteSettingRules.ICP_LINK_ERROR, SiteSettingRules.checkIcp("", bad), bad);
        }
    }
}
