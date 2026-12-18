package org.sgaa.common.file;

import org.sgaa.common.ApiResponse;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;

/**
 * POST /api/admin/files/images：multipart 表单 file + bizType。返回 upload_file.id 及可直接预览的地址。
 * 用途同时限定目录和后台编辑权限，会员头像不走后台上传。
 */
@RestController
@RequestMapping("/admin/files")
@RequiredArgsConstructor
public class AdminImageController {

    private final ImageUploadService service;

    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("""
            (#bizType == 'photo' and hasAuthority('photo:edit')) or
            (#bizType == 'event_cover' and hasAuthority('event:edit')) or
            (#bizType == 'site' and hasAuthority('site:setting')) or
            ((#bizType == 'article_cover' or #bizType == 'article_content') and hasAuthority('article:edit'))
            """)
    public ApiResponse<ImageUploadService.Result> upload(@RequestParam String bizType,
            @RequestParam(required = false) MultipartFile file) {
        return ApiResponse.ok(service.upload(bizType, file));
    }
}
