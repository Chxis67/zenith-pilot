package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrailTest {
    private final Trail trail = new Trail();

    @Test void lastStepIsTheSpeed() {
        assertNull(trail.speed());
        trail.moved(0, 100, 0, false);
        assertNull(trail.speed());
        trail.moved(1, 99.5, 2, false);
        assertEquals(new Trail.Speed(1, -0.5, 2), trail.speed());
    }

    @Test void teleportsAreNotSpeed() {
        trail.moved(0, 100, 0, false);
        trail.moved(1, 100, 0, false);
        trail.teleported();
        trail.moved(3, 100, 0, false);
        assertEquals(new Trail.Speed(1, 0, 0), trail.speed());
        trail.moved(500, 100, 0, false);
        assertEquals(new Trail.Speed(1, 0, 0), trail.speed());
    }

    @Test void standingOnTheGround() {
        trail.moved(0, 100, 0, false);
        trail.moved(0.2, 100, 0, true);
        assertNull(trail.speed());
    }
}
