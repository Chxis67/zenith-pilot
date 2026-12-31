package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NowhereTest {
    private final Nowhere n = new Nowhere();

    /** @return whether it leaves with one move-back every so many ticks, each so far from the last */
    private boolean leaves(int backs, int every, double step) {
        for (int i = 0; i < backs; i++) for (int t = 1; t <= every; t++) if (n.tick(t == every, i * step, 100, 0)) return true;
        return false;
    }

    @Test void onlyInARowAndInOnePlace() {
        assertTrue(leaves(Nowhere.MOST, 2, 0));
        n.forget();
        assertFalse(leaves(Nowhere.MOST - 1, 2, 0));
        n.forget();
        assertTrue(leaves(Nowhere.MOST, Nowhere.BETWEEN, 0), "a slow line");
        n.forget();
        assertFalse(leaves(500, Nowhere.BETWEEN + 1, 0));
        n.forget();
        assertFalse(leaves(500, 2, 1), "it gets on");
    }

    @Test void timeAloneNeverCounts() {
        leaves(Nowhere.MOST - 1, 2, 0);
        for (int t = 0; t < 20_000; t++) assertFalse(n.tick(false, 0, 100, 0));
        assertFalse(n.tick(true, 0, 100, 0));
    }

    @Test void theSamePlaceSoonAfter() {
        assertFalse(n.again(0, 100, 0, 1000));
        assertTrue(n.again(5, 100, 5, 200_000));
        assertFalse(n.again(500, 100, 0, 300_000), "somewhere else");
        assertFalse(n.again(500, 100, 0, 300_000 + 2 * 3_600_000L), "long ago");
    }
}
