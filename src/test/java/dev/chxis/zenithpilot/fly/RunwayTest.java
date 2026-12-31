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

    private static boolean open(double x, Runway.Blocks blocks) { return Runway.openAbove(x, 64, 0.5, 320, blocks); }

    @Test void aCeilingAtAnyHeightIsNotOpen() {
        assertTrue(open(0.5, (x, y, z) -> y < 64 || y >= 320));
        assertFalse(open(0.5, (x, y, z) -> y == 300));
        assertFalse(open(0.5, (x, y, z) -> y == 66), "in a corridor two blocks high");
        // Half under an edge, and beside a wall.
        assertFalse(open(0.8, (x, y, z) -> y == 70 && x == 1));
        assertTrue(open(0.5, (x, y, z) -> x == 1));
    }

    @Test void noWayOutOfADeepHole() { assertTrue(Float.isNaN(find(0, (x, y, z) -> y < 80 && !(x == 0 && z == 0)))); }
}
