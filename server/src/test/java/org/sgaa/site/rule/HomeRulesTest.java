package org.sgaa.site.rule;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class HomeRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 10, 0);

    @Test
    void normalizeBannerStyleFallsBackToTicker() {
        assertEquals(SiteSettingRules.STYLE_BANNER, HomeRules.normalizeBannerStyle("banner"));
        assertEquals(SiteSettingRules.STYLE_BANNER, HomeRules.normalizeBannerStyle(" banner "));
        assertEquals(SiteSettingRules.STYLE_TICKER, HomeRules.normalizeBannerStyle("ticker"));
        assertEquals(SiteSettingRules.STYLE_TICKER, HomeRules.normalizeBannerStyle("unknown"));
        assertEquals(SiteSettingRules.STYLE_TICKER, HomeRules.normalizeBannerStyle(null));
    }

    @Test
    void clampAutoplaySecondsRespectsBoundsAndDefault() {
        assertEquals(HomeRules.DEFAULT_AUTOPLAY_SECONDS, HomeRules.clampAutoplaySeconds(null));
        assertEquals(SiteSettingRules.AUTOPLAY_MIN, HomeRules.clampAutoplaySeconds(0));
        assertEquals(SiteSettingRules.AUTOPLAY_MIN, HomeRules.clampAutoplaySeconds(1));
        assertEquals(5, HomeRules.clampAutoplaySeconds(5));
        assertEquals(SiteSettingRules.AUTOPLAY_MAX, HomeRules.clampAutoplaySeconds(60));
    }

    @Test
    void bannerEligibilityRequiresFlagAndOpenPhase() {
        LocalDateTime futureEnd = NOW.plusDays(5);
        LocalDateTime futureDeadline = NOW.plusDays(3);

        assertTrue(HomeRules.isBannerEligible(true, "published", futureEnd, futureDeadline, 20, 19, NOW));
        assertTrue(HomeRules.isBannerEligible(true, "published", futureEnd, futureDeadline, 0, 100, NOW));

        assertFalse(HomeRules.isBannerEligible(false, "published", futureEnd, futureDeadline, 20, 0, NOW));
        assertFalse(HomeRules.isBannerEligible(null, "published", futureEnd, futureDeadline, 20, 0, NOW));
        assertFalse(HomeRules.isBannerEligible(true, "unpublished", futureEnd, futureDeadline, 20, 0, NOW));
        assertFalse(HomeRules.isBannerEligible(true, "closed", futureEnd, futureDeadline, 20, 0, NOW));
        assertFalse(HomeRules.isBannerEligible(true, "published", futureEnd, futureDeadline, 20, 20, NOW));
        assertFalse(HomeRules.isBannerEligible(true, "published", futureEnd, NOW.minusMinutes(1), 20, 0, NOW));
        assertFalse(HomeRules.isBannerEligible(true, "published", NOW.minusMinutes(1), futureDeadline, 20, 0, NOW));
    }

    @Test
    void viewerRoleMapsKnownStatusesAndDefaultsToGuest() {
        assertEquals("guest", HomeRules.viewerRole(null));
        assertEquals("guest", HomeRules.viewerRole("unknown"));
        assertEquals("pending", HomeRules.viewerRole("pending"));
        assertEquals("rejected", HomeRules.viewerRole("rejected"));
        assertEquals("disabled", HomeRules.viewerRole("disabled"));
        assertEquals("approved", HomeRules.viewerRole("approved"));
    }

    @Test
    void shouldShowStatsDefaultsToTrue() {
        assertTrue(HomeRules.shouldShowStats(null));
        assertTrue(HomeRules.shouldShowStats(true));
        assertFalse(HomeRules.shouldShowStats(false));
    }

    @Test
    void bannerNoticeTextFallsBackFromNoticeToSummaryToTitle() {
        assertEquals("早鸟报名中", HomeRules.bannerNoticeText(" 早鸟报名中 ", "摘要", "标题"));
        assertEquals("摘要", HomeRules.bannerNoticeText("  ", " 摘要 ", "标题"));
        assertEquals("标题", HomeRules.bannerNoticeText(null, "", " 标题 "));
    }
}
