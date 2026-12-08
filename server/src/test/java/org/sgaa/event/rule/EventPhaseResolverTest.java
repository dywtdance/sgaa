package org.sgaa.event.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class EventPhaseResolverTest {

    private static final LocalDateTime DEADLINE = LocalDateTime.of(2027, 3, 1, 18, 0);
    private static final LocalDateTime END = LocalDateTime.of(2027, 3, 8, 21, 0);

    private static EventPhase at(String status, int capacity, int registered, LocalDateTime now) {
        return EventPhaseResolver.resolve(status, END, DEADLINE, capacity, registered, now);
    }

    @Test
    void openBeforeDeadline() {
        EventPhase phase = at("published", 50, 10, DEADLINE.minusDays(1));
        assertEquals(EventPhase.OPEN, phase);
        assertTrue(phase.isRegistrationOpen());
    }

    @Test
    void unpublishedFirst() {
        assertEquals(EventPhase.UNPUBLISHED, at("unpublished", 50, 0, END.plusDays(1)));
        assertEquals(EventPhase.UNPUBLISHED, at(null, 50, 0, DEADLINE.minusDays(1)));
    }

    @Test
    void endedBeatsDeadlineAndFull() {
        assertEquals(EventPhase.ENDED, at("published", 10, 10, END.plusSeconds(1)));
        assertEquals(EventPhase.ENDED, at("closed", 10, 10, END.plusSeconds(1)));
    }

    @Test
    void exactlyAtTimesIsNotYetPassed() {
        assertEquals(EventPhase.OPEN, at("published", 0, 0, DEADLINE), "等于截止时间仍可报名，与原型一致");
        assertEquals(EventPhase.DEADLINE, at("published", 0, 0, END), "等于结束时间未结束，但早已过截止");
    }

    @Test
    void deadlineByTimeOrManualClose() {
        assertEquals(EventPhase.DEADLINE, at("published", 50, 0, DEADLINE.plusMinutes(1)));
        assertEquals(EventPhase.DEADLINE, at("closed", 50, 0, DEADLINE.minusDays(3)));
        assertEquals(EventPhase.DEADLINE, at("closed", 10, 10, DEADLINE.minusDays(3)), "截止优先于名额已满");
    }

    @Test
    void fullOnlyWithCapacity() {
        assertEquals(EventPhase.FULL, at("published", 10, 10, DEADLINE.minusDays(1)));
        assertEquals(EventPhase.FULL, at("published", 10, 11, DEADLINE.minusDays(1)));
        assertEquals(EventPhase.OPEN, at("published", 0, 999, DEADLINE.minusDays(1)), "名额 0 表示不限");
        assertFalse(EventPhase.FULL.isRegistrationOpen());
    }
}
