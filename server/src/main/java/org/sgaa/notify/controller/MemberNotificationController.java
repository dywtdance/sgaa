package org.sgaa.notify.controller;

import org.sgaa.common.ApiResponse;
import org.sgaa.common.PageResult;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.notify.dto.NotificationDto;
import org.sgaa.notify.service.NotificationInboxService;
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
 * 会员的站内通知（前台“我的通知”与顶栏铃铛）。所有已登录会员都能看，不论认证状态。
 * 临时密码改密前也能访问（config.SecurityConfig）：微信内免密登录的会员要在这里看到管理员重置的临时密码，才能去改密。
 */
@RestController
@RequestMapping("/me/notifications")
@RequiredArgsConstructor
public class MemberNotificationController {

    private final NotificationInboxService inbox;

    @GetMapping
    public ApiResponse<PageResult<NotificationDto.Item>> page(@AuthenticationPrincipal MemberPrincipal me,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) long size) {
        return ApiResponse.ok(inbox.memberPage(me.id(), page, size));
    }

    @GetMapping("/unread-count")
    public ApiResponse<NotificationDto.UnreadCount> unreadCount(@AuthenticationPrincipal MemberPrincipal me) {
        return ApiResponse.ok(new NotificationDto.UnreadCount(inbox.memberUnread(me.id())));
    }

    /** 标记已读；不传 ids 表示全部已读。 */
    @PostMapping("/read")
    public ApiResponse<Void> read(@AuthenticationPrincipal MemberPrincipal me,
            @Valid @RequestBody(required = false) NotificationDto.ReadRequest body) {
        inbox.memberMarkRead(me.id(), body == null ? null : body.ids());
        return ApiResponse.ok();
    }
}
