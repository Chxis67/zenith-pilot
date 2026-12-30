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
        assertNull(safety.checkHeight(460, 300, 460, true));
        assertNull(safety.checkHeight(301, 300, 460, true));
        assertEquals("it sank to Y 299", safety.checkHeight(299, 300, 460, true));
    }

    @Test void takingOffFromBelow() {
        for (int y = 64; y < 340; y++) assertNull(safety.checkHeight(y, 300, 460, true));
        assertNull(safety.checkHeight(290, 300, 460, true));
        assertNull(safety.checkHeight(341, 300, 460, true));
        assertNotNull(safety.checkHeight(290, 300, 460, true));
    }

    @Test void landingStartsOver() {
        assertNull(safety.checkHeight(460, 300, 460, true));
        assertNull(safety.checkHeight(64, 300, 460, false));
        assertNull(safety.checkHeight(80, 300, 460, true));
    }

    @Test void flyingLowOnPurpose() {
        assertNull(safety.checkHeight(210, 300, 200, true));
        assertNull(safety.checkHeight(141, 300, 200, true));
        assertNotNull(safety.checkHeight(139, 300, 200, true));
    }

    @Test void heightCanBeTurnedOff() {
        assertNull(safety.checkHeight(460, 0, 460, true));
        assertNull(safety.checkHeight(-60, 0, 460, true));
    }
}
