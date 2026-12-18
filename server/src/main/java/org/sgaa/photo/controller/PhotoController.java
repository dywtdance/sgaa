package org.sgaa.photo.controller;

import java.util.List;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.photo.dto.PhotoDto;
import org.sgaa.photo.service.PhotoService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/**
 * 前台照片墙公开接口（游客与会员均可浏览，仅展示已上架照片；按 SPEC 4.2 不开放评论）。
 */
@RestController
@RequestMapping("/photos")
@RequiredArgsConstructor
public class PhotoController {

    private final PhotoService service;

    @GetMapping("/categories")
    public ApiResponse<List<PhotoDto.CategoryOption>> categories() {
        return ApiResponse.ok(service.categories());
    }

    @GetMapping
    public ApiResponse<PageResult<PhotoDto.PublicItem>> page(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "12") long size) {
        return ApiResponse.ok(service.page(categoryId, page, size));
    }
}
