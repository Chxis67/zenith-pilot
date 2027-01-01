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
        int before = 0;
        for (int i = 0; i < 12; i++) {
            watch.failed("x");
            assertTrue(watch.rest() == Math.min(LONGEST_REST, 2 * before) || i == 0);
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

    // ---- when it tells that the saving has stopped working ----

    /** Fails a second after each start. @return how often until it was told, or -1 */
    private int failsUntilTold(int most) {
        for (int i = 1; i <= most; i++) {
            fly(20);
            watch.failed("x");
            if (watch.stopped() != null) return i;
            fly(watch.rest());
        }
        return -1;
    }

    /** Moved back without a break while the chestplate is on, and for so many ticks longer. */
    private void storm(int longer) {
        while (!watch.resting()) {
            watch.pulled();
            fly(1);
        }
        for (int i = 0; i < longer; i++) {
            watch.pulled();
            fly(1);
        }
        fly(watch.rest());
    }

    @Test void tellsOnceThatItHasStopped() {
        assertEquals(ENDS, failsUntilTold(50));
        assertTrue(on + off > LASTS);
        assertEquals(-1, failsUntilTold(50), "never again while it goes on like that");
        watch.reset();
        assertEquals(-1, failsUntilTold(50), "also on another connection");
        fly(WELL - 100);
        assertEquals(-1, failsUntilTold(20), "that wasn't long enough");
        fly(WELL + 1);
        assertEquals(ENDS, failsUntilTold(50), "it worked for a while, so this is new");
    }

    @Test void tellsAgainWhenSomeoneTurnedItOnAgain() {
        failsUntilTold(50);
        int rest = watch.rest();
        watch.tryAgain();
        assertEquals(rest, watch.rest(), "it doesn't start sooner");
        fly(rest);
        assertEquals(ENDS, failsUntilTold(50));
    }

    @Test void aLagSpikeIsNotTold() {
        for (int spike = 0; spike < 50; spike++) {
            assertEquals(-1, failsUntilTold(ENDS - 1));
            fly(WORKS + 1);
            storm(60);
            storm(250);
            fly(WORKS + 1);
            assertNull(watch.stopped());
        }
    }

    @Test void stormsCountOnlyWhenTheElytraEndsThem() {
        for (int i = 0; i < 60; i++) {
            storm(250);
            assertNull(watch.stopped(), "the server does that with the elytra on, too");
        }
        int storms = 0;
        for (String told = null; told == null; told = watch.stopped()) {
            storm(0);
            assertTrue(++storms < 20);
        }
        assertTrue(storms > ENDS, "that would be less than five minutes");
    }

    @Test void oneComparisonIsNotEnough() {
        fly(1);
        for (int i = 1; i <= BLAMES; i++) {
            while (!watch.resting()) bursts(1, MINUTE / 8);
            fly(COMPARE);
            assertTrue(watch.rest() > LONGEST_REST - 100);
            assertEquals(i == BLAMES, watch.stopped() != null);
            fly(LONGEST_REST);
        }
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
