package org.sgaa.event.rule;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 按时间自动判定活动状态（docs/spec/SPEC.md 4.4 节），优先级从上到下：
 * <ol>
 *   <li>未上架 → 已下架</li>
 *   <li>当前时间晚于结束时间 → 已结束</li>
 *   <li>晚于报名截止时间，或管理员设为截止报名（status = closed）→ 报名已截止</li>
 *   <li>有效报名人数达到名额上限 → 名额已满</li>
 *   <li>其余 → 报名中</li>
 * </ol>
 * 移植自原型 eventStatusInfo；时间比较与原型一样用“严格晚于”。
 */
public final class EventPhaseResolver {

    /** event.status 的取值。 */
    public static final String STATUS_PUBLISHED = "published";
    public static final String STATUS_CLOSED = "closed";
    public static final String STATUS_UNPUBLISHED = "unpublished";

    private EventPhaseResolver() {
    }

    public static EventPhase resolve(String status, LocalDateTime endTime, LocalDateTime regDeadline,
                                     int capacity, int registeredCount, LocalDateTime now) {
        Objects.requireNonNull(now, "now");
        if (status == null || STATUS_UNPUBLISHED.equals(status)) {
            return EventPhase.UNPUBLISHED;
        }
        if (endTime != null && now.isAfter(endTime)) {
            return EventPhase.ENDED;
        }
        if (STATUS_CLOSED.equals(status) || (regDeadline != null && now.isAfter(regDeadline))) {
            return EventPhase.DEADLINE;
        }
        if (capacity > 0 && registeredCount >= capacity) {
            return EventPhase.FULL;
        }
        return EventPhase.OPEN;
    }
}
