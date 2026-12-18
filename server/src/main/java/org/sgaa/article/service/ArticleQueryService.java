package org.sgaa.article.service;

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
import org.sgaa.article.entity.ArticleFavorite;
import org.sgaa.article.entity.ArticleLike;
import org.sgaa.article.mapper.ArticleFavoriteMapper;
import org.sgaa.article.mapper.ArticleLikeMapper;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.rule.ArticleRules;
import org.sgaa.article.rule.HotRanking;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.common.text.TextRules;
import org.sgaa.member.rule.InteractionAccess;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.CategoryRules;
import org.sgaa.site.service.SiteSettingService;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

/**
 * 前台文章查询（docs/spec/SPEC.md 4.3 节）。只返回已上架（published）的文章：未上架、不存在的一律 404，
 * 不区分两者，避免被用来探测草稿（AGENTS.md 3.2“未上架的文章不得出现在非管理员可访问的任何接口返回中”）。
 */
@Service
@RequiredArgsConstructor
public class ArticleQueryService {

    /** 前台每页条数上限：手机端规范第 8 节建议每页 10 到 20 条。 */
    public static final int MAX_PAGE_SIZE = 20;

    private final ArticleMapper articles;
    private final ArticleLikeMapper likes;
    private final ArticleFavoriteMapper favorites;
    private final CategoryMapper categories;
    private final UploadFileMapper files;
    private final SiteSettingService siteSettings;
    private final ArticleContent content;

    /**
     * 列表：置顶在前，其余按发布时间从新到旧。
     *
     * @param favoritesOnly 只看“我的收藏”，仅限认证会员（member.rule.InteractionAccess）
     */
    public PageResult<ArticleDto.Card> page(MemberPrincipal viewer, Long categoryId, String keyword,
            boolean favoritesOnly, long page, long size) {
        if (favoritesOnly) {
            ErrorCode denial = InteractionAccess.denial(viewer == null ? null : viewer.status());
            if (denial != null) {
                throw new BizException(denial);
            }
        }
        // 转义 % _ \，关键词按字面匹配，不能用通配符一次拉出全部文章
        String kw = TextRules.escapeLike(ArticleRules.normalizeKeyword(keyword));
        LambdaQueryWrapper<Article> query = listColumns()
                .eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED)
                .eq(categoryId != null, Article::getCategoryId, categoryId)
                .and(!kw.isEmpty(), w -> w.like(Article::getTitle, kw).or().like(Article::getSummary, kw))
                // viewer.id() 是 long，拼进子查询不会被注入
                .inSql(favoritesOnly, Article::getId,
                        favoritesOnly ? "SELECT article_id FROM article_favorite WHERE member_id = " + viewer.id() : "")
                .orderByDesc(Article::getPinned)
                .orderByDesc(Article::getPublishedAt)
                .orderByDesc(Article::getId);
        Page<Article> result = articles.selectPage(new Page<>(page, Math.min(size, MAX_PAGE_SIZE)), query);
        return new PageResult<>(toCards(result.getRecords()), result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 前台筛选栏：启用的文章分类，按排序值。 */
    public List<ArticleDto.Category> categories() {
        return categories.selectList(new LambdaQueryWrapper<Category>()
                        .eq(Category::getScope, CategoryRules.SCOPE_ARTICLE)
                        .eq(Category::getStatus, CategoryRules.STATUS_ENABLED)
                        .orderByAsc(Category::getSort)
                        .orderByAsc(Category::getId))
                .stream().map(c -> new ArticleDto.Category(c.getId(), c.getName())).toList();
    }

    /** 置顶焦点文章：最新发布的已上架置顶文章，没有时返回 null（SPEC 4.1）。 */
    public ArticleDto.Card topPinned() {
        Article found = articles.selectOne(listColumns()
                .eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED)
                .eq(Article::getPinned, true)
                .orderByDesc(Article::getPublishedAt)
                .orderByDesc(Article::getId)
                .last("LIMIT 1"));
        return found == null ? null : toCards(List.of(found)).getFirst();
    }

    /** 热门文章：已上架文章按热度降序取前 limit 篇，同分时发布时间较新的在前（SPEC 4.1）。 */
    public List<ArticleDto.Card> hot(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        List<Article> published = articles.selectList(listColumns().eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED));
        List<Article> ranked = HotRanking.rank(published, ArticleQueryService::hotScore, Article::getPublishedAt, limit);
        return toCards(ranked);
    }

    public ArticleDto.Detail detail(long id, MemberPrincipal viewer) {
        Article article = articles.selectById(id);
        if (article == null || !ArticleRules.STATUS_PUBLISHED.equals(article.getStatus())) {
            throw BizException.notFound();
        }
        ArticleDto.Card card = toCards(List.of(article)).getFirst();

        boolean liked = false;
        boolean favorited = false;
        if (viewer != null) {
            liked = likes.exists(new LambdaQueryWrapper<ArticleLike>()
                    .eq(ArticleLike::getArticleId, id).eq(ArticleLike::getMemberId, viewer.id()));
            favorited = favorites.exists(new LambdaQueryWrapper<ArticleFavorite>()
                    .eq(ArticleFavorite::getArticleId, id).eq(ArticleFavorite::getMemberId, viewer.id()));
        }

        boolean rich = ArticleRules.TYPE_RICH.equals(article.getType());
        String html = rich ? content.toOutput(article.getContentHtml()) : null;
        String wechatUrl = rich ? null : article.getWechatUrl();

        List<Article> published = articles.selectList(listColumns().eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED));
        List<Article> related = HotRanking.related(article, published, Article::getId, Article::getCategoryId,
                ArticleQueryService::hotScore, Article::getPublishedAt, HotRanking.RELATED_LIMIT);

        return new ArticleDto.Detail(card, html, wechatUrl, new ArticleDto.Viewer(liked, favorited),
                neighbor(article, true), neighbor(article, false), toCards(related), wechatQrUrl());
    }

    /** 已上架的文章；不存在或未上架时 404。点赞、收藏、评论、阅读计数前都先过这一步。 */
    public Article requirePublished(long id) {
        Article article = articles.selectOne(listColumns().eq(Article::getId, id));
        if (article == null || !ArticleRules.STATUS_PUBLISHED.equals(article.getStatus())) {
            throw BizException.notFound();
        }
        return article;
    }

    /** 按指定顺序返回已上架文章卡片（个人中心「我的收藏」复用，过滤未上架文章）。 */
    public List<ArticleDto.Card> cardsByIds(List<Long> orderedIds) {
        if (orderedIds == null || orderedIds.isEmpty()) {
            return List.of();
        }
        List<Article> rows = articles.selectList(listColumns()
                .in(Article::getId, orderedIds)
                .eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED));
        Map<Long, Article> byId = rows.stream().collect(Collectors.toMap(Article::getId, Function.identity()));
        List<Article> ordered = orderedIds.stream().map(byId::get).filter(Objects::nonNull).toList();
        return toCards(ordered);
    }

    /** 列表、卡片用的列：除正文外的全部列（正文可能很长，只在详情读取）。 */
    private static LambdaQueryWrapper<Article> listColumns() {
        return new LambdaQueryWrapper<Article>().select(Article.class, f -> !"content_html".equals(f.getColumn()));
    }

    /**
     * 上一篇（older = true）为发布时间更早的一篇，下一篇为更晚的一篇；两种类型合并排序，同一时刻按 id。
     */
    private ArticleDto.Neighbor neighbor(Article current, boolean older) {
        LocalDateTime at = current.getPublishedAt();
        if (at == null) {
            return null;
        }
        long id = current.getId();
        LambdaQueryWrapper<Article> query = new LambdaQueryWrapper<Article>()
                .select(Article::getId, Article::getTitle)
                .eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED);
        if (older) {
            query.and(w -> w.lt(Article::getPublishedAt, at)
                            .or(o -> o.eq(Article::getPublishedAt, at).lt(Article::getId, id)))
                    .orderByDesc(Article::getPublishedAt).orderByDesc(Article::getId);
        } else {
            query.and(w -> w.gt(Article::getPublishedAt, at)
                            .or(o -> o.eq(Article::getPublishedAt, at).gt(Article::getId, id)))
                    .orderByAsc(Article::getPublishedAt).orderByAsc(Article::getId);
        }
        query.last("LIMIT 1");
        Article found = articles.selectOne(query);
        return found == null ? null : new ArticleDto.Neighbor(found.getId(), found.getTitle());
    }

    private String wechatQrUrl() {
        Long fileId = siteSettings.wechatQrFileId();
        return fileId == null ? null : content.url(files.selectById(fileId));
    }

    List<ArticleDto.Card> toCards(List<Article> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, String> categoryNames = categoryNames(rows.stream().map(Article::getCategoryId).toList());
        Map<Long, UploadFile> covers = filesById(rows.stream().map(Article::getCoverFileId).toList());
        return rows.stream().map(a -> {
            UploadFile cover = a.getCoverFileId() == null ? null : covers.get(a.getCoverFileId());
            return new ArticleDto.Card(a.getId(), a.getType(), a.getTitle(), a.getSummary(), a.getCategoryId(),
                    a.getCategoryId() == null ? null : categoryNames.get(a.getCategoryId()), a.getAuthorName(),
                    content.url(cover), content.thumbUrl(cover), a.getPublishedAt(), a.getReadMinutes(),
                    Boolean.TRUE.equals(a.getPinned()), n(a.getViewCount()), n(a.getLikeCount()),
                    n(a.getFavoriteCount()), n(a.getCommentCount()));
        }).toList();
    }

    private Map<Long, String> categoryNames(Collection<Long> ids) {
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) {
            return Map.of();
        }
        // 停用的分类照样显示名称：停用后不能再选，已有内容保留
        return categories.selectByIds(wanted).stream().collect(Collectors.toMap(Category::getId, Category::getName));
    }

    private Map<Long, UploadFile> filesById(Collection<Long> ids) {
        List<Long> wanted = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) {
            return Map.of();
        }
        return new HashMap<>(files.selectByIds(wanted).stream()
                .collect(Collectors.toMap(UploadFile::getId, Function.identity())));
    }

    static long hotScore(Article a) {
        return ArticleRules.hotScore(n(a.getViewCount()), n(a.getLikeCount()), n(a.getFavoriteCount()),
                n(a.getCommentCount()));
    }

    static int n(Integer value) {
        return value == null ? 0 : value;
    }
}
