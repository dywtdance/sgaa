package org.sgaa.interaction.controller;

import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.interaction.dto.CommentDto;
import org.sgaa.interaction.dto.GuestbookDto;
import org.sgaa.interaction.service.GuestbookService;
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
 * 留言板（docs/spec/SPEC.md 4.5 节）。
 * 列表、详情、主题标签与回复列表游客可看（config.SecurityConfig.MEMBER_PUBLIC）；发表留言与回复只给认证会员。
 */
@RestController
@RequestMapping("/guestbook")
@RequiredArgsConstructor
public class GuestbookController {

    private final GuestbookService service;

    @GetMapping("/categories")
    public ApiResponse<List<GuestbookDto.CategoryItem>> categories() {
        return ApiResponse.ok(service.categories());
    }

    @GetMapping
    public ApiResponse<PageResult<GuestbookDto.PostItem>> page(@AuthenticationPrincipal MemberPrincipal me,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(GuestbookService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(service.page(categoryId, me == null ? null : me.id(), page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<GuestbookDto.PostItem> detail(@AuthenticationPrincipal MemberPrincipal me,
            @PathVariable long id) {
        return ApiResponse.ok(service.detail(id, me == null ? null : me.id()));
    }

    @GetMapping("/{id}/comments")
    public ApiResponse<PageResult<CommentDto.Item>> comments(@AuthenticationPrincipal MemberPrincipal me,
            @PathVariable long id,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(GuestbookService.MAX_PAGE_SIZE) long size) {
        return ApiResponse.ok(service.comments(id, me == null ? null : me.id(), page, size));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<GuestbookDto.PostItem> createPost(@AuthenticationPrincipal MemberPrincipal me,
            @Valid @RequestBody GuestbookDto.CreatePostRequest body) {
        return ApiResponse.ok(service.createPost(me.id(), body));
    }

    @PostMapping("/{id}/comments")
    @PreAuthorize("hasAuthority('MEMBER_APPROVED')")
    public ApiResponse<CommentDto.Item> createComment(@AuthenticationPrincipal MemberPrincipal me,
            @PathVariable long id, @Valid @RequestBody CommentDto.CreateRequest body) {
        return ApiResponse.ok(service.createComment(me.id(), id, body.content()));
    }
}
