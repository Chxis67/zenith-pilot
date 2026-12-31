package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SteadyTest {
    private static final double STILL = Double.NaN;
    private final Steady.Floating floating = new Steady.Floating();

    private int after(int ticks, double rise, boolean glide) {
        for (int i = 0; i < ticks; i++) floating.tick(rise, false, glide);
        return floating.ticks();
    }

    @Test void countsRisingWithoutAGlide() {
        assertEquals(40, after(40, 1.5, false));
        assertEquals(41, after(1, 0, false));
        assertEquals(42, after(1, -0.03, false));
        assertEquals(0, after(1, 1.5, true));
    }

    @Test void goingDownIsNotFloating() {
        after(30, 1.5, false);
        assertEquals(0, after(1, -0.05, false));
    }

    @Test void standingStillCountsLikeTheLastMove() {
        after(1, 1.5, false);
        assertEquals(31, after(30, STILL, false));
        assertEquals(0, after(1, -0.5, false));
        assertEquals(0, after(100, STILL, false));
        after(1, 1.5, true);
        assertEquals(0, after(100, STILL, false));
    }

    @Test void aLookShowsTheGlideUntilTheNextMove() {
        after(20, 1.5, false);
        floating.tick(STILL, true, true);
        assertEquals(0, after(100, STILL, false));
        floating.tick(STILL, true, false);
        assertEquals(11, after(10, STILL, false));
    }

    private static Steady.Backs backs(int count, int between) {
        var backs = new Steady.Backs();
        for (int i = 0; i < count; i++) {
            for (int n = 0; n < between; n++) backs.tick(false);
            backs.tick(true);
        }
        return backs;
    }

    @Test void moveBacksInARowMeanThereIsNoGlide() {
        assertFalse(backs(3, 0).noGlide());
        assertTrue(backs(4, 0).noGlide());
        assertTrue(backs(4, 5).noGlide());
        assertFalse(backs(40, 20).noGlide());
        var started = backs(4, 0);
        started.forget();
        assertFalse(started.noGlide());
    }

    @Test void anAnswerNeedsItsTime() {
        assertTrue(Steady.tooSoon(1, 0));
        assertFalse(Steady.tooSoon(2, 0));
        assertFalse(Steady.tooSoon(1, 2)); // a fast line
        assertTrue(Steady.tooSoon(2, 6));
        assertFalse(Steady.tooSoon(3, 40)); // it may have become faster
    }
}
