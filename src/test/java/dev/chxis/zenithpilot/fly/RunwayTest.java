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

    /** It looks at the place from inside the portal, and takes off from there later, for somewhere else. */
    @Test void staysGoodWhereverItWantsToGo() {
        var r = new java.util.Random(5);
        int good = 0;
        for (int run = 0; run < 3000; run++) {
            var trees = new java.util.HashSet<Long>();
            for (int i = r.nextInt(60); i > 0; i--) trees.add((r.nextInt(9) - 4) * 100L + r.nextInt(9) - 4);
            int from = 65 + r.nextInt(8), to = from + 1 + r.nextInt(8);
            Runway.Blocks b = (x, y, z) -> y < 64 || y >= from && y < to && trees.contains(x * 100L + z);
            if (!Runway.any(0.5, 64, 0.5, 320, b)) continue;
            good++;
            for (int i = 0; i < 20; i++) {
                double x = 0.5 + (r.nextDouble() - 0.5) * 0.24, z = 0.5 + (r.nextDouble() - 0.5) * 0.24;
                assertFalse(Float.isNaN(Runway.find(x, 64, z, r.nextFloat() * 360 - 180, 320, b)), "run " + run);
            }
        }
        assertTrue(good > 300 && good < 2900, good + " good ones");
    }

    @Test void noWayOutOfADeepHole() { assertTrue(Float.isNaN(find(0, (x, y, z) -> y < 80 && !(x == 0 && z == 0)))); }
}
