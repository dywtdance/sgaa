package org.sgaa.article.service;

import org.sgaa.article.dto.ArticleDto;
import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleCounterMapper;
import org.sgaa.article.mapper.ArticleMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 点赞与收藏（docs/spec/SPEC.md 4.3 节）。只有认证会员能调用：控制器上
 * {@code @PreAuthorize("hasAuthority('MEMBER_APPROVED')")}，拒绝码由 member.rule.InteractionAccess 决定。
 *
 * <p>关联表与计数列在同一事务里更新；重复点赞、重复取消都是幂等的，计数只在关联行真正增删时变化。
 * 未上架的文章一律 404。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArticleReactionService {

    private final ArticleQueryService query;
    private final ArticleMapper articles;
    private final ArticleCounterMapper counters;

    @Transactional
    public ArticleDto.Reaction like(long memberId, long articleId) {
        query.requirePublished(articleId);
        if (counters.insertLike(articleId, memberId) == 1) {
            counters.addLikes(articleId, 1);
            log.debug("点赞 memberId={} articleId={}", memberId, articleId);
        }
        return new ArticleDto.Reaction(true, ArticleQueryService.n(counts(articleId).getLikeCount()));
    }

    @Transactional
    public ArticleDto.Reaction unlike(long memberId, long articleId) {
        query.requirePublished(articleId);
        if (counters.deleteLike(articleId, memberId) == 1) {
            counters.addLikes(articleId, -1);
            log.debug("取消点赞 memberId={} articleId={}", memberId, articleId);
        }
        return new ArticleDto.Reaction(false, ArticleQueryService.n(counts(articleId).getLikeCount()));
    }

    @Transactional
    public ArticleDto.Reaction favorite(long memberId, long articleId) {
        query.requirePublished(articleId);
        if (counters.insertFavorite(articleId, memberId) == 1) {
            counters.addFavorites(articleId, 1);
            log.debug("收藏 memberId={} articleId={}", memberId, articleId);
        }
        return new ArticleDto.Reaction(true, ArticleQueryService.n(counts(articleId).getFavoriteCount()));
    }

    @Transactional
    public ArticleDto.Reaction unfavorite(long memberId, long articleId) {
        query.requirePublished(articleId);
        if (counters.deleteFavorite(articleId, memberId) == 1) {
            counters.addFavorites(articleId, -1);
            log.debug("取消收藏 memberId={} articleId={}", memberId, articleId);
        }
        return new ArticleDto.Reaction(false, ArticleQueryService.n(counts(articleId).getFavoriteCount()));
    }

    private Article counts(long articleId) {
        Article a = articles.selectOne(new LambdaQueryWrapper<Article>()
                .select(Article::getId, Article::getLikeCount, Article::getFavoriteCount)
                .eq(Article::getId, articleId));
        return a == null ? new Article() : a;
    }
}
