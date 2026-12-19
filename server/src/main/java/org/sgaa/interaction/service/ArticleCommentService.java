package org.sgaa.interaction.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.sgaa.article.mapper.ArticleCounterMapper;
import org.sgaa.article.service.ArticleQueryService;
import org.sgaa.common.BizException;
import org.sgaa.common.PageResult;
import org.sgaa.common.text.TextRules;
import org.sgaa.interaction.dto.CommentDto;
import org.sgaa.interaction.entity.Comment;
import org.sgaa.interaction.mapper.CommentMapper;
import org.sgaa.interaction.rule.InteractionRules;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.service.MemberAuthService;
import org.sgaa.member.service.MemberAvatarResolver;
import org.sgaa.moderation.service.SensitiveWordService;
import org.sgaa.system.entity.SysUser;
import org.sgaa.system.mapper.SysUserMapper;
import org.sgaa.system.rule.SysConstants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 文章评论（docs/spec/SPEC.md 4.3、4.6 节）：单层、纯文本、不超过 500 字。
 *
 * <ul>
 *   <li>列表：游客可看，只返回公开（approved）的评论；文章未上架时 404。</li>
 *   <li>发表：只有认证会员（控制器上 MEMBER_APPROVED）。先查敏感词，命中不保存；
 *       未命中立即公开（status = approved）并进入复核队列（review_status = pending），同一事务给 comment_count 加一。</li>
 *   <li>下架、恢复与复核在第 09 步的后台“留言与评论管理”。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArticleCommentService {

    public static final int MAX_PAGE_SIZE = 50;

    private final ArticleQueryService articles;
    private final ArticleCounterMapper counters;
    private final CommentMapper comments;
    private final MemberMapper members;
    private final SysUserMapper sysUsers;
    private final SensitiveWordService sensitiveWords;
    private final MemberAvatarResolver avatarResolver;

    /** 新的在前。 */
    public PageResult<CommentDto.Item> page(long articleId, Long viewerId, long page, long size) {
        articles.requirePublished(articleId);
        Page<Comment> result = comments.selectPage(new Page<>(page, Math.min(size, MAX_PAGE_SIZE)),
                new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getTargetType, InteractionRules.TARGET_ARTICLE)
                        .eq(Comment::getTargetId, articleId)
                        .eq(Comment::getStatus, InteractionRules.STATUS_APPROVED)
                        .orderByDesc(Comment::getCreateTime)
                        .orderByDesc(Comment::getId));
        return new PageResult<>(toItems(result.getRecords(), viewerId), result.getTotal(), result.getCurrent(),
                result.getSize());
    }

    @Transactional
    public CommentDto.Item create(long memberId, long articleId, String rawContent) {
        articles.requirePublished(articleId);
        String content = TextRules.trim(rawContent);
        String error = InteractionRules.checkContent(content);
        if (error != null) {
            throw BizException.badRequest(error);
        }
        sensitiveWords.check(content);

        Comment comment = new Comment();
        comment.setTargetType(InteractionRules.TARGET_ARTICLE);
        comment.setTargetId(articleId);
        comment.setMemberId(memberId);
        comment.setContent(content);
        comment.setStatus(InteractionRules.STATUS_APPROVED);
        comment.setReviewStatus(InteractionRules.REVIEW_PENDING);
        comments.insert(comment);
        counters.addComments(articleId, 1);
        log.info("发表文章评论 commentId={} articleId={} memberId={}", comment.getId(), articleId, memberId);
        Comment saved = comments.selectById(comment.getId());
        return toItems(List.of(saved == null ? comment : saved), memberId).getFirst();
    }

    private List<CommentDto.Item> toItems(List<Comment> rows, Long viewerId) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> authorIds = rows.stream().map(Comment::getMemberId).distinct().toList();
        Map<Long, String> names = new HashMap<>();
        List<Member> memberRows = members.selectList(new LambdaQueryWrapper<Member>()
                .select(Member::getId, Member::getNickname, Member::getRealName, Member::getGradYear,
                        Member::getAvatarFileId)
                .in(Member::getId, authorIds));
        Set<Long> avatarFileIds = new HashSet<>();
        for (Member m : memberRows) {
            names.put(m.getId(), MemberAuthService.displayName(
                    TextRules.isBlank(m.getNickname()) ? m.getRealName() : m.getNickname(), m.getGradYear()));
            if (m.getAvatarFileId() != null) {
                avatarFileIds.add(m.getAvatarFileId());
            }
        }
        Map<Long, String> fileUrls = avatarResolver.resolveByFileIds(avatarFileIds);
        Map<Long, String> avatars = new HashMap<>();
        for (Member m : memberRows) {
            if (m.getAvatarFileId() != null) {
                String url = fileUrls.get(m.getAvatarFileId());
                if (url != null) {
                    avatars.put(m.getId(), url);
                }
            }
        }
        Set<Long> staff = new HashSet<>();
        sysUsers.selectList(new LambdaQueryWrapper<SysUser>()
                        .select(SysUser::getMemberId)
                        .in(SysUser::getMemberId, authorIds)
                        .eq(SysUser::getStatus, SysConstants.STATUS_ENABLED))
                .forEach(u -> staff.add(u.getMemberId()));
        return rows.stream().map(c -> new CommentDto.Item(c.getId(), names.getOrDefault(c.getMemberId(), "校友"),
                avatars.get(c.getMemberId()), staff.contains(c.getMemberId()),
                viewerId != null && viewerId.equals(c.getMemberId()), c.getContent(), c.getCreateTime())).toList();
    }
}
