package org.sgaa.moderation.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleCounterMapper;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.interaction.entity.Comment;
import org.sgaa.interaction.entity.GuestbookPost;
import org.sgaa.interaction.mapper.CommentMapper;
import org.sgaa.interaction.mapper.GuestbookCounterMapper;
import org.sgaa.interaction.mapper.GuestbookPostMapper;
import org.sgaa.interaction.rule.InteractionRules;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.service.MemberAuthService;
import org.sgaa.moderation.dto.ModerationDto;
import org.sgaa.moderation.mapper.ModerationQueryMapper;
import org.sgaa.moderation.rule.ModerationRules;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.site.entity.Category;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 后台留言与评论复核、下架、恢复（docs/spec/SPEC.md 4.6、4.12 节）。
 *
 * <ul>
 *   <li>汇总留言板主留言、留言板回复、文章评论，按来源、公开状态、复核状态、关键词筛选。</li>
 *   <li>下架、恢复与对应计数列（article.comment_count / guestbook_post.comment_count）在同一事务内更新，
 *       并向作者发送站内通知、写入后台操作日志（sys_operation_log）。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminModerationService {

    public static final int MAX_PAGE_SIZE = 100;
    private static final int TARGET_EXCERPT_CHARS = 40;
    private static final int LOG_EXCERPT_CHARS = 60;

    private final ModerationQueryMapper queryMapper;
    private final GuestbookPostMapper postMapper;
    private final CommentMapper commentMapper;
    private final ArticleMapper articleMapper;
    private final ArticleCounterMapper articleCounters;
    private final GuestbookCounterMapper guestbookCounters;
    private final CategoryMapper categoryMapper;
    private final MemberMapper memberMapper;
    private final SysUserMapper sysUserMapper;
    private final NotificationService notifications;
    private final OperationLogService operationLog;
    private final Clock clock;

    public ModerationDto.QueuePage page(String source, String status, String reviewStatus, String keyword,
            long page, long size) {
        String src = TextRules.trim(source);
        String st = TextRules.trim(status);
        String rev = TextRules.trim(reviewStatus);
        require(ModerationRules.checkSourceFilter(src));
        require(ModerationRules.checkStatusFilter(st));
        require(ModerationRules.checkReviewStatusFilter(rev));

        String kw = TextRules.trim(keyword);
        String kwPattern = kw.isEmpty() ? null : escapeLike(kw);
        long safeSize = Math.min(size, MAX_PAGE_SIZE);
        long offset = (page - 1) * safeSize;

        long total = queryMapper.countItems(src, st, rev, kwPattern);
        List<ModerationQueryMapper.Row> rows = total == 0
                ? List.of()
                : queryMapper.selectItems(src, st, rev, kwPattern, safeSize, offset);
        long pendingCount = queryMapper.countPending();
        return new ModerationDto.QueuePage(enrich(rows), total, page, safeSize, pendingCount);
    }

    /** 复核通过：标记为已复核，保持公开。 */
    @Transactional
    public ModerationDto.Item review(AdminPrincipal me, String itemType, long id, ClientInfo client) {
        String type = normalizeItemType(itemType);
        LocalDateTime now = LocalDateTime.now(clock);

        if (InteractionRules.ITEM_TYPE_POST.equals(type)) {
            GuestbookPost post = mustExistPost(id);
            if (InteractionRules.STATUS_HIDDEN.equals(post.getStatus())) {
                throw BizException.badRequest("已下架内容不能直接复核通过，请先恢复上架");
            }
            int updated = postMapper.update(null, new LambdaUpdateWrapper<GuestbookPost>()
                    .set(GuestbookPost::getReviewStatus, InteractionRules.REVIEW_REVIEWED)
                    .set(GuestbookPost::getReviewedAt, now)
                    .set(GuestbookPost::getUpdateUser, me.id())
                    .set(GuestbookPost::getUpdateTime, now)
                    .eq(GuestbookPost::getId, id)
                    .eq(GuestbookPost::getStatus, InteractionRules.STATUS_APPROVED)
                    .eq(GuestbookPost::getReviewStatus, InteractionRules.REVIEW_PENDING));
            if (updated > 0) {
                operationLog.record(me.id(), "comment", "review", type, id,
                        logDetail(InteractionRules.SOURCE_GUESTBOOK_POST, post.getContent(), null), client);
                log.info("复核通过 guestbookPostId={} adminId={}", id, me.id());
            }
            return enrichOne(toRow(mustExistPost(id)));
        }

        Comment comment = mustExistComment(id);
        if (InteractionRules.STATUS_HIDDEN.equals(comment.getStatus())) {
            throw BizException.badRequest("已下架内容不能直接复核通过，请先恢复上架");
        }
        int updated = commentMapper.update(null, new LambdaUpdateWrapper<Comment>()
                .set(Comment::getReviewStatus, InteractionRules.REVIEW_REVIEWED)
                .set(Comment::getReviewedAt, now)
                .set(Comment::getUpdateUser, me.id())
                .set(Comment::getUpdateTime, now)
                .eq(Comment::getId, id)
                .eq(Comment::getStatus, InteractionRules.STATUS_APPROVED)
                .eq(Comment::getReviewStatus, InteractionRules.REVIEW_PENDING));
        if (updated > 0) {
            operationLog.record(me.id(), "comment", "review", type, id,
                    logDetail(commentSource(comment), comment.getContent(), null), client);
            log.info("复核通过 commentId={} targetType={} targetId={} adminId={}",
                    id, comment.getTargetType(), comment.getTargetId(), me.id());
        }
        return enrichOne(toRow(mustExistComment(id)));
    }

    /** 下架隐藏：从非管理员接口彻底不可见，扣减对应计数，通知作者并记操作日志。 */
    @Transactional
    public ModerationDto.Item hide(AdminPrincipal me, String itemType, long id, String rawReason, ClientInfo client) {
        String type = normalizeItemType(itemType);
        require(InteractionRules.checkHideReason(rawReason));
        String trimmedReason = TextRules.trim(rawReason);
        String reason = trimmedReason.isEmpty() ? null : trimmedReason;
        LocalDateTime now = LocalDateTime.now(clock);

        if (InteractionRules.ITEM_TYPE_POST.equals(type)) {
            GuestbookPost post = mustExistPost(id);
            int updated = postMapper.update(null, new LambdaUpdateWrapper<GuestbookPost>()
                    .set(GuestbookPost::getStatus, InteractionRules.STATUS_HIDDEN)
                    .set(GuestbookPost::getReviewStatus, InteractionRules.REVIEW_REVIEWED)
                    .set(GuestbookPost::getReviewedAt, now)
                    .set(GuestbookPost::getHideReason, reason)
                    .set(GuestbookPost::getUpdateUser, me.id())
                    .set(GuestbookPost::getUpdateTime, now)
                    .eq(GuestbookPost::getId, id)
                    .eq(GuestbookPost::getStatus, InteractionRules.STATUS_APPROVED));
            if (updated > 0) {
                String source = InteractionRules.SOURCE_GUESTBOOK_POST;
                notifications.toMember(ModerationRules.NOTICE_CONTENT_HIDDEN, post.getMemberId(),
                        ModerationRules.hideNoticeTitle(source),
                        ModerationRules.hideNoticeContent(source, post.getContent(), reason),
                        ModerationRules.contentLink(source, null), type, id);
                operationLog.record(me.id(), "comment", "hide", type, id,
                        logDetail(source, post.getContent(), reason), client);
                log.info("下架留言 guestbookPostId={} memberId={} adminId={}", id, post.getMemberId(), me.id());
            }
            return enrichOne(toRow(mustExistPost(id)));
        }

        Comment comment = mustExistComment(id);
        int updated = commentMapper.update(null, new LambdaUpdateWrapper<Comment>()
                .set(Comment::getStatus, InteractionRules.STATUS_HIDDEN)
                .set(Comment::getReviewStatus, InteractionRules.REVIEW_REVIEWED)
                .set(Comment::getReviewedAt, now)
                .set(Comment::getHideReason, reason)
                .set(Comment::getUpdateUser, me.id())
                .set(Comment::getUpdateTime, now)
                .eq(Comment::getId, id)
                .eq(Comment::getStatus, InteractionRules.STATUS_APPROVED));
        if (updated > 0) {
            adjustCommentCounter(comment, -1);
            String source = commentSource(comment);
            notifications.toMember(ModerationRules.NOTICE_CONTENT_HIDDEN, comment.getMemberId(),
                    ModerationRules.hideNoticeTitle(source),
                    ModerationRules.hideNoticeContent(source, comment.getContent(), reason),
                    ModerationRules.contentLink(source, comment.getTargetId()), type, id);
            operationLog.record(me.id(), "comment", "hide", type, id,
                    logDetail(source, comment.getContent(), reason), client);
            log.info("下架评论 commentId={} targetType={} targetId={} memberId={} adminId={}",
                    id, comment.getTargetType(), comment.getTargetId(), comment.getMemberId(), me.id());
        }
        return enrichOne(toRow(mustExistComment(id)));
    }

    /** 恢复上架：重新对外公开，恢复对应计数，通知作者并记操作日志。 */
    @Transactional
    public ModerationDto.Item restore(AdminPrincipal me, String itemType, long id, ClientInfo client) {
        String type = normalizeItemType(itemType);
        LocalDateTime now = LocalDateTime.now(clock);

        if (InteractionRules.ITEM_TYPE_POST.equals(type)) {
            GuestbookPost post = mustExistPost(id);
            int updated = postMapper.update(null, new LambdaUpdateWrapper<GuestbookPost>()
                    .set(GuestbookPost::getStatus, InteractionRules.STATUS_APPROVED)
                    .set(GuestbookPost::getReviewStatus, InteractionRules.REVIEW_REVIEWED)
                    .set(GuestbookPost::getReviewedAt, now)
                    .set(GuestbookPost::getHideReason, null)
                    .set(GuestbookPost::getUpdateUser, me.id())
                    .set(GuestbookPost::getUpdateTime, now)
                    .eq(GuestbookPost::getId, id)
                    .eq(GuestbookPost::getStatus, InteractionRules.STATUS_HIDDEN));
            if (updated > 0) {
                String source = InteractionRules.SOURCE_GUESTBOOK_POST;
                notifications.toMember(ModerationRules.NOTICE_CONTENT_RESTORED, post.getMemberId(),
                        ModerationRules.restoreNoticeTitle(source),
                        ModerationRules.restoreNoticeContent(source, post.getContent()),
                        ModerationRules.contentLink(source, null), type, id);
                operationLog.record(me.id(), "comment", "restore", type, id,
                        logDetail(source, post.getContent(), null), client);
                log.info("恢复留言 guestbookPostId={} memberId={} adminId={}", id, post.getMemberId(), me.id());
            }
            return enrichOne(toRow(mustExistPost(id)));
        }

        Comment comment = mustExistComment(id);
        int updated = commentMapper.update(null, new LambdaUpdateWrapper<Comment>()
                .set(Comment::getStatus, InteractionRules.STATUS_APPROVED)
                .set(Comment::getReviewStatus, InteractionRules.REVIEW_REVIEWED)
                .set(Comment::getReviewedAt, now)
                .set(Comment::getHideReason, null)
                .set(Comment::getUpdateUser, me.id())
                .set(Comment::getUpdateTime, now)
                .eq(Comment::getId, id)
                .eq(Comment::getStatus, InteractionRules.STATUS_HIDDEN));
        if (updated > 0) {
            adjustCommentCounter(comment, 1);
            String source = commentSource(comment);
            notifications.toMember(ModerationRules.NOTICE_CONTENT_RESTORED, comment.getMemberId(),
                    ModerationRules.restoreNoticeTitle(source),
                    ModerationRules.restoreNoticeContent(source, comment.getContent()),
                    ModerationRules.contentLink(source, comment.getTargetId()), type, id);
            operationLog.record(me.id(), "comment", "restore", type, id,
                    logDetail(source, comment.getContent(), null), client);
            log.info("恢复评论 commentId={} targetType={} targetId={} memberId={} adminId={}",
                    id, comment.getTargetType(), comment.getTargetId(), comment.getMemberId(), me.id());
        }
        return enrichOne(toRow(mustExistComment(id)));
    }

    private void adjustCommentCounter(Comment comment, int delta) {
        if (InteractionRules.TARGET_ARTICLE.equals(comment.getTargetType())) {
            articleCounters.addComments(comment.getTargetId(), delta);
        } else if (InteractionRules.TARGET_GUESTBOOK_POST.equals(comment.getTargetType())) {
            guestbookCounters.addComments(comment.getTargetId(), delta);
        }
    }

    private GuestbookPost mustExistPost(long id) {
        GuestbookPost post = postMapper.selectById(id);
        if (post == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "留言不存在");
        }
        return post;
    }

    private Comment mustExistComment(long id) {
        Comment comment = commentMapper.selectById(id);
        if (comment == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "评论不存在");
        }
        return comment;
    }

    private ModerationDto.Item enrichOne(ModerationQueryMapper.Row row) {
        return enrich(List.of(row)).getFirst();
    }

    private List<ModerationDto.Item> enrich(List<ModerationQueryMapper.Row> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<Long> memberIds = new HashSet<>();
        Set<Long> reviewerIds = new HashSet<>();
        Set<Long> categoryIds = new HashSet<>();
        Set<Long> articleIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();

        for (ModerationQueryMapper.Row r : rows) {
            memberIds.add(r.getMemberId());
            if (r.getReviewedAt() != null && r.getUpdateUser() != null) {
                reviewerIds.add(r.getUpdateUser());
            }
            if (r.getCategoryId() != null) {
                categoryIds.add(r.getCategoryId());
            }
            if (InteractionRules.SOURCE_ARTICLE_COMMENT.equals(r.getSource()) && r.getTargetId() != null) {
                articleIds.add(r.getTargetId());
            } else if (InteractionRules.SOURCE_GUESTBOOK_COMMENT.equals(r.getSource()) && r.getTargetId() != null) {
                postIds.add(r.getTargetId());
            }
        }

        Map<Long, Member> members = new HashMap<>();
        if (!memberIds.isEmpty()) {
            memberMapper.selectList(new LambdaQueryWrapper<Member>()
                            .select(Member::getId, Member::getRealName, Member::getNickname, Member::getGradYear)
                            .in(Member::getId, memberIds))
                    .forEach(m -> members.put(m.getId(), m));
        }

        Map<Long, String> reviewers = new HashMap<>();
        if (!reviewerIds.isEmpty()) {
            sysUserMapper.selectList(new LambdaQueryWrapper<SysUser>()
                            .select(SysUser::getId, SysUser::getRealName, SysUser::getUsername)
                            .in(SysUser::getId, reviewerIds))
                    .forEach(u -> reviewers.put(u.getId(),
                            TextRules.isBlank(u.getRealName()) ? u.getUsername() : u.getRealName()));
        }

        Map<Long, String> categoryNames = new HashMap<>();
        if (!categoryIds.isEmpty()) {
            categoryMapper.selectByIds(categoryIds).forEach(c -> categoryNames.put(c.getId(), c.getName()));
        }

        Map<Long, Article> articles = new HashMap<>();
        if (!articleIds.isEmpty()) {
            articleMapper.selectList(new LambdaQueryWrapper<Article>()
                            .select(Article::getId, Article::getTitle, Article::getStatus)
                            .in(Article::getId, articleIds))
                    .forEach(a -> articles.put(a.getId(), a));
        }

        Map<Long, GuestbookPost> parentPosts = new HashMap<>();
        if (!postIds.isEmpty()) {
            postMapper.selectList(new LambdaQueryWrapper<GuestbookPost>()
                            .select(GuestbookPost::getId, GuestbookPost::getContent, GuestbookPost::getStatus)
                            .in(GuestbookPost::getId, postIds))
                    .forEach(p -> parentPosts.put(p.getId(), p));
        }

        return rows.stream().map(r -> {
            Member m = members.get(r.getMemberId());
            String realName = m == null ? "未知会员" : m.getRealName();
            String displayName = m == null ? "校友" : MemberAuthService.displayName(
                    TextRules.isBlank(m.getNickname()) ? m.getRealName() : m.getNickname(), m.getGradYear());

            String targetTitle = null;
            String targetStatus = null;
            if (InteractionRules.SOURCE_ARTICLE_COMMENT.equals(r.getSource()) && r.getTargetId() != null) {
                Article a = articles.get(r.getTargetId());
                if (a != null) {
                    targetTitle = a.getTitle();
                    targetStatus = a.getStatus();
                }
            } else if (InteractionRules.SOURCE_GUESTBOOK_COMMENT.equals(r.getSource()) && r.getTargetId() != null) {
                GuestbookPost p = parentPosts.get(r.getTargetId());
                if (p != null) {
                    targetTitle = InteractionRules.excerpt(p.getContent(), TARGET_EXCERPT_CHARS);
                    targetStatus = p.getStatus();
                }
            }

            String reviewerName = r.getReviewedAt() == null || r.getUpdateUser() == null
                    ? null : reviewers.get(r.getUpdateUser());
            return new ModerationDto.Item(
                    r.getItemType(),
                    r.getId(),
                    r.getSource(),
                    r.getTargetId(),
                    targetTitle,
                    targetStatus,
                    ModerationRules.contentLink(r.getSource(), r.getTargetId()),
                    r.getCategoryId(),
                    r.getCategoryId() == null ? null : categoryNames.get(r.getCategoryId()),
                    r.getMemberId(),
                    realName,
                    displayName,
                    r.getContent(),
                    r.getStatus(),
                    r.getReviewStatus(),
                    r.getReviewedAt(),
                    reviewerName,
                    r.getHideReason(),
                    r.getCreateTime());
        }).toList();
    }

    private static ModerationQueryMapper.Row toRow(GuestbookPost p) {
        ModerationQueryMapper.Row r = new ModerationQueryMapper.Row();
        r.setItemType(InteractionRules.ITEM_TYPE_POST);
        r.setId(p.getId());
        r.setSource(InteractionRules.SOURCE_GUESTBOOK_POST);
        r.setCategoryId(p.getCategoryId());
        r.setMemberId(p.getMemberId());
        r.setContent(p.getContent());
        r.setStatus(p.getStatus());
        r.setReviewStatus(p.getReviewStatus());
        r.setReviewedAt(p.getReviewedAt());
        r.setHideReason(p.getHideReason());
        r.setUpdateUser(p.getUpdateUser());
        r.setCreateTime(p.getCreateTime());
        return r;
    }

    private static ModerationQueryMapper.Row toRow(Comment c) {
        ModerationQueryMapper.Row r = new ModerationQueryMapper.Row();
        r.setItemType(InteractionRules.ITEM_TYPE_COMMENT);
        r.setId(c.getId());
        r.setSource(commentSource(c));
        r.setTargetId(c.getTargetId());
        r.setMemberId(c.getMemberId());
        r.setContent(c.getContent());
        r.setStatus(c.getStatus());
        r.setReviewStatus(c.getReviewStatus());
        r.setReviewedAt(c.getReviewedAt());
        r.setHideReason(c.getHideReason());
        r.setUpdateUser(c.getUpdateUser());
        r.setCreateTime(c.getCreateTime());
        return r;
    }

    private static String commentSource(Comment c) {
        return InteractionRules.TARGET_ARTICLE.equals(c.getTargetType())
                ? InteractionRules.SOURCE_ARTICLE_COMMENT
                : InteractionRules.SOURCE_GUESTBOOK_COMMENT;
    }

    private static String normalizeItemType(String itemType) {
        String s = TextRules.trim(itemType);
        require(ModerationRules.checkItemType(s));
        return s;
    }

    private static Map<String, Object> logDetail(String source, String content, String reason) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("source", source);
        detail.put("content", InteractionRules.excerpt(content, LOG_EXCERPT_CHARS));
        if (reason != null) {
            detail.put("reason", reason);
        }
        return detail;
    }

    private static String escapeLike(String kw) {
        return kw.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }
}
