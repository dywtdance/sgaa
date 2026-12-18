package org.sgaa.interaction.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.interaction.dto.CommentDto;
import org.sgaa.interaction.service.ArticleCommentService;
import org.sgaa.member.security.MemberPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

/**
 * 文章评论。列表游客可看（路径在 config.SecurityConfig.MEMBER_PUBLIC）；发表只给认证会员。
 */
@RestController
@RequestMapping("/articles/{articleId}/comments")
@RequiredArgsConstructor
public class ArticleCommentController {

    private final ArticleCommentService service;

    @GetMapping
    public ApiResponse<PageResult<CommentDto.Item>> page(@AuthenticationPrincipal MemberPrincipal me,
            @PathVariable long articleId,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ArticleCommentService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(service.page(articleId, me == null ? null : me.id(), page, size));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<CommentDto.Item> create(@AuthenticationPrincipal MemberPrincipal me,
            @PathVariable long articleId, @Valid @RequestBody CommentDto.CreateRequest body) {
        return ApiResponse.ok(service.create(me.id(), articleId, body.content()));
    }
}
