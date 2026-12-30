package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TotemsTest {
    private static String after(Totems t, long at, int left, int limit, boolean stranger) {
        t.pop(at, stranger);
        assertNull(t.tick(at + 100, left, limit), "the count isn't known yet");
        var d = t.tick(at + 700, left, limit);
        assertNotNull(d);
        assertNull(t.tick(at + 800, left, limit), "tells once");
        assertEquals(left, d.left());
        assertEquals(d.out(), t.out());
        return d.out();
    }

    @Test void goesOnWhileThereAreEnough() {
        Totems t = new Totems();
        assertNull(t.tick(0, 5, 2));
        assertNull(after(t, 1_000_000, 2, 2, false));
        assertTrue(t.shaken(1_020_000));
        assertFalse(t.shaken(1_100_000));
        assertNull(after(t, 1_200_000, 2, 2, false), "more than two minutes later");
        assertEquals("a totem was used and only 1 is left", after(t, 1_500_000, 1, 2, false));
        assertFalse(t.shaken(1_501_000), "it leaves anyway");
    }

    @Test void leavesWhateverIsLeft() {
        Totems t = new Totems();
        assertNull(after(t, 1_000_000, 9, 2, false));
        assertEquals("two totems were used within two minutes", after(t, 1_110_000, 8, 2, false));
        assertNotNull(after(new Totems(), 1_000_000, 9, 2, true), "someone is near");
        assertNotNull(after(new Totems(), 1_000_000, 9, Totems.ALWAYS, false));
        t.reset();
        assertNull(t.out());
        assertNotNull(after(t, 1_120_000, 7, 2, false), "also right after coming back");
    }

    /** Two before the first is even counted. */
    @Test void twoAtOnce() {
        Totems t = new Totems();
        t.pop(1000, false);
        t.pop(1200, false);
        assertNotNull(t.tick(2000, 9, 2).out());
    }

    @Test void theFirstOneNeverEndsTheTrip() {
        for (int limit = 1; limit < 20; limit++) assertNull(after(new Totems(), 1000, Totems.needed(limit) - 1, limit, false));
        assertEquals(3, Totems.needed(Totems.USUAL));
    }
}
