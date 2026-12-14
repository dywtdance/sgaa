package org.sgaa.notify.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.notify.dto.NotificationDto;
import org.sgaa.notify.service.NotificationInboxService;
import org.sgaa.system.security.AdminPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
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
 * 后台账号自己的通知（后台顶栏铃铛）。路径在 /admin/me/ 下：只处理当前账号自己的数据，只要求登录，
 * 能看到哪些通知由账号拥有的权限决定（NotificationInboxService），所以不另设权限点（AGENTS.md 3.2）。
 */
@RestController
@RequestMapping("/admin/me/notifications")
@RequiredArgsConstructor
public class AdminNotificationController {

    private final NotificationInboxService inbox;

    @GetMapping
    public ApiResponse<PageResult<NotificationDto.Item>> page(@AuthenticationPrincipal AdminPrincipal me,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) long size) {
        return ApiResponse.ok(inbox.adminPage(me, page, size));
    }

    @GetMapping("/unread-count")
    public ApiResponse<NotificationDto.UnreadCount> unreadCount(@AuthenticationPrincipal AdminPrincipal me) {
        return ApiResponse.ok(new NotificationDto.UnreadCount(inbox.adminUnread(me)));
    }

    /** 标记已读；不传 ids 表示全部已读。 */
    @PostMapping("/read")
    public ApiResponse<Void> read(@AuthenticationPrincipal AdminPrincipal me,
            @Valid @RequestBody(required = false) NotificationDto.ReadRequest body) {
        inbox.adminMarkRead(me, body == null ? null : body.ids());
        return ApiResponse.ok();
    }
}
