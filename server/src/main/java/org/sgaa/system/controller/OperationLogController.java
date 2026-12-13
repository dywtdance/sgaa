package org.sgaa.system.controller;

import java.time.LocalDate;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.system.dto.OperationLogDto;
import org.sgaa.system.service.OperationLogService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

/** 操作日志（页面 OperationLog）。from、to 为日期（含当天），格式 yyyy-MM-dd。 */
@RestController
@RequestMapping("/admin/operation-logs")
@RequiredArgsConstructor
public class OperationLogController {

    private final OperationLogService service;

    @GetMapping
    @PreAuthorize("hasAuthority('operation-log:view')")
    public ApiResponse<PageResult<OperationLogDto.Item>> page(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size) {
        return ApiResponse.ok(service.page(userId, module, action, from, to, page, size));
    }
}
