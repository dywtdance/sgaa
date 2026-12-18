package org.sgaa.event.rule;

import java.util.OptionalInt;

/**
 * 活动报名人数与名额规则（docs/spec/SPEC.md 4.4 节）。移植自原型 isValidAttendees、getEventRemaining。
 *
 * <p>这里只做提交前的校验；真正防超员靠数据库条件更新（docs/database.md 4.4 节），两者都要有。
 */
public final class RegistrationRules {

    public static final int MIN_ATTENDEES = 1;
    public static final int MAX_ATTENDEES = 5;

    private RegistrationRules() {
    }

    /**
     * 剩余名额。
     *
     * @param capacity        名额，0 或负数表示不限
     * @param registeredCount 有效报名人数之和
     * @return 不限名额时为空；否则为不小于 0 的剩余数
     */
    public static OptionalInt remaining(int capacity, int registeredCount) {
        if (capacity <= 0) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(Math.max(0, capacity - registeredCount));
    }

    /** 报名人数在 1–5 之间，且不超过剩余名额。 */
    public static boolean isValidAttendees(int attendees, int capacity, int registeredCount) {
        if (attendees < MIN_ATTENDEES || attendees > MAX_ATTENDEES) {
            return false;
        }
        OptionalInt left = remaining(capacity, registeredCount);
        return left.isEmpty() || attendees <= left.getAsInt();
    }
}
