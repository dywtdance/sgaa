package org.sgaa.notify.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.sgaa.auth.rule.TempPasswords;

class TempPasswordNoticeTest {

    private static final LocalDateTime EXPIRES = LocalDateTime.of(2026, 12, 16, 15, 30, 45);

    @Test
    void contentCarriesThePasswordAndItsDeadline() {
        String content = TempPasswordNotice.content("Ab3dEf7hJk9m", EXPIRES);
        assertTrue(content.contains("临时密码：Ab3dEf7hJk9m，2026-12-16 15:30 前有效"), content);
        assertTrue(content.contains("联系秘书处"));
    }

    @Test
    void invalidateReplacesOnlyThePassword() {
        String content = TempPasswordNotice.content("Ab3dEf7hJk9m", EXPIRES);
        String invalid = TempPasswordNotice.invalidate(content);
        assertFalse(invalid.contains("Ab3dEf7hJk9m"));
        assertTrue(invalid.contains("临时密码：已失效，2026-12-16 15:30 前有效"), invalid);
        assertEquals(invalid, TempPasswordNotice.invalidate(invalid), "改写过的再改写一次不变");
    }

    @Test
    void invalidateLeavesOtherContentAlone() {
        assertEquals("欢迎加入校友会！", TempPasswordNotice.invalidate("欢迎加入校友会！"));
        assertNull(TempPasswordNotice.invalidate(null));
    }

    @Test
    void everyGeneratedPasswordIsRecognised() {
        Random random = new Random(20261213L);
        for (int i = 0; i < 500; i++) {
            String temp = TempPasswords.generate(random);
            String invalid = TempPasswordNotice.invalidate(TempPasswordNotice.content(temp, EXPIRES));
            assertFalse(invalid.contains(temp), temp);
        }
    }

    @Test
    void expiredFromTheDeadlineOn() {
        assertFalse(TempPasswordNotice.expired(EXPIRES, EXPIRES.minusSeconds(1)));
        assertTrue(TempPasswordNotice.expired(EXPIRES, EXPIRES));
        assertTrue(TempPasswordNotice.expired(EXPIRES, EXPIRES.plusDays(1)));
        assertFalse(TempPasswordNotice.expired(null, EXPIRES), "没有截止时间的不是临时密码通知");
    }
}
