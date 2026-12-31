package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PingsTest {
    private final Pings pings = new Pings();
    private long now = 1_000_000;

    private int after(long ms, long listed, long measured) { return pings.ticks(listed, measured, now += ms); }

    @Test void knowsMoreThanThePlayerListRightAfterALogin() {
        assertEquals(0, after(0, 0, 0));
        assertEquals(4, after(50, 0, 210));
        assertEquals(6, after(5000, 300, 210), "the larger of the two");
    }

    @Test void oneSlowAnswerChangesNothing() {
        for (int i = 0; i < 7; i++) assertEquals(2, after(5000, 0, 110));
        assertEquals(2, after(5000, 0, 4000));
        assertEquals(2, after(5000, 0, 110));
        for (int i = 0; i < 5; i++) after(5000, 0, 9000);
        assertEquals(20, after(5000, 0, 9000), "never more than a second");
    }

    @Test void forgetsWhatIsOld() {
        for (int i = 0; i < 5; i++) after(5000, 0, 900);
        assertEquals(1, after(120_000, 0, 60));
    }

    @Test void asksOftenButCountsEachAnswerOnce() {
        after(0, 0, 100);
        for (int i = 0; i < 50; i++) assertEquals(2, after(50, 0, 700));
    }
}
