package org.sgaa.auth.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class SliderCaptchaRulesTest {

    /** 人手拖动：先快后慢，间隔不均匀。 */
    private static final int[][] HUMAN = {{0, 0}, {48, 12}, {95, 40}, {160, 78}, {231, 101}, {302, 113}, {390, 118},
        {455, 120}};

    @Test
    void acceptsAHumanDragThatLandsOnTheGap() {
        assertNull(SliderCaptchaRules.check(120, 120, HUMAN));
        assertNull(SliderCaptchaRules.check(125, 120, HUMAN), "差 5 像素以内算对准");
        assertNull(SliderCaptchaRules.check(115, 120, HUMAN));
    }

    @Test
    void rejectsAMiss() {
        assertEquals("offset", SliderCaptchaRules.check(126, 120, HUMAN));
        assertEquals("offset", SliderCaptchaRules.check(60, 120, HUMAN));
    }

    @Test
    void rejectsMissingOrMalformedTracks() {
        assertEquals("track_size", SliderCaptchaRules.check(120, 120, null));
        assertEquals("track_size", SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {400, 60}, {800, 120}}));
        assertEquals("track_size", SliderCaptchaRules.check(120, 120, new int[601][2]));
        assertEquals("track_format", SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {100}, {300, 60}, {500, 120}}));
        assertEquals("track_format", SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, null, {300, 60}, {500, 120}}));
        assertEquals("track_time", SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {300, 40}, {200, 80}, {500, 120}}));
    }

    @Test
    void rejectsDragsThatAreTooFastOrTooSlow() {
        assertEquals("too_fast", SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {80, 50}, {150, 100}, {299, 120}}));
        assertNull(SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {80, 50}, {150, 100}, {300, 120}}));
        assertEquals("too_slow",
                SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {80, 50}, {150, 100}, {60_001, 120}}));
    }

    @Test
    void trackMustEndWhereThePieceWasDropped() {
        assertEquals("track_end", SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {120, 40}, {260, 80}, {400, 117}}));
        assertNull(SliderCaptchaRules.check(120, 120, new int[][] {{0, 0}, {120, 40}, {260, 80}, {400, 118}}));
    }

    @Test
    void perfectlyUniformDragLooksLikeAScript() {
        int[][] script = new int[13][];
        for (int i = 0; i < script.length; i++) {
            script[i] = new int[] {i * 40, i * 10};
        }
        assertEquals("mechanical", SliderCaptchaRules.check(120, 120, script));

        // 键盘方向键：每次移动的距离相同，但按键间隔不会分毫不差
        int[][] keyboard = new int[13][];
        int t = 0;
        for (int i = 0; i < keyboard.length; i++) {
            keyboard[i] = new int[] {t, i * 10};
            t += 90 + (i % 3) * 7;
        }
        assertNull(SliderCaptchaRules.check(120, 120, keyboard));
    }
}
