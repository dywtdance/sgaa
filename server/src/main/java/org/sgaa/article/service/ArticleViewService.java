package org.sgaa.article.service;

import org.sgaa.article.dto.ArticleDto;
import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleCounterMapper;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.rule.ArticleViewRules;
import org.sgaa.common.BizException;
import org.sgaa.common.redis.RedisCounter;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 阅读计数（docs/spec/SPEC.md 4.3 节“阅读量”）。去重规则见 {@link ArticleViewRules}：
 * 先在 Redis 里用 SET NX 占住“文章 + 读者”，占到了才给 view_count 加一（docs/database.md 4.4）。
 *
 * <p>Redis 不可用时本次不计数、只记 WARN，文章照常能看：阅读量宁可少算，不能被刷。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArticleViewService {

    private final ArticleQueryService query;
    private final ArticleMapper articles;
    private final ArticleCounterMapper counters;
    private final StringRedisTemplate redis;
    private final RedisCounter counter;

    /**
     * @param memberId  已登录会员 id；游客为 null
     * @param visitorId 游客的访问标识（前端每个标签页生成一个，存 sessionStorage），可为 null
     */
    public ArticleDto.ViewResult record(long articleId, Long memberId, String visitorId, String ip) {
        Article article = query.requirePublished(articleId);
        String reader = ArticleViewRules.readerKey(memberId, visitorId, ip);
        boolean fresh;
        try {
            fresh = Boolean.TRUE.equals(redis.opsForValue()
                    .setIfAbsent(ArticleViewRules.dedupeKey(articleId, reader), "1", ArticleViewRules.DEDUPE_TTL));
            if (fresh && ArticleViewRules.needsIpLimit(reader)) {
                long count = counter.increment(ArticleViewRules.ipKey(articleId, ip), ArticleViewRules.IP_WINDOW);
                fresh = ArticleViewRules.withinIpLimit(count);
                if (!fresh) {
                    log.debug("同一 IP 阅读计数超限 articleId={} count={}", articleId, count);
                }
            }
        } catch (RuntimeException e) {
            // 不只 DataAccessException：连接池耗尽、客户端关闭等也可能抛出其他运行时异常，一律降级，避免看文章变成 500
            log.warn("阅读去重不可用，本次不计数 articleId={}", articleId, e);
            return new ArticleDto.ViewResult(false, ArticleQueryService.n(article.getViewCount()));
        }
        if (!fresh) {
            return new ArticleDto.ViewResult(false, ArticleQueryService.n(article.getViewCount()));
        }
        if (counters.incrementViews(articleId) == 0) {
            throw BizException.notFound(); // 刚好在这一刻被下架
        }
        Article updated = articles.selectOne(new LambdaQueryWrapper<Article>()
                .select(Article::getId, Article::getViewCount).eq(Article::getId, articleId));
        int views = updated == null ? ArticleQueryService.n(article.getViewCount()) + 1
                : ArticleQueryService.n(updated.getViewCount());
        return new ArticleDto.ViewResult(true, views);
    }
}
