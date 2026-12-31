package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SafetyTest {
    private final Safety safety = new Safety();

    private String health(float h) { return safety.check(h, 8, false, 3, 1, true); }

    @Test void logsOutWhenHealthDrops() {
        assertNull(health(20));
        assertNull(health(9));
        assertEquals("health was 8", health(8));
    }

    @Test void lowFromTheStartMayHeal() {
        assertNull(health(6));
        assertNull(health(6));
        assertNull(health(12));
        assertNotNull(health(7));
    }

    @Test void lowFromTheStartAndWorse() {
        assertNull(health(6));
        assertNotNull(health(4.5f));
    }

    @Test void strangers() {
        assertTrue(Safety.strangerNear(99, 100));
        assertFalse(Safety.strangerNear(100, 100));
        assertFalse(Safety.strangerNear(Double.POSITIVE_INFINITY, 100));
        assertFalse(Safety.strangerNear(1, 0));
    }

    @Test void healthCanBeTurnedOff() {
        assertNull(safety.check(20, 0, false, 3, 1, true));
        assertNull(safety.check(0.5f, 0, false, 3, 1, true));
    }

    @Test void totem() { assertEquals("a totem was used", safety.check(20, 8, true, 3, 1, false)); }

    @Test void elytrasOnlyMatterInTheAir() {
        assertNull(safety.check(20, 8, false, 0, 1, false));
        assertEquals("every elytra is used up", safety.check(20, 8, false, 0, 1, true));
        assertEquals("only 1 good elytras left", safety.check(20, 8, false, 1, 2, true));
    }

    @Test void sinkingTooLow() {
        assertNull(safety.checkHeight(460, 300, 460, true, false));
        assertNull(safety.checkHeight(301, 300, 460, true, false));
        assertEquals("it sank to Y 299", safety.checkHeight(299, 300, 460, true, false));
    }

    @Test void takingOffFromBelow() {
        for (int y = 64; y < 340; y++) assertNull(safety.checkHeight(y, 300, 460, true, false));
        assertNull(safety.checkHeight(290, 300, 460, true, false));
        assertNull(safety.checkHeight(341, 300, 460, true, false));
        assertNotNull(safety.checkHeight(290, 300, 460, true, false));
    }

    @Test void landingStartsOver() {
        assertNull(safety.checkHeight(460, 300, 460, true, false));
        assertNull(safety.checkHeight(64, 300, 460, false, false));
        assertNull(safety.checkHeight(80, 300, 460, true, false));
    }

    @Test void flyingLowOnPurpose() {
        assertNull(safety.checkHeight(210, 300, 200, true, false));
        assertNull(safety.checkHeight(141, 300, 200, true, false));
        assertNotNull(safety.checkHeight(139, 300, 200, true, false));
    }

    @Test void climbingInDips() {
        for (int y : new int[]{64, 240, 200, 352, 274, 352, 265, 420, 290, 459, 310})
            assertNull(safety.checkHeight(y, 300, 460, true, true), "at " + y);
        assertNull(safety.checkHeight(460, 300, 460, true, true));
        assertNull(safety.checkHeight(301, 300, 460, true, true));
        assertNotNull(safety.checkHeight(299, 300, 460, true, true), "from up there it counts as always");
    }

    @Test void fallingOutOfAClimb() {
        assertNull(safety.checkHeight(400, 300, 460, true, true));
        assertNull(safety.checkHeight(251, 300, 460, true, true));
        assertNotNull(safety.checkHeight(249, 300, 460, true, true));
    }

    @Test void heightCanBeTurnedOff() {
        assertNull(safety.checkHeight(460, 0, 460, true, false));
        assertNull(safety.checkHeight(-60, 0, 460, true, false));
    }
}
