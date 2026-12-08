package org.sgaa.event.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;
import java.util.Random;

import org.junit.jupiter.api.Test;

class RegistrationRulesTest {

    @Test
    void remaining() {
        assertEquals(OptionalInt.empty(), RegistrationRules.remaining(0, 99));
        assertEquals(OptionalInt.of(3), RegistrationRules.remaining(10, 7));
        assertEquals(OptionalInt.of(0), RegistrationRules.remaining(10, 12), "超员数据也不返回负数");
    }

    @Test
    void attendeesExamples() {
        assertTrue(RegistrationRules.isValidAttendees(1, 0, 0));
        assertTrue(RegistrationRules.isValidAttendees(5, 0, 1000), "不限名额");
        assertFalse(RegistrationRules.isValidAttendees(0, 0, 0));
        assertFalse(RegistrationRules.isValidAttendees(6, 0, 0));
        assertTrue(RegistrationRules.isValidAttendees(3, 10, 7));
        assertFalse(RegistrationRules.isValidAttendees(4, 10, 7), "超过剩余名额");
        assertFalse(RegistrationRules.isValidAttendees(1, 10, 10), "名额已满");
    }

    /** 原型 Property 6：报名人数与名额约束。与按定义直接写出的判断逐一比对。 */
    @Test
    void attendeesProperty() {
        Random random = new Random(6L);
        for (int i = 0; i < 2000; i++) {
            int n = random.nextInt(9) - 1;            // -1..7
            int capacity = random.nextInt(4) == 0 ? 0 : random.nextInt(30);
            int registered = random.nextInt(35);
            boolean expected = n >= 1 && n <= 5 && (capacity == 0 || n <= Math.max(0, capacity - registered));
            assertEquals(expected, RegistrationRules.isValidAttendees(n, capacity, registered),
                    "n=" + n + " capacity=" + capacity + " registered=" + registered);
        }
    }
}
