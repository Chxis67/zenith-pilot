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
}
