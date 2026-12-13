package org.sgaa.system.dto;

import java.time.LocalDateTime;

/** 操作日志查询（system.controller.OperationLogController）。 */
public final class OperationLogDto {

    private OperationLogDto() {
    }

    /** @param detail 原样返回 JSON 字符串 */
    public record Item(long id, long userId, String username, String realName, String module, String action,
            String targetType, Long targetId, String detail, String ip, LocalDateTime createTime) {
    }
}
