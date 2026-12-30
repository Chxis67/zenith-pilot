package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RunwayTest {
    private static float find(float want, Runway.Blocks blocks) { return Runway.find(0.5, 64, 0.5, want, 320, blocks); }

    @Test void openSkyKeepsTheDirection() { assertEquals(37, find(37, (x, y, z) -> y < 64)); }

    @Test void aRoofAnywhereAboveStopsIt() {
        assertTrue(Float.isNaN(find(0, (x, y, z) -> y == 67)));
        assertTrue(Float.isNaN(find(0, (x, y, z) -> y == 300)));
        assertTrue(Float.isNaN(find(0, (x, y, z) -> y == 66 && x == 0 && z == 0)));
    }

    @Test void turnsAwayFromAWall() {
        // Higher ground to the south, which is yaw 0.
        float yaw = find(0, (x, y, z) -> z >= 3 && y < 200);
        assertTrue(Math.abs(yaw) >= 90, "yaw " + yaw);
    }

    @Test void leavesBesideTheFeetAreFine() { assertFalse(Float.isNaN(find(0, (x, y, z) -> y <= 64 && !(x == 0 && z == 0)))); }

    @Test void noWayOutOfADeepHole() { assertTrue(Float.isNaN(find(0, (x, y, z) -> y < 80 && !(x == 0 && z == 0)))); }
}
