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

    @Test
    void footerFilingLinksFallBackSafely() {
        // 没有备案号：整行隐藏，链接也为空
        assertEquals("", SiteSettingRules.icpLink("", "https://beian.miit.gov.cn/"));
        assertEquals("", SiteSettingRules.psbLink(" ", "https://beian.mps.gov.cn/"));
        // ICP：有效链接原样使用，留空或无效回落到工信部备案网站
        assertEquals("https://beian.miit.gov.cn/#/", SiteSettingRules.icpLink("示例ICP备20260001号", "https://beian.miit.gov.cn/#/"));
        assertEquals(SiteSettingRules.DEFAULT_ICP_LINK, SiteSettingRules.icpLink("示例ICP备20260001号", ""));
        assertEquals(SiteSettingRules.DEFAULT_ICP_LINK, SiteSettingRules.icpLink("示例ICP备20260001号", "javascript:alert(1)"));
        // 公安：留空时用备案号里的数字拼查询地址；无效链接不会输出；没有数字时只显示文字
        assertEquals(SiteSettingRules.PSB_QUERY_PREFIX + "00000000000001",
                SiteSettingRules.psbLink("示例公网安备00000000000001号", ""));
        assertEquals(SiteSettingRules.PSB_QUERY_PREFIX + "00000000000001",
                SiteSettingRules.psbLink("示例公网安备00000000000001号", "javascript:alert(1)"));
        assertEquals("https://beian.mps.gov.cn/#/query/webSearch?code=1",
                SiteSettingRules.psbLink("示例公网安备1号", "https://beian.mps.gov.cn/#/query/webSearch?code=1"));
        assertEquals("", SiteSettingRules.psbLink("示例公网安备号", ""));

        assertNull(SiteSettingRules.checkPsb("", ""));
        assertNull(SiteSettingRules.checkPsb("示例公网安备00000000000001号", ""));
        assertNotNull(SiteSettingRules.checkPsb("a".repeat(65), ""));
        assertEquals(SiteSettingRules.ICP_LINK_ERROR, SiteSettingRules.checkPsb("示例", "data:text/html,x"));
    }
}
