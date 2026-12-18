package org.sgaa.article.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.sgaa.article.dto.AdminArticleDto;
import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.rule.ArticleRules;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.file.FileUrlCodec;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.site.dto.AdminCategoryDto;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.CategoryRules;
import org.sgaa.site.service.AdminCategoryService;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 后台文章管理（菜单 ArticleList；权限 article:view / article:edit / article:publish，docs/spec/SPEC.md 4.12 第 4 项）。
 *
 * <ul>
 *   <li>保存只改内容，新文章一律是下架草稿；上架、下架、置顶另走接口，需要 article:publish。</li>
 *   <li>正文保存前清洗并把本站图片换成占位符，输出前再换回并清洗（{@link ArticleContent}）。</li>
 *   <li>分类复用第 04 步的分类表：只能选文章分类；停用的分类不能新选，已经选了的文章保存时保留。</li>
 *   <li>首次上架时写 published_at，之后下架再上架不改，上一篇 / 下一篇按它排序（docs/database.md 4.4）。</li>
 *   <li>每次新建、修改、上下架、置顶都写 sys_operation_log（模块 article）。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminArticleService {

    static final String COVER_BIZ_TYPE = "article_cover";
    static final String CONTENT_BIZ_TYPE = "article_content";
    public static final String CONTENT_IMAGE_ERROR = "正文图片不存在或用途不符，请重新上传";
    /** 摘要留空时从正文截取的字数。 */
    static final int AUTO_SUMMARY_LENGTH = 120;

    private final ArticleMapper articles;
    private final CategoryMapper categories;
    private final UploadFileMapper files;
    private final AdminCategoryService categoryService;
    private final ArticleContent content;
    private final OperationLogService operationLog;
    private final Clock clock;

    public PageResult<AdminArticleDto.Item> page(String type, String status, Long categoryId, String keyword,
            long page, long size) {
        String t = TextRules.trim(type);
        String st = TextRules.trim(status);
        if (!t.isEmpty()) {
            require(ArticleRules.checkType(t));
        }
        if (!st.isEmpty() && !ArticleRules.STATUSES.contains(st)) {
            throw BizException.badRequest("请选择有效的上架状态");
        }
        // 转义 % _ \，关键词按字面匹配，不能用通配符一次拉出全部文章
        String kw = TextRules.escapeLike(ArticleRules.normalizeKeyword(keyword));
        Page<Article> result = articles.selectPage(new Page<>(page, size), new LambdaQueryWrapper<Article>()
                .select(Article.class, f -> !"content_html".equals(f.getColumn()))
                .eq(!t.isEmpty(), Article::getType, t)
                .eq(!st.isEmpty(), Article::getStatus, st)
                .eq(categoryId != null, Article::getCategoryId, categoryId)
                .and(!kw.isEmpty(), w -> w.like(Article::getTitle, kw).or().like(Article::getAuthorName, kw))
                .orderByDesc(Article::getUpdateTime)
                .orderByDesc(Article::getId));
        List<Article> rows = result.getRecords();
        Map<Long, String> names = categoryNames();
        Map<Long, UploadFile> covers = new LinkedHashMap<>();
        List<Long> coverIds = rows.stream().map(Article::getCoverFileId).filter(Objects::nonNull).distinct().toList();
        if (!coverIds.isEmpty()) {
            files.selectByIds(coverIds).forEach(f -> covers.put(f.getId(), f));
        }
        List<AdminArticleDto.Item> items = rows.stream().map(a -> new AdminArticleDto.Item(a.getId(), a.getType(),
                a.getTitle(), a.getCategoryId(), names.get(a.getCategoryId()), a.getAuthorName(),
                content.thumbUrl(covers.get(a.getCoverFileId())), Boolean.TRUE.equals(a.getPinned()), a.getStatus(),
                a.getPublishedAt(), n(a.getViewCount()), n(a.getLikeCount()), n(a.getFavoriteCount()),
                n(a.getCommentCount()), a.getCreateTime(), a.getUpdateTime())).toList();
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public AdminArticleDto.Detail detail(long id) {
        return toDetail(mustExist(id));
    }

    /** 编辑页的分类下拉：全部文章分类（含停用，前端标出且不可新选），复用第 04 步的分类服务。 */
    public List<AdminCategoryDto.Item> categories() {
        return categoryService.list(CategoryRules.SCOPE_ARTICLE, null, null);
    }

    /** 预览：按保存、输出两次清洗后的结果，与前台看到的完全一致。 */
    public AdminArticleDto.PreviewResult preview(String html) {
        String output = content.toOutput(content.toStorage(html));
        return new AdminArticleDto.PreviewResult(output, ArticleRules.estimateReadMinutes(output));
    }

    @Transactional
    public AdminArticleDto.Detail create(AdminPrincipal me, AdminArticleDto.SaveRequest req, ClientInfo client) {
        Prepared p = prepare(req, null);
        Article entity = new Article();
        p.applyTo(entity);
        entity.setPinned(false);
        entity.setStatus(ArticleRules.STATUS_UNPUBLISHED);
        articles.insert(entity);
        operationLog.record(me.id(), "article", "create", "article", entity.getId(), p.logDetail(), client);
        log.info("新建文章 id={} type={}", entity.getId(), p.type);
        return detail(entity.getId());
    }

    @Transactional
    public AdminArticleDto.Detail update(AdminPrincipal me, long id, AdminArticleDto.SaveRequest req,
            ClientInfo client) {
        Article existing = mustExist(id);
        Prepared p = prepare(req, existing);
        articles.update(null, new LambdaUpdateWrapper<Article>()
                .set(Article::getType, p.type)
                .set(Article::getTitle, p.title)
                .set(Article::getSummary, p.summary)
                .set(Article::getCategoryId, p.categoryId)
                .set(Article::getCoverFileId, p.coverFileId)
                .set(Article::getAuthorName, p.authorName)
                .set(Article::getWechatUrl, p.wechatUrl)
                .set(Article::getContentHtml, p.contentHtml)
                .set(Article::getReadMinutes, p.readMinutes)
                .set(Article::getUpdateUser, OperatorContext.adminUserId())
                .set(Article::getUpdateTime, LocalDateTime.now(clock))
                .eq(Article::getId, id));
        operationLog.record(me.id(), "article", "update", "article", id, p.logDetail(), client);
        log.info("修改文章 id={} type={}", id, p.type);
        return detail(id);
    }

    @Transactional
    public AdminArticleDto.Detail publish(AdminPrincipal me, long id, ClientInfo client) {
        Article existing = mustExist(id);
        if (ArticleRules.STATUS_PUBLISHED.equals(existing.getStatus())) {
            return toDetail(existing);
        }
        // 草稿可能是规则收紧前保存的：上架前按当前规则再核对一次
        require(ArticleRules.checkWechatUrl(existing.getType(), existing.getWechatUrl()));
        require(ArticleRules.checkContent(existing.getType(), existing.getContentHtml()));
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime publishedAt = existing.getPublishedAt() == null ? now : existing.getPublishedAt();
        articles.update(null, new LambdaUpdateWrapper<Article>()
                .set(Article::getStatus, ArticleRules.STATUS_PUBLISHED)
                .set(Article::getPublishedAt, publishedAt)
                .set(Article::getUpdateUser, OperatorContext.adminUserId())
                .set(Article::getUpdateTime, now)
                .eq(Article::getId, id));
        operationLog.record(me.id(), "article", "publish", "article", id,
                Map.of("title", existing.getTitle(), "firstPublish", existing.getPublishedAt() == null), client);
        log.info("上架文章 id={}", id);
        return detail(id);
    }

    @Transactional
    public AdminArticleDto.Detail unpublish(AdminPrincipal me, long id, ClientInfo client) {
        Article existing = mustExist(id);
        if (ArticleRules.STATUS_UNPUBLISHED.equals(existing.getStatus())) {
            return toDetail(existing);
        }
        articles.update(null, new LambdaUpdateWrapper<Article>()
                .set(Article::getStatus, ArticleRules.STATUS_UNPUBLISHED)
                .set(Article::getUpdateUser, OperatorContext.adminUserId())
                .set(Article::getUpdateTime, LocalDateTime.now(clock))
                .eq(Article::getId, id));
        operationLog.record(me.id(), "article", "unpublish", "article", id, Map.of("title", existing.getTitle()), client);
        log.info("下架文章 id={}", id);
        return detail(id);
    }

    @Transactional
    public AdminArticleDto.Detail pin(AdminPrincipal me, long id, boolean pinned, ClientInfo client) {
        Article existing = mustExist(id);
        if (Boolean.TRUE.equals(existing.getPinned()) == pinned) {
            return toDetail(existing);
        }
        articles.update(null, new LambdaUpdateWrapper<Article>()
                .set(Article::getPinned, pinned)
                .set(Article::getUpdateUser, OperatorContext.adminUserId())
                .set(Article::getUpdateTime, LocalDateTime.now(clock))
                .eq(Article::getId, id));
        operationLog.record(me.id(), "article", pinned ? "pin" : "unpin", "article", id,
                Map.of("title", existing.getTitle()), client);
        log.info("{}文章 id={}", pinned ? "置顶" : "取消置顶", id);
        return detail(id);
    }

    /** 校验并整理保存请求。existing 为 null 表示新建。 */
    private Prepared prepare(AdminArticleDto.SaveRequest req, Article existing) {
        String type = TextRules.trim(req.type());
        require(ArticleRules.checkType(type));
        String title = TextRules.trim(req.title());
        require(ArticleRules.checkTitle(title));
        require(ArticleRules.checkSummary(req.summary()));
        require(ArticleRules.checkAuthor(req.authorName()));
        Long categoryId = requireCategory(req.categoryId(), existing);
        Long coverFileId = req.coverFileId();
        if (coverFileId != null) {
            UploadFile cover = files.selectById(coverFileId);
            if (cover == null || !COVER_BIZ_TYPE.equals(cover.getBizType())) {
                throw BizException.badRequest("封面图片不存在或用途不符，请重新上传");
            }
        }

        String wechatUrl = null;
        String html = null;
        Integer readMinutes = null;
        if (ArticleRules.TYPE_WECHAT.equals(type)) {
            require(ArticleRules.checkWechatUrl(type, req.wechatUrl()));
            wechatUrl = TextRules.trim(req.wechatUrl());
        } else {
            html = content.toStorage(req.contentHtml());
            require(ArticleRules.checkContent(type, html));
            requireContentImages(html);
            readMinutes = ArticleRules.estimateReadMinutes(html);
        }
        String summary = TextRules.trim(req.summary());
        if (summary.isEmpty() && html != null) {
            summary = ArticleContent.excerpt(html, AUTO_SUMMARY_LENGTH);
        }
        String author = TextRules.trim(req.authorName());
        return new Prepared(type, title, summary.isEmpty() ? null : summary, categoryId, coverFileId,
                author.isEmpty() ? null : author, wechatUrl, html, readMinutes);
    }

    /** 正文里的本站图片（sgaa-file: 占位符）必须是 upload_file 中用途为 article_content 的文件，与封面校验对齐。 */
    private void requireContentImages(String storedHtml) {
        Set<String> paths = FileUrlCodec.placeholderPaths(storedHtml);
        if (paths.isEmpty()) {
            return;
        }
        long matched = files.selectCount(new LambdaQueryWrapper<UploadFile>()
                .in(UploadFile::getPath, paths)
                .eq(UploadFile::getBizType, CONTENT_BIZ_TYPE));
        if (matched < paths.size()) {
            throw BizException.badRequest(CONTENT_IMAGE_ERROR);
        }
    }

    private Long requireCategory(Long categoryId, Article existing) {
        if (categoryId == null) {
            throw BizException.badRequest("请选择分类");
        }
        Category category = categories.selectById(categoryId);
        if (category == null || !CategoryRules.SCOPE_ARTICLE.equals(category.getScope())) {
            throw BizException.badRequest("所选分类不存在，请重新选择");
        }
        boolean unchanged = existing != null && categoryId.equals(existing.getCategoryId());
        if (!CategoryRules.STATUS_ENABLED.equals(category.getStatus()) && !unchanged) {
            throw BizException.badRequest("所选分类已停用，请选择其他分类");
        }
        return categoryId;
    }

    private Article mustExist(long id) {
        Article a = articles.selectById(id);
        if (a == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "文章不存在");
        }
        return a;
    }

    private AdminArticleDto.Detail toDetail(Article a) {
        UploadFile cover = a.getCoverFileId() == null ? null : files.selectById(a.getCoverFileId());
        AdminArticleDto.Image image = cover == null ? null : new AdminArticleDto.Image(cover.getId(), content.url(cover),
                content.thumbUrl(cover), cover.getWidth() == null ? 0 : cover.getWidth(),
                cover.getHeight() == null ? 0 : cover.getHeight(),
                cover.getSizeBytes() == null ? 0L : cover.getSizeBytes(),
                cover.getMimeType() == null ? "" : cover.getMimeType());
        String categoryName = null;
        if (a.getCategoryId() != null) {
            Category c = categories.selectById(a.getCategoryId());
            categoryName = c == null ? null : c.getName();
        }
        boolean rich = ArticleRules.TYPE_RICH.equals(a.getType());
        return new AdminArticleDto.Detail(a.getId(), a.getType(), a.getTitle(), a.getSummary(), a.getCategoryId(),
                categoryName, image, a.getAuthorName(), a.getWechatUrl(),
                rich ? content.toOutput(a.getContentHtml()) : null, a.getReadMinutes(),
                Boolean.TRUE.equals(a.getPinned()), a.getStatus(), a.getPublishedAt(), n(a.getViewCount()),
                n(a.getLikeCount()), n(a.getFavoriteCount()), n(a.getCommentCount()), a.getCreateTime(),
                a.getUpdateTime());
    }

    private Map<Long, String> categoryNames() {
        Map<Long, String> names = new LinkedHashMap<>();
        categories.selectList(new LambdaQueryWrapper<Category>().eq(Category::getScope, CategoryRules.SCOPE_ARTICLE))
                .forEach(c -> names.put(c.getId(), c.getName()));
        return names;
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }

    private static int n(Integer value) {
        return value == null ? 0 : value;
    }

    private record Prepared(String type, String title, String summary, Long categoryId, Long coverFileId,
            String authorName, String wechatUrl, String contentHtml, Integer readMinutes) {

        void applyTo(Article a) {
            a.setType(type);
            a.setTitle(title);
            a.setSummary(summary);
            a.setCategoryId(categoryId);
            a.setCoverFileId(coverFileId);
            a.setAuthorName(authorName);
            a.setWechatUrl(wechatUrl);
            a.setContentHtml(contentHtml);
            a.setReadMinutes(readMinutes);
        }

        /** 操作日志只记改了哪些要素，不记正文。 */
        Map<String, Object> logDetail() {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("type", type);
            d.put("title", title);
            d.put("categoryId", categoryId);
            d.put("hasCover", coverFileId != null);
            if (wechatUrl != null) {
                d.put("wechatUrl", wechatUrl);
            }
            if (contentHtml != null) {
                d.put("contentLength", contentHtml.length());
            }
            return d;
        }
    }
}
