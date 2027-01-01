package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HitsTest {
    private final Hits hits = new Hits();

    private void ticks(int many, float health) { for (int i = 0; i < many; i++) hits.tick(health); }

    @Test void leavesRoomForOneMoreLikeTheLast() {
        ticks(5, 20);
        hits.hit();
        ticks(1, 16);
        assertFalse(hits.enough(16, 8));
        ticks(20, 16);
        hits.hit();
        ticks(1, 12);
        assertTrue(hits.enough(12, 8));
        assertFalse(hits.enough(12.1f, 8));
    }

    /** The golden hearts come in another packet, a moment later. */
    @Test void addsUpWhatOneHitTook() {
        ticks(5, 24);
        hits.hit();
        ticks(1, 22);
        ticks(2, 16);
        assertTrue(hits.enough(16, 8));
    }

    @Test void onlySmallOnesEndAtTen() {
        ticks(5, 12);
        hits.hit();
        ticks(1, 11);
        assertFalse(hits.enough(11, 8));
        assertTrue(hits.enough(10, 8));
    }

    @Test void isOverAfterAWhile() {
        ticks(5, 20);
        hits.hit();
        ticks(60, 10);
        assertFalse(hits.any());
        assertFalse(hits.enough(10, 8));
    }

    /** Nothing has hit it, so nothing is near. */
    @Test void fallsDoNotCount() {
        ticks(5, 20);
        ticks(5, 6);
        assertFalse(hits.enough(6, 8));
    }

    @Test void canBeTurnedOff() {
        ticks(5, 20);
        hits.hit();
        ticks(1, 1);
        assertFalse(hits.enough(1, 0));
    }
}
