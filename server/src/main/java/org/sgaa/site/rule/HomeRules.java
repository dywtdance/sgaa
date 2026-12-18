package org.sgaa.site.rule;

import java.time.Duration;
import java.time.LocalDateTime;

import org.sgaa.common.text.TextRules;
import org.sgaa.event.rule.EventPhase;
import org.sgaa.event.rule.EventPhaseResolver;
import org.sgaa.member.rule.MemberStatusRules;

/**
 * 首页聚合的纯业务规则（SPEC 2.1、4.1、4.4、4.10）。
 * 不依赖 Spring、数据库与当前时间，所有规则均可通过单元测试直接验证。
 */
public final class HomeRules {

    public static final int HOME_ARTICLE_LIMIT = 10;
    public static final int UPCOMING_EVENT_LIMIT = 4;
    public static final int FEATURED_PHOTO_LIMIT = 4;
    public static final int ANNOUNCEMENT_LIMIT = 5;
    public static final int GUESTBOOK_LIMIT = 4;
    public static final int BANNER_EVENT_LIMIT = 8;

    public static final String STATS_CACHE_KEY = "sgaa:home:stats";
    public static final Duration STATS_CACHE_TTL = Duration.ofSeconds(60);

    public static final String DEFAULT_SITE_NAME = "SGAA 校友会";
    public static final String DEFAULT_REVIEW_ETA = "一般在 1–2 个工作日内完成审核";
    public static final String DEFAULT_HEADLINE_PREFIX = "校友活动快讯";
    public static final int DEFAULT_AUTOPLAY_SECONDS = 4;

    public static final String ROLE_GUEST = "guest";

    private HomeRules() {
    }

    /** 首页轮播样式：非法或为空时回落到滚动消息条 ticker。 */
    public static String normalizeBannerStyle(String style) {
        String trimmed = TextRules.trim(style);
        return SiteSettingRules.STYLE_BANNER.equals(trimmed)
                ? SiteSettingRules.STYLE_BANNER
                : SiteSettingRules.STYLE_TICKER;
    }

    /** 自动轮播间隔秒数：缺失时用默认值，越界时钳制到 2–30 秒。 */
    public static int clampAutoplaySeconds(Integer seconds) {
        if (seconds == null) {
            return DEFAULT_AUTOPLAY_SECONDS;
        }
        if (seconds < SiteSettingRules.AUTOPLAY_MIN) {
            return SiteSettingRules.AUTOPLAY_MIN;
        }
        return Math.min(seconds, SiteSettingRules.AUTOPLAY_MAX);
    }

    /**
     * 活动是否可出现在首页轮播中（SPEC 4.1、4.4）：
     * 必须勾选了「加入首页轮播」（showInBanner）且实时状态处于「报名中」（OPEN）。
     */
    public static boolean isBannerEligible(Boolean showInBanner, String status, LocalDateTime endTime,
            LocalDateTime regDeadline, int capacity, int registeredCount, LocalDateTime now) {
        if (!Boolean.TRUE.equals(showInBanner)) {
            return false;
        }
        return EventPhaseResolver.resolve(status, endTime, regDeadline, capacity, registeredCount, now)
                == EventPhase.OPEN;
    }

    /** 前台首页访客角色：未登录或无法识别的状态统一按游客处理。 */
    public static String viewerRole(String memberStatus) {
        if (memberStatus == null) {
            return ROLE_GUEST;
        }
        return switch (memberStatus) {
            case MemberStatusRules.PENDING,
                    MemberStatusRules.APPROVED,
                    MemberStatusRules.REJECTED,
                    MemberStatusRules.DISABLED -> memberStatus;
            default -> ROLE_GUEST;
        };
    }

    /** 首页侧边栏统计开关：未显式关闭时默认开启。 */
    public static boolean shouldShowStats(Boolean showStats) {
        return showStats == null || showStats;
    }

    /** 轮播活动文案：优先使用后台填写的 bannerNotice，否则回落到摘要或活动标题。 */
    public static String bannerNoticeText(String bannerNotice, String summary, String title) {
        String notice = TextRules.trim(bannerNotice);
        if (!notice.isEmpty()) {
            return notice;
        }
        String sum = TextRules.trim(summary);
        if (!sum.isEmpty()) {
            return sum;
        }
        return TextRules.trim(title);
    }
}
