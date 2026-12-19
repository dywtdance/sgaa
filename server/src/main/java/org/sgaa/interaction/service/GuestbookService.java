package org.sgaa.interaction.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.sgaa.common.BizException;
import org.sgaa.common.PageResult;
import org.sgaa.common.text.TextRules;
import org.sgaa.interaction.dto.CommentDto;
import org.sgaa.interaction.dto.GuestbookDto;
import org.sgaa.interaction.entity.Comment;
import org.sgaa.interaction.entity.GuestbookPost;
import org.sgaa.interaction.mapper.CommentMapper;
import org.sgaa.interaction.mapper.GuestbookCounterMapper;
import org.sgaa.interaction.mapper.GuestbookPostMapper;
import org.sgaa.interaction.rule.InteractionRules;
import org.sgaa.member.entity.Member;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.service.MemberAuthService;
import org.sgaa.member.service.MemberAvatarResolver;
import org.sgaa.moderation.service.SensitiveWordService;
import org.sgaa.site.entity.Category;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.rule.CategoryRules;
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
 * 留言板主留言与单层回复（docs/spec/SPEC.md 4.5、4.6 节）。
 *
 * <ul>
 *   <li>列表、详情、回复列表：游客可看，只返回公开（approved）的主留言和回复；主留言被下架时详情与回复接口一律 404。</li>
 *   <li>发布留言与回复：只给认证会员（控制器上 MEMBER_APPROVED）。发布前校验敏感词，命中不保存；
 *       未命中立即公开（status = approved）并进入复核队列（review_status = pending）。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GuestbookService {

    public static final int MAX_PAGE_SIZE = 50;
    private static final int INLINE_COMMENTS_LIMIT = 50;

    private final GuestbookPostMapper posts;
    private final GuestbookCounterMapper counters;
    private final CommentMapper comments;
    private final CategoryMapper categories;
    private final MemberMapper members;
    private final SysUserMapper sysUsers;
    private final SensitiveWordService sensitiveWords;
    private final MemberAvatarResolver avatarResolver;

    /** 启用的留言板主题标签（category.scope = guestbook）。 */
    public List<GuestbookDto.CategoryItem> categories() {
        return categories.selectList(new LambdaQueryWrapper<Category>()
                        .eq(Category::getScope, CategoryRules.SCOPE_GUESTBOOK)
                        .eq(Category::getStatus, CategoryRules.STATUS_ENABLED)
                        .orderByAsc(Category::getSort)
                        .orderByAsc(Category::getId))
                .stream()
                .map(c -> new GuestbookDto.CategoryItem(c.getId(), c.getName()))
                .toList();
    }

    /** 公开主留言分页（新的在前），每条附带公开回复（旧的在前）。 */
    public PageResult<GuestbookDto.PostItem> page(Long categoryId, Long viewerId, long page, long size) {
        Page<GuestbookPost> result = posts.selectPage(new Page<>(page, Math.min(size, MAX_PAGE_SIZE)),
                new LambdaQueryWrapper<GuestbookPost>()
                        .eq(GuestbookPost::getStatus, InteractionRules.STATUS_APPROVED)
                        .eq(categoryId != null, GuestbookPost::getCategoryId, categoryId)
                        .orderByDesc(GuestbookPost::getCreateTime)
                        .orderByDesc(GuestbookPost::getId));
        return new PageResult<>(toPostItems(result.getRecords(), viewerId, INLINE_COMMENTS_LIMIT),
                result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 单条公开主留言详情；不存在或已下架一律返回 404。 */
    public GuestbookDto.PostItem detail(long postId, Long viewerId) {
        GuestbookPost post = requireApprovedPost(postId);
        return toPostItems(List.of(post), viewerId, INLINE_COMMENTS_LIMIT).getFirst();
    }

    /** 某条公开主留言下的公开回复分页（旧的在前）；主留言不存在或已下架一律返回 404。 */
    public PageResult<CommentDto.Item> comments(long postId, Long viewerId, long page, long size) {
        requireApprovedPost(postId);
        Page<Comment> result = comments.selectPage(new Page<>(page, Math.min(size, MAX_PAGE_SIZE)),
                new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getTargetType, InteractionRules.TARGET_GUESTBOOK_POST)
                        .eq(Comment::getTargetId, postId)
                        .eq(Comment::getStatus, InteractionRules.STATUS_APPROVED)
                        .orderByAsc(Comment::getCreateTime)
                        .orderByAsc(Comment::getId));
        AuthorInfo authors = loadAuthors(result.getRecords().stream().map(Comment::getMemberId).distinct().toList());
        List<CommentDto.Item> items = result.getRecords().stream()
                .map(c -> toCommentItem(c, authors, viewerId))
                .toList();
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Transactional
    public GuestbookDto.PostItem createPost(long memberId, GuestbookDto.CreatePostRequest req) {
        Long categoryId = validateCategory(req.categoryId());
        String content = validateAndCheckContent(req.content());

        GuestbookPost post = new GuestbookPost();
        post.setMemberId(memberId);
        post.setCategoryId(categoryId);
        post.setContent(content);
        post.setStatus(InteractionRules.STATUS_APPROVED);
        post.setReviewStatus(InteractionRules.REVIEW_PENDING);
        post.setCommentCount(0);
        posts.insert(post);
        log.info("发表留言 postId={} memberId={} categoryId={}", post.getId(), memberId, categoryId);
        GuestbookPost saved = posts.selectById(post.getId());
        return toPostItems(List.of(saved == null ? post : saved), memberId, 0).getFirst();
    }

    @Transactional
    public CommentDto.Item createComment(long memberId, long postId, String rawContent) {
        requireApprovedPost(postId);
        String content = validateAndCheckContent(rawContent);

        Comment comment = new Comment();
        comment.setTargetType(InteractionRules.TARGET_GUESTBOOK_POST);
        comment.setTargetId(postId);
        comment.setMemberId(memberId);
        comment.setContent(content);
        comment.setStatus(InteractionRules.STATUS_APPROVED);
        comment.setReviewStatus(InteractionRules.REVIEW_PENDING);
        comments.insert(comment);
        counters.addComments(postId, 1);
        log.info("发表留言回复 commentId={} postId={} memberId={}", comment.getId(), postId, memberId);
        Comment saved = comments.selectById(comment.getId());
        Comment actual = saved == null ? comment : saved;
        AuthorInfo authors = loadAuthors(List.of(memberId));
        return toCommentItem(actual, authors, memberId);
    }

    private GuestbookPost requireApprovedPost(long postId) {
        GuestbookPost post = posts.selectById(postId);
        if (post == null || !InteractionRules.STATUS_APPROVED.equals(post.getStatus())) {
            throw BizException.notFound();
        }
        return post;
    }

    private Long validateCategory(Long categoryId) {
        if (categoryId == null) {
            return null;
        }
        Category category = categories.selectById(categoryId);
        if (category == null || !CategoryRules.SCOPE_GUESTBOOK.equals(category.getScope())) {
            throw BizException.badRequest("所选主题标签不存在，请重新选择");
        }
        if (!CategoryRules.STATUS_ENABLED.equals(category.getStatus())) {
            throw BizException.badRequest("所选主题标签已停用，请选择其他标签");
        }
        return category.getId();
    }

    private String validateAndCheckContent(String rawContent) {
        String content = TextRules.trim(rawContent);
        String error = InteractionRules.checkContent(content);
        if (error != null) {
            throw BizException.badRequest(error);
        }
        sensitiveWords.check(content);
        return content;
    }

    private List<GuestbookDto.PostItem> toPostItems(List<GuestbookPost> postRows, Long viewerId, int commentLimit) {
        if (postRows.isEmpty()) {
            return List.of();
        }
        List<Long> postIds = postRows.stream().map(GuestbookPost::getId).toList();
        Map<Long, List<Comment>> commentsByPost = new LinkedHashMap<>();
        if (commentLimit > 0) {
            List<Comment> allComments = comments.selectList(new LambdaQueryWrapper<Comment>()
                    .eq(Comment::getTargetType, InteractionRules.TARGET_GUESTBOOK_POST)
                    .in(Comment::getTargetId, postIds)
                    .eq(Comment::getStatus, InteractionRules.STATUS_APPROVED)
                    .orderByAsc(Comment::getCreateTime)
                    .orderByAsc(Comment::getId));
            for (Comment c : allComments) {
                List<Comment> bucket = commentsByPost.computeIfAbsent(c.getTargetId(), k -> new ArrayList<>());
                if (bucket.size() < commentLimit) {
                    bucket.add(c);
                }
            }
        }

        Set<Long> authorIdSet = new HashSet<>();
        Set<Long> categoryIdSet = new HashSet<>();
        for (GuestbookPost p : postRows) {
            authorIdSet.add(p.getMemberId());
            if (p.getCategoryId() != null) {
                categoryIdSet.add(p.getCategoryId());
            }
        }
        commentsByPost.values().forEach(list -> list.forEach(c -> authorIdSet.add(c.getMemberId())));

        AuthorInfo authors = loadAuthors(List.copyOf(authorIdSet));
        Map<Long, String> categoryNames = new HashMap<>();
        if (!categoryIdSet.isEmpty()) {
            categories.selectByIds(categoryIdSet).forEach(c -> categoryNames.put(c.getId(), c.getName()));
        }

        return postRows.stream().map(p -> {
            List<CommentDto.Item> replies = commentsByPost.getOrDefault(p.getId(), List.of()).stream()
                    .map(c -> toCommentItem(c, authors, viewerId))
                    .toList();
            int count = p.getCommentCount() == null ? replies.size() : p.getCommentCount();
            return new GuestbookDto.PostItem(
                    p.getId(),
                    p.getCategoryId(),
                    p.getCategoryId() == null ? null : categoryNames.get(p.getCategoryId()),
                    authors.names.getOrDefault(p.getMemberId(), "校友"),
                    authors.avatars.get(p.getMemberId()),
                    authors.staff.contains(p.getMemberId()),
                    viewerId != null && viewerId.equals(p.getMemberId()),
                    p.getContent(),
                    count,
                    replies,
                    p.getCreateTime());
        }).toList();
    }

    private CommentDto.Item toCommentItem(Comment c, AuthorInfo authors, Long viewerId) {
        return new CommentDto.Item(
                c.getId(),
                authors.names.getOrDefault(c.getMemberId(), "校友"),
                authors.avatars.get(c.getMemberId()),
                authors.staff.contains(c.getMemberId()),
                viewerId != null && viewerId.equals(c.getMemberId()),
                c.getContent(),
                c.getCreateTime());
    }

    private AuthorInfo loadAuthors(List<Long> authorIds) {
        if (authorIds.isEmpty()) {
            return new AuthorInfo(Map.of(), Map.of(), Set.of());
        }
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
        return new AuthorInfo(names, avatars, staff);
    }

    private record AuthorInfo(Map<Long, String> names, Map<Long, String> avatars, Set<Long> staff) {
    }
}
