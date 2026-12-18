package org.sgaa.article.controller;

import java.util.List;

import org.sgaa.article.dto.ArticleDto;
import org.sgaa.article.service.ArticleQueryService;
import org.sgaa.article.service.ArticleReactionService;
import org.sgaa.article.service.ArticleViewService;
import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.member.security.MemberPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

/**
 * 前台文章（docs/spec/SPEC.md 4.3 节）。路径整体登记在 config.SecurityConfig.MEMBER_PUBLIC：
 * 列表、详情、分类与阅读计数游客可用；点赞、收藏只给认证会员，方法上写 {@code hasAuthority('MEMBER_APPROVED')}，
 * 游客得到 401、待审核 / 已驳回 40301、已停用 40302（member.rule.InteractionAccess）。
 */
@RestController
@RequestMapping("/articles")
@RequiredArgsConstructor
public class ArticleController {

    private final ArticleQueryService query;
    private final ArticleViewService views;
    private final ArticleReactionService reactions;

    /** @param favorites 只看我的收藏（仅认证会员） */
    @GetMapping
    public ApiResponse<PageResult<ArticleDto.Card>> page(@AuthenticationPrincipal MemberPrincipal me,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean favorites,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(ArticleQueryService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(query.page(me, categoryId, keyword, favorites, page, size));
    }

    @GetMapping("/categories")
    public ApiResponse<List<ArticleDto.Category>> categories() {
        return ApiResponse.ok(query.categories());
    }

    @GetMapping("/{id}")
    public ApiResponse<ArticleDto.Detail> detail(@AuthenticationPrincipal MemberPrincipal me, @PathVariable long id) {
        return ApiResponse.ok(query.detail(id, me));
    }

    /** 打开详情页时由前端调用一次；同一读者重复调用不重复计数（article.rule.ArticleViewRules）。 */
    @PostMapping("/{id}/view")
    public ApiResponse<ArticleDto.ViewResult> view(@AuthenticationPrincipal MemberPrincipal me, @PathVariable long id,
            @Valid @RequestBody(required = false) ArticleDto.ViewRequest body, HttpServletRequest request) {
        return ApiResponse.ok(views.record(id, me == null ? null : me.id(), body == null ? null : body.visitorId(),
                ClientInfo.of(request).ip()));
    }

    @PostMapping("/{id}/like")
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<ArticleDto.Reaction> like(@AuthenticationPrincipal MemberPrincipal me, @PathVariable long id) {
        return ApiResponse.ok(reactions.like(me.id(), id));
    }

    @DeleteMapping("/{id}/like")
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<ArticleDto.Reaction> unlike(@AuthenticationPrincipal MemberPrincipal me, @PathVariable long id) {
        return ApiResponse.ok(reactions.unlike(me.id(), id));
    }

    @PostMapping("/{id}/favorite")
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<ArticleDto.Reaction> favorite(@AuthenticationPrincipal MemberPrincipal me,
            @PathVariable long id) {
        return ApiResponse.ok(reactions.favorite(me.id(), id));
    }

    @DeleteMapping("/{id}/favorite")
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<ArticleDto.Reaction> unfavorite(@AuthenticationPrincipal MemberPrincipal me,
            @PathVariable long id) {
        return ApiResponse.ok(reactions.unfavorite(me.id(), id));
    }
}
