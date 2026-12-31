package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static dev.chxis.zenithpilot.fly.SaverWatch.*;
import static org.junit.jupiter.api.Assertions.*;

class SaverWatchTest {
    private final SaverWatch watch = new SaverWatch();
    private int uses = 400, on, off;

    private void fly(int ticks) {
        for (int i = 0; i < ticks; i++) {
            boolean plate = !watch.resting();
            if (plate) on++;
            else off++;
            watch.tick(plate, uses);
        }
    }

    /** Moves back in bursts of 5, this many ticks apart. */
    private void bursts(int count, int apart) {
        for (int i = 0; i < count; i++) {
            for (int j = 0; j < 5; j++) {
                watch.pulled();
                fly(6);
            }
            fly(apart - 30);
        }
    }

    @Test void theFlightOf2026_12_30() {
        // About one burst a minute, with and without the chestplate, for ten hours.
        bursts(600, MINUTE);
        assertEquals(600, watch.bursts());
        assertEquals(3000, watch.pulls());
        assertEquals(0, off);
    }

    @Test void oneBurstIsNoReason() {
        for (int i = 0; i < 9; i++) {
            watch.pulled();
            fly(4);
        }
        assertFalse(watch.resting());
        assertEquals(1, watch.bursts());
        assertNull(watch.news());
    }

    @Test void justAsManyWithoutIt() {
        // Eight a minute for ten hours: it looks once.
        bursts(8 * 60 * 10, MINUTE / 8);
        assertEquals(COMPARE, off, 1);
    }

    @Test void theWorstHourOfTheNight() {
        // 63 bursts an hour, and up to four times that for a while.
        bursts(63, 60 * MINUTE / 63);
        bursts(60, MINUTE / 4);
        assertEquals(0, off);
    }

    @Test void moreWithIt() {
        fly(1);
        while (!watch.resting()) bursts(1, MINUTE / 8);
        fly(COMPARE);
        assertTrue(watch.rest() > LONGEST_REST - 100);
        assertNotNull(watch.news());
        fly(LONGEST_REST);
        assertFalse(watch.resting());
    }

    @Test void neverEndingBurst() {
        fly(1);
        for (int i = 0; i < STORM + 10 && !watch.resting(); i++) {
            watch.pulled();
            fly(1);
        }
        assertEquals(STORM_REST, watch.rest());
    }

    @Test void failuresRestLongerEachTime() {
        int before = FIRST_REST / 2;
        for (int i = 0; i < BROKEN + 2; i++) {
            watch.failed("x");
            assertEquals(i < BROKEN ? Math.min(SHORT_REST, 2 * before) : LONGEST_REST, watch.rest());
            before = watch.rest();
            watch.failed("not twice");
            assertEquals(before, watch.rest());
            assertEquals("x", watch.news());
            assertNull(watch.news());
            fly(before);
            assertFalse(watch.resting());
        }
        assertEquals(LONGEST_REST, before);
        fly(WORKS + 1);
        watch.failed("x");
        assertEquals(FIRST_REST, watch.rest());
    }

    @Test void wearingOut() {
        fly(5);
        for (int i = 0; i < WEAR_MOST; i++) {
            assertFalse(watch.resting());
            uses--;
            fly(60);
        }
        assertTrue(watch.resting());
    }

    @Test void aLittleWearOrAnotherElytraIsFine() {
        fly(5);
        for (int i = 0; i < 30; i++) {
            uses--;
            fly(MINUTE / 3);
        }
        uses = 20;
        fly(5);
        uses = 432;
        fly(5);
        uses = -1;
        fly(5);
        assertEquals(0, off);
    }

    @Test void wearWithoutTheChestplateDoesNotCount() {
        for (int i = 0; i < 50; i++) {
            uses--;
            watch.tick(false, uses);
        }
        watch.tick(true, --uses);
        assertFalse(watch.resting());
    }

    @Test void resetForgetsAll() {
        watch.failed("x");
        watch.reset();
        assertFalse(watch.resting());
        assertNull(watch.news());
        watch.failed("x");
        assertEquals(FIRST_REST, watch.rest());
    }
}
