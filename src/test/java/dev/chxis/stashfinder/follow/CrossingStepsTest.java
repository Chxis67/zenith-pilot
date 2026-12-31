package dev.chxis.stashfinder.follow;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Looking at a crossing takes longer than a tick may, so it is done in pieces. */
class CrossingStepsTest {
    private static boolean on(int x, int z, double degrees, boolean both) {
        double dx = Math.cos(Math.toRadians(degrees)), dz = Math.sin(Math.toRadians(degrees));
        return Math.abs((x + .5) * dz - (z + .5) * dx) <= 3.5 && (both || (x + .5) * dx + (z + .5) * dz >= -3);
    }

    @Test
    void findsOurBendInManySmallPieces() {
        Crossing c = new Crossing(0, 0, new double[][]{{0, 0, Math.PI}}, Math.PI / 2, 7, 0, true, (x, z) -> on(x, z, 180, false) || on(x, z, 30, false) || on(x, z, 90, true) ? 2 : 1);
        int steps = 1;
        while (c.step()) steps++;
        assertEquals(30, Math.toDegrees(c.look().way().angle()), 6);
        assertTrue(steps > 50, "" + steps);
    }
}
