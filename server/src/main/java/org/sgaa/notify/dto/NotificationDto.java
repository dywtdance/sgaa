package org.sgaa.notify.dto;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.validation.constraints.Size;

/** 站内通知收件箱的请求与返回体（notify.controller 下的会员与后台两个控制器共用）。 */
public final class NotificationDto {

    private NotificationDto() {
    }

    /**
     * @param type 事件编码，如 member.approved、password.reset、member.applied
     * @param link 点击后跳转的路径（前台或后台各自的路由），可为空
     */
    public record Item(long id, String type, String title, String content, String link, boolean read,
            LocalDateTime createTime) {
    }

    public record UnreadCount(long count) {
    }

    /** @param ids 要标记为已读的通知；为空表示全部已读 */
    public record ReadRequest(@Size(max = 100, message = "一次最多标记 100 条") List<Long> ids) {
    }
}
