package org.sgaa.system.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.system.dto.MonitorDto;
import org.sgaa.system.service.MonitorService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** 服务监控（页面 ServerMonitor）：服务器、后端进程、数据库连接池、MySQL / Redis / 邮件的当前状态。页面每 10 秒取一次。 */
@RestController
@RequestMapping("/admin/monitor")
@RequiredArgsConstructor
public class MonitorController {

    private final MonitorService service;

    @GetMapping
    @PreAuthorize("hasAuthority('monitor:view')")
    public ResponseEntity<ApiResponse<MonitorDto.Snapshot>> snapshot() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.snapshot()));
    }
}
