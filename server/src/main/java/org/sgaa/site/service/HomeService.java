package org.sgaa.site.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.sgaa.article.dto.ArticleDto;
import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.rule.ArticleRules;
import org.sgaa.article.rule.HotRanking;
import org.sgaa.article.service.ArticleQueryService;
import org.sgaa.common.PageResult;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.text.TextRules;
import org.sgaa.event.dto.EventDto;
import org.sgaa.event.entity.Event;
import org.sgaa.event.mapper.EventMapper;
import org.sgaa.event.service.EventQueryService;
import org.sgaa.interaction.dto.GuestbookDto;
import org.sgaa.interaction.entity.GuestbookPost;
import org.sgaa.interaction.mapper.GuestbookPostMapper;
import org.sgaa.interaction.rule.InteractionRules;
import org.sgaa.interaction.service.GuestbookService;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.rule.MemberStatusRules;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.member.service.MemberAuthService;
import org.sgaa.notify.entity.Notification;
import org.sgaa.notify.mapper.NotificationMapper;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.photo.dto.PhotoDto;
import org.sgaa.photo.entity.Photo;
import org.sgaa.photo.mapper.PhotoMapper;
import org.sgaa.photo.rule.PhotoRules;
import org.sgaa.photo.service.PhotoService;
import org.sgaa.site.dto.HomeDto;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.SiteSetting;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.SiteSettingMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.CategoryRules;
import org.sgaa.site.rule.HomeRules;
import org.sgaa.site.rule.SiteSettingRules;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 首页聚合查询（docs/plan/08-home.md、SPEC 4.1、4.10）。
 *
 * <p>复用已交付的文章、照片、活动与留言板查询逻辑，统一守住可见性与开关边界：
 * <ul>
 *   <li>未上架的文章 / 照片 / 活动、已下架的留言不返回；</li>
 *   <li>首页轮播关闭时不返回轮播活动；开启时仅返回勾选 showInBanner 且处于「报名中」的活动；</li>
 *   <li>全站公告仅返回 audience = all 的通知，绝不混入个人通知或后台通知；</li>
 *   <li>关闭「显示侧边栏统计」时 stats 为 null；开启时通过短时 Redis 缓存聚合 4 项计数；</li>
 *   <li>按当前登录会员的实时状态返回对应状态卡片，游客返回 guest。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HomeService {

    private static final String SITE_BIZ_TYPE = "site";
    private static final String EVENT_COVER_BIZ_TYPE = "event_cover";

    private final SiteSettingMapper siteSettings;
    private final CategoryMapper categories;
    private final UploadFileMapper uploadFiles;
    private final FileStorage storage;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    private final MemberMapper members;
    private final NotificationMapper notifications;
    private final ArticleMapper articles;
    private final PhotoMapper photos;
    private final EventMapper events;
    private final GuestbookPostMapper guestbookPosts;

    private final ArticleQueryService articleQuery;
    private final PhotoService photoService;
    private final EventQueryService eventQuery;
    private final GuestbookService guestbookService;
    private final HomeStatsCache statsCache;

    public HomeDto.Response home(MemberPrincipal me) {
        LocalDateTime now = LocalDateTime.now(clock);
        HomeDto.Profile profile = loadProfile();
        HomeDto.ViewerStatus viewerStatus = loadViewerStatus(me, profile);
        HomeDto.Banner banner = loadBanner(now);
        List<HomeDto.Announcement> announcements = loadAnnouncements();

        ArticleDto.Card pinnedArticle = articleQuery.topPinned();
        List<ArticleDto.Category> articleCategories = articleQuery.categories();
        PageResult<ArticleDto.Card> articlePage = articleQuery.page(null, null, null, false, 1,
                HomeRules.HOME_ARTICLE_LIMIT);
        List<HomeDto.HotArticle> hotArticles = articleQuery.hot(HotRanking.HOT_LIMIT).stream()
                .map(card -> new HomeDto.HotArticle(card, ArticleRules.hotScore(
                        card.viewCount(), card.likeCount(), card.favoriteCount(), card.commentCount())))
                .toList();

        List<EventDto.Item> upcomingEvents = eventQuery.upcoming(HomeRules.UPCOMING_EVENT_LIMIT);
        List<PhotoDto.PublicItem> featuredPhotos = photoService.page(null, 1, HomeRules.FEATURED_PHOTO_LIMIT).records();
        List<HomeDto.GuestbookExcerpt> latestGuestbook = loadLatestGuestbook();
        HomeDto.Stats stats = profile.showStats() ? loadStats() : null;

        return new HomeDto.Response(
                profile,
                viewerStatus,
                banner,
                announcements,
                pinnedArticle,
                articleCategories,
                articlePage.records(),
                articlePage.total(),
                hotArticles,
                upcomingEvents,
                featuredPhotos,
                latestGuestbook,
                stats);
    }

    private HomeDto.Profile loadProfile() {
        JsonNode node = readJson(SiteSettingRules.KEY_PROFILE);
        String siteName = text(node, "siteName", HomeRules.DEFAULT_SITE_NAME);
        if (TextRules.isBlank(siteName)) {
            siteName = HomeRules.DEFAULT_SITE_NAME;
        }
        String slogan = text(node, "slogan", "");
        String intro = text(node, "intro", "");
        String secretaryEmail = text(node, "secretaryEmail", "");
        String reviewEtaText = text(node, "reviewEtaText", HomeRules.DEFAULT_REVIEW_ETA);
        if (TextRules.isBlank(reviewEtaText)) {
            reviewEtaText = HomeRules.DEFAULT_REVIEW_ETA;
        }
        boolean showStats = HomeRules.shouldShowStats(boolOrNull(node, "showStats"));
        return new HomeDto.Profile(siteName, slogan, intro, secretaryEmail, reviewEtaText, showStats);
    }

    private HomeDto.ViewerStatus loadViewerStatus(MemberPrincipal me, HomeDto.Profile profile) {
        if (me == null) {
            return HomeDto.ViewerStatus.guest();
        }
        Member m = members.selectById(me.id());
        if (m == null) {
            return HomeDto.ViewerStatus.guest();
        }
        String role = HomeRules.viewerRole(m.getStatus());
        if (HomeRules.ROLE_GUEST.equals(role)) {
            return HomeDto.ViewerStatus.guest();
        }
        String nickname = TextRules.isBlank(m.getNickname()) ? m.getRealName() : m.getNickname();
        String displayName = MemberAuthService.displayName(nickname, m.getGradYear());
        return switch (role) {
            case MemberStatusRules.PENDING -> new HomeDto.ViewerStatus(
                    role, displayName, nickname, m.getGradYear(), m.getMajor(),
                    m.getSubmittedAt(), null, profile.reviewEtaText(), null);
            case MemberStatusRules.REJECTED -> new HomeDto.ViewerStatus(
                    role, displayName, nickname, m.getGradYear(), m.getMajor(),
                    m.getSubmittedAt(), m.getRejectReason(), null, null);
            case MemberStatusRules.DISABLED -> new HomeDto.ViewerStatus(
                    role, displayName, nickname, m.getGradYear(), m.getMajor(),
                    null, null, null, profile.secretaryEmail());
            case MemberStatusRules.APPROVED -> new HomeDto.ViewerStatus(
                    role, displayName, nickname, m.getGradYear(), m.getMajor(),
                    null, null, null, null);
            default -> HomeDto.ViewerStatus.guest();
        };
    }

    private HomeDto.Banner loadBanner(LocalDateTime now) {
        JsonNode node = readJson(SiteSettingRules.KEY_BANNER);
        boolean enabled = bool(node, "enabled", true);
        String style = HomeRules.normalizeBannerStyle(text(node, "style", SiteSettingRules.STYLE_TICKER));
        int autoplaySeconds = HomeRules.clampAutoplaySeconds(intOrNull(node, "autoplaySeconds"));
        String headlinePrefix = text(node, "headlinePrefix", HomeRules.DEFAULT_HEADLINE_PREFIX);
        if (TextRules.isBlank(headlinePrefix)) {
            headlinePrefix = HomeRules.DEFAULT_HEADLINE_PREFIX;
        }
        String defaultCoverUrl = resolveFileUrl(longOrNull(node, "bannerFileId"), SITE_BIZ_TYPE);
        if (!enabled) {
            return new HomeDto.Banner(false, style, autoplaySeconds, headlinePrefix, defaultCoverUrl, List.of());
        }

        List<Event> candidates = events.selectList(new LambdaQueryWrapper<Event>()
                .select(Event.class, field -> !"content_html".equals(field.getColumn()))
                .eq(Event::getShowInBanner, true)
                .eq(Event::getStatus, "published")
                .ge(Event::getEndTime, now)
                .ge(Event::getRegDeadline, now)
                .orderByAsc(Event::getStartTime)
                .orderByAsc(Event::getId));
        List<Event> eligible = candidates.stream()
                .filter(e -> HomeRules.isBannerEligible(e.getShowInBanner(), e.getStatus(), e.getEndTime(),
                        e.getRegDeadline(), n(e.getCapacity()), n(e.getRegisteredCount()), now))
                .limit(HomeRules.BANNER_EVENT_LIMIT)
                .toList();
        if (eligible.isEmpty()) {
            return new HomeDto.Banner(true, style, autoplaySeconds, headlinePrefix, defaultCoverUrl, List.of());
        }

        Map<Long, String> categoryNames = eventCategoryNames();
        Map<Long, UploadFile> covers = filesById(eligible.stream().map(Event::getCoverFileId).toList());
        List<HomeDto.BannerEvent> items = eligible.stream().map(e -> {
            UploadFile cover = e.getCoverFileId() == null ? null : covers.get(e.getCoverFileId());
            if (cover != null && !EVENT_COVER_BIZ_TYPE.equals(cover.getBizType())) {
                cover = null;
            }
            String coverUrl = cover == null ? null : storage.publicUrl(cover.getPath());
            String coverThumbUrl = cover == null ? null
                    : (TextRules.isBlank(cover.getThumbPath()) ? coverUrl : storage.publicUrl(cover.getThumbPath()));
            return new HomeDto.BannerEvent(
                    e.getId(),
                    e.getTitle(),
                    e.getCategoryId() == null ? null : categoryNames.get(e.getCategoryId()),
                    HomeRules.bannerNoticeText(e.getBannerNotice(), e.getSummary(), e.getTitle()),
                    e.getLocation(),
                    e.getStartTime(),
                    e.getEndTime(),
                    e.getRegDeadline(),
                    n(e.getCapacity()),
                    n(e.getRegisteredCount()),
                    coverUrl,
                    coverThumbUrl);
        }).toList();

        return new HomeDto.Banner(true, style, autoplaySeconds, headlinePrefix, defaultCoverUrl, items);
    }

    private List<HomeDto.Announcement> loadAnnouncements() {
        return notifications.selectList(new LambdaQueryWrapper<Notification>()
                        .eq(Notification::getAudience, NotificationService.AUDIENCE_ALL)
                        .orderByDesc(Notification::getCreateTime)
                        .orderByDesc(Notification::getId)
                        .last("LIMIT " + HomeRules.ANNOUNCEMENT_LIMIT))
                .stream()
                .map(n -> new HomeDto.Announcement(n.getId(), n.getTitle(), n.getContent(), n.getLink(),
                        n.getCreateTime()))
                .toList();
    }

    private List<HomeDto.GuestbookExcerpt> loadLatestGuestbook() {
        List<GuestbookDto.PostItem> rows = guestbookService.page(null, null, 1, HomeRules.GUESTBOOK_LIMIT).records();
        return rows.stream()
                .map(p -> new HomeDto.GuestbookExcerpt(
                        p.id(), p.categoryName(), p.authorName(), p.authorAvatarUrl(), p.staff(), p.content(),
                        p.commentCount(), p.createTime()))
                .toList();
    }

    private HomeDto.Stats loadStats() {
        return statsCache.getOrLoad(() -> {
            long approvedMembers = members.selectCount(new LambdaQueryWrapper<Member>()
                    .eq(Member::getStatus, MemberStatusRules.APPROVED));
            long publishedPhotos = photos.selectCount(new LambdaQueryWrapper<Photo>()
                    .eq(Photo::getStatus, PhotoRules.STATUS_PUBLISHED));
            long publishedArticles = articles.selectCount(new LambdaQueryWrapper<Article>()
                    .eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED));
            long approvedGuestbook = guestbookPosts.selectCount(new LambdaQueryWrapper<GuestbookPost>()
                    .eq(GuestbookPost::getStatus, InteractionRules.STATUS_APPROVED));
            return new HomeDto.Stats(approvedMembers, publishedPhotos, publishedArticles, approvedGuestbook);
        });
    }

    private Map<Long, String> eventCategoryNames() {
        return categories.selectList(new LambdaQueryWrapper<Category>()
                        .eq(Category::getScope, CategoryRules.SCOPE_EVENT))
                .stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
    }

    private Map<Long, UploadFile> filesById(Collection<Long> ids) {
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) {
            return Map.of();
        }
        return new HashMap<>(uploadFiles.selectByIds(wanted).stream()
                .collect(Collectors.toMap(UploadFile::getId, Function.identity())));
    }

    private String resolveFileUrl(Long fileId, String expectedBizType) {
        if (fileId == null) {
            return null;
        }
        UploadFile file = uploadFiles.selectById(fileId);
        if (file == null || !expectedBizType.equals(file.getBizType())) {
            return null;
        }
        return storage.publicUrl(file.getPath());
    }

    private JsonNode readJson(String key) {
        SiteSetting setting = siteSettings.selectOne(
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
        return TextRules.trim(node.get(field).asString());
    }

    private static boolean bool(JsonNode node, String field, boolean fallback) {
        Boolean v = boolOrNull(node, field);
        return v == null ? fallback : v;
    }

    private static Boolean boolOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        return node.get(field).asBoolean();
    }

    private static Integer intOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        return node.get(field).asInt();
    }

    private static Long longOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull() || !node.get(field).isIntegralNumber()) {
            return null;
        }
        return node.get(field).asLong();
    }

    private static int n(Integer value) {
        return value == null ? 0 : value;
    }
}
