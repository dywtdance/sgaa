package org.sgaa.member.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.sgaa.article.dto.ArticleDto;
import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.article.rule.ArticleRules;
import org.sgaa.article.service.ArticleQueryService;
import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.common.text.TextRules;
import org.sgaa.event.rule.EventPhase;
import org.sgaa.event.rule.EventPhaseResolver;
import org.sgaa.interaction.entity.GuestbookPost;
import org.sgaa.interaction.mapper.GuestbookPostMapper;
import org.sgaa.interaction.rule.InteractionRules;
import org.sgaa.member.dto.MemberCenterDto;
import org.sgaa.member.entity.Member;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberCenterQueryMapper;
import org.sgaa.member.mapper.MemberMapper;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.member.rule.MemberProfileRules;
import org.sgaa.site.entity.Category;
import org.sgaa.site.mapper.CategoryMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;

/**
 * 个人中心服务（SPEC 4.8）：仅操作当前登录认证会员本人数据（我的报名、收藏、留言与评论、资料编辑）。
 *
 * <p>姓名（{@code realName}）与毕业年份（{@code gradYear}）为只读字段，请求体携带任何非白名单字段时直接拒绝，
 * 数据库更新语句也不触碰任何只读列。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberCenterService {

    public static final int MAX_PAGE_SIZE = 50;
    private static final int TARGET_SNIPPET_MAX = 40;

    private final MemberMapper members;
    private final MemberWechatMapper wechats;
    private final MemberCenterQueryMapper queries;
    private final ArticleQueryService articleQuery;
    private final ArticleMapper articles;
    private final GuestbookPostMapper guestbookPosts;
    private final CategoryMapper categories;
    private final MemberAvatarResolver avatarResolver;
    private final Clock clock;

    public MemberCenterDto.Summary summary(long memberId) {
        return new MemberCenterDto.Summary(
                queries.countMyRegistrations(memberId),
                queries.countMyFavorites(memberId),
                queries.countMyContents(memberId));
    }

    public PageResult<MemberCenterDto.RegistrationItem> registrations(long memberId, long page, long size) {
        long clampedSize = Math.min(size, MAX_PAGE_SIZE);
        long total = queries.countMyRegistrations(memberId);
        if (total == 0) {
            return PageResult.empty(page, clampedSize);
        }
        long offset = (page - 1) * clampedSize;
        List<MemberCenterQueryMapper.RegistrationRow> rows = queries.selectMyRegistrations(memberId, clampedSize, offset);
        if (rows.isEmpty()) {
            return new PageResult<>(List.of(), total, page, clampedSize);
        }
        Map<Long, String> categoryNames = loadCategoryNames(rows.stream()
                .map(MemberCenterQueryMapper.RegistrationRow::getCategoryId).toList());
        LocalDateTime now = LocalDateTime.now(clock);
        List<MemberCenterDto.RegistrationItem> items = rows.stream().map(r -> {
            EventPhase phase = EventPhaseResolver.resolve(r.getEventStatus(), r.getEndTime(), r.getRegDeadline(),
                    r.getCapacity() == null ? 0 : r.getCapacity(),
                    r.getRegisteredCount() == null ? 0 : r.getRegisteredCount(), now);
            boolean checkedIn = Boolean.TRUE.equals(r.getCheckedIn());
            boolean canCancel = !checkedIn && r.getEndTime() != null && !now.isAfter(r.getEndTime());
            return new MemberCenterDto.RegistrationItem(
                    r.getRegistrationId(),
                    r.getEventId(),
                    r.getEventTitle(),
                    r.getCategoryId() == null ? null : categoryNames.get(r.getCategoryId()),
                    r.getLocation(),
                    r.getStartTime(),
                    r.getEndTime(),
                    r.getAttendees() == null ? 1 : r.getAttendees(),
                    checkedIn,
                    phase.code(),
                    phase.text(),
                    canCancel,
                    r.getRegisteredAt());
        }).toList();
        return new PageResult<>(items, total, page, clampedSize);
    }

    public PageResult<ArticleDto.Card> favorites(long memberId, long page, long size) {
        long clampedSize = Math.min(size, MAX_PAGE_SIZE);
        long total = queries.countMyFavorites(memberId);
        if (total == 0) {
            return PageResult.empty(page, clampedSize);
        }
        long offset = (page - 1) * clampedSize;
        List<Long> articleIds = queries.selectMyFavoriteArticleIds(memberId, clampedSize, offset);
        List<ArticleDto.Card> cards = articleQuery.cardsByIds(articleIds);
        return new PageResult<>(cards, total, page, clampedSize);
    }

    public PageResult<MemberCenterDto.ContentItem> contents(long memberId, long page, long size) {
        long clampedSize = Math.min(size, MAX_PAGE_SIZE);
        long total = queries.countMyContents(memberId);
        if (total == 0) {
            return PageResult.empty(page, clampedSize);
        }
        long offset = (page - 1) * clampedSize;
        List<MemberCenterQueryMapper.ContentRow> rows = queries.selectMyContents(memberId, clampedSize, offset);
        if (rows.isEmpty()) {
            return new PageResult<>(List.of(), total, page, clampedSize);
        }

        Set<Long> categoryIds = new HashSet<>();
        Set<Long> articleIds = new HashSet<>();
        Set<Long> postIds = new HashSet<>();
        for (MemberCenterQueryMapper.ContentRow row : rows) {
            if (row.getCategoryId() != null) {
                categoryIds.add(row.getCategoryId());
            }
            if ("article_comment".equals(row.getKind()) && row.getTargetId() != null) {
                articleIds.add(row.getTargetId());
            } else if ("guestbook_comment".equals(row.getKind()) && row.getTargetId() != null) {
                postIds.add(row.getTargetId());
            }
        }

        Map<Long, String> categoryNames = loadCategoryNames(categoryIds);
        // 未上架文章不得泄露标题或链接（AGENTS.md 3.2）
        Map<Long, Article> publishedArticles = articleIds.isEmpty() ? Map.of()
                : articles.selectList(new LambdaQueryWrapper<Article>()
                                .select(Article::getId, Article::getTitle, Article::getStatus)
                                .in(Article::getId, articleIds)
                                .eq(Article::getStatus, ArticleRules.STATUS_PUBLISHED))
                        .stream().collect(Collectors.toMap(Article::getId, a -> a));
        // 他人已下架留言不得泄露内容或链接；本人或公开中的留言才显示摘要
        Map<Long, GuestbookPost> parentPosts = postIds.isEmpty() ? Map.of()
                : guestbookPosts.selectList(new LambdaQueryWrapper<GuestbookPost>()
                                .select(GuestbookPost::getId, GuestbookPost::getMemberId, GuestbookPost::getContent,
                                        GuestbookPost::getStatus)
                                .in(GuestbookPost::getId, postIds))
                        .stream().collect(Collectors.toMap(GuestbookPost::getId, p -> p));

        List<MemberCenterDto.ContentItem> items = rows.stream().map(row -> {
            boolean approved = InteractionRules.STATUS_APPROVED.equals(row.getStatus());
            String statusText = approved ? "公开中" : "已下架";
            String hideReason = approved ? null : row.getHideReason();
            String categoryName = row.getCategoryId() == null ? null : categoryNames.get(row.getCategoryId());
            String targetTitle;
            String targetLink;
            if ("article_comment".equals(row.getKind())) {
                Article target = row.getTargetId() == null ? null : publishedArticles.get(row.getTargetId());
                if (target != null) {
                    targetTitle = target.getTitle();
                    targetLink = "/articles/" + target.getId();
                } else {
                    targetTitle = "文章已下架";
                    targetLink = null;
                }
            } else if ("guestbook_comment".equals(row.getKind())) {
                GuestbookPost parent = row.getTargetId() == null ? null : parentPosts.get(row.getTargetId());
                boolean parentApproved = parent != null && InteractionRules.STATUS_APPROVED.equals(parent.getStatus());
                boolean parentMine = parent != null && Objects.equals(parent.getMemberId(), memberId);
                if (parentApproved) {
                    targetTitle = snippet(parent.getContent());
                    targetLink = "/guestbook";
                } else if (parentMine) {
                    targetTitle = snippet(parent.getContent()) + "（已下架）";
                    targetLink = null;
                } else {
                    targetTitle = "所属留言已下架";
                    targetLink = null;
                }
            } else {
                targetTitle = "校友留言板";
                targetLink = approved ? "/guestbook" : null;
            }
            return new MemberCenterDto.ContentItem(
                    row.getKind(),
                    row.getId(),
                    row.getContent(),
                    row.getStatus(),
                    statusText,
                    hideReason,
                    categoryName,
                    targetTitle,
                    targetLink,
                    row.getCreateTime());
        }).toList();
        return new PageResult<>(items, total, page, clampedSize);
    }

    public MemberCenterDto.Profile profile(long memberId) {
        Member m = members.selectById(memberId);
        if (m == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        boolean wechatBound = wechats.exists(
                new LambdaQueryWrapper<MemberWechat>().eq(MemberWechat::getMemberId, memberId));
        String avatarUrl = avatarResolver.resolve(m.getAvatarFileId());
        return new MemberCenterDto.Profile(
                m.getId(),
                m.getUsername(),
                m.getNickname(),
                m.getRealName(),
                m.getGradYear(),
                m.getMajor(),
                m.getPhone() == null ? "" : m.getPhone(),
                m.getEmail() == null ? "" : m.getEmail(),
                m.getEmailVerifiedAt() != null,
                m.getBio() == null ? "" : m.getBio(),
                wechatBound,
                m.getStatus(),
                avatarUrl);
    }

    /**
     * 更新当前认证会员的个人资料。直接解析 JSON 节点，严格拦截任何只读字段（如 realName、gradYear、id、status 等），
     * 避免框架静默忽略导致越权试探返回 200。
     */
    @Transactional
    public MemberCenterDto.Profile updateProfile(long memberId, JsonNode rawBody) {
        if (rawBody == null || !rawBody.isObject()) {
            throw BizException.badRequest("请求参数有误");
        }
        Set<String> fieldNames = new LinkedHashSet<>(rawBody.propertyNames());
        String fieldError = MemberProfileRules.checkAllowedProfileFields(fieldNames);
        if (fieldError != null) {
            throw BizException.badRequest(fieldError);
        }

        String nickname = optionalString(rawBody, "nickname", "昵称格式有误");
        String major = optionalString(rawBody, "major", "院系专业格式有误");
        String phone = optionalString(rawBody, "phone", "手机号格式有误");
        String bio = optionalString(rawBody, "bio", "个人简介格式有误");

        String error = MemberProfileRules.checkProfileEdit(nickname, major, phone, bio);
        if (error != null) {
            throw BizException.badRequest(error);
        }

        Member existing = members.selectById(memberId);
        if (existing == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }

        String nextNickname = nickname == null ? existing.getNickname() : TextRules.trim(nickname);
        String nextMajor = TextRules.trim(major);
        String trimmedPhone = TextRules.trim(phone);
        String nextPhone = trimmedPhone.isEmpty() ? null : trimmedPhone;
        String trimmedBio = TextRules.trim(bio);
        String nextBio = trimmedBio.isEmpty() ? null : trimmedBio;

        LocalDateTime now = LocalDateTime.now(clock);
        members.update(null, new LambdaUpdateWrapper<Member>()
                .set(Member::getNickname, nextNickname)
                .set(Member::getMajor, nextMajor)
                .set(Member::getPhone, nextPhone)
                .set(Member::getBio, nextBio)
                .set(Member::getUpdateUser, null)
                .set(Member::getUpdateTime, now)
                .eq(Member::getId, memberId));

        log.info("会员已更新个人资料 memberId={}", memberId);
        return profile(memberId);
    }

    private static String optionalString(JsonNode obj, String field, String typeError) {
        if (!obj.has(field)) {
            return null;
        }
        JsonNode value = obj.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw BizException.badRequest(typeError);
        }
        return value.asString();
    }

    private Map<Long, String> loadCategoryNames(Iterable<Long> ids) {
        Set<Long> wanted = new HashSet<>();
        for (Long id : ids) {
            if (id != null) {
                wanted.add(id);
            }
        }
        if (wanted.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> map = new HashMap<>();
        categories.selectByIds(wanted).forEach(c -> map.put(c.getId(), c.getName()));
        return map;
    }

    private static String snippet(String content) {
        String trimmed = TextRules.trim(content);
        if (TextRules.length(trimmed) <= TARGET_SNIPPET_MAX) {
            return trimmed;
        }
        int endIndex = trimmed.offsetByCodePoints(0, TARGET_SNIPPET_MAX);
        return trimmed.substring(0, endIndex) + "…";
    }
}
