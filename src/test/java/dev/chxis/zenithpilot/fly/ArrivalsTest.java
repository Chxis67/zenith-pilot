package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArrivalsTest {
    private final Arrivals arrivals = new Arrivals();

    @Test void countsOnceALaterPingIsAnswered() {
        arrivals.ping(-1);
        arrivals.came(3, -4, 0);
        arrivals.ping(-2);
        assertFalse(arrivals.counts(3, -4, 10));
        arrivals.answered(-1);
        assertFalse(arrivals.counts(3, -4, 10));
        arrivals.answered(-2);
        assertTrue(arrivals.counts(3, -4, 10));
    }

    @Test void answersOutOfTurnDoNotCount() {
        arrivals.came(0, 0, 0);
        arrivals.ping(-1);
        arrivals.ping(-2);
        arrivals.answered(-2);
        assertFalse(arrivals.counts(0, 0, 10));
        arrivals.answered(-1);
        assertTrue(arrivals.counts(0, 0, 10));
    }

    @Test void neverWaitsForAServerThatDoesNotPing() {
        arrivals.came(0, 0, 0);
        assertFalse(arrivals.counts(0, 0, 400));
        assertTrue(arrivals.counts(0, 0, 600));
        assertTrue(arrivals.counts(9, 9, 0));
    }

    @Test void aChunkSentAgainHasToBeAnsweredAgain() {
        arrivals.came(0, 0, 0);
        arrivals.ping(-1);
        arrivals.answered(-1);
        assertTrue(arrivals.counts(0, 0, 10));
        arrivals.came(0, 0, 20);
        arrivals.ping(-2);
        assertFalse(arrivals.counts(0, 0, 30));
    }

    @Test void knowsHowLongNothingCame() {
        arrivals.came(0, 0, 100);
        arrivals.came(0, 1, 300);
        arrivals.left(0, 1);
        assertEquals(700, arrivals.quiet(1000));
    }
}
