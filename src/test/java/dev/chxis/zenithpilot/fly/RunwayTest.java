package dev.chxis.zenithpilot.fly;

import dev.chxis.zenithpilot.ground.Arrival;
import dev.chxis.zenithpilot.ground.Blocks;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Kind;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;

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
        var r = new Random(5);
        int good = 0;
        for (int run = 0; run < 3000; run++) {
            var trees = new HashSet<Long>();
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

    /** At the edge of a clearing: leaves high above, and the sky is open a few steps to the side. */
    @Test void walksOutFromUnderHighLeaves() {
        for (int edge = 0; edge < 6; edge++) for (int high = 3; high < 40; high += 3) {
            int side = edge, from = 64 + high;
            var world = new Blocks() {
                @Override public Kind at(int x, int y, int z) {
                    return y < 64 ? Kind.GROUND : y >= from && y < from + 3 && x <= side ? Kind.BLOCK : Kind.AIR;
                }
                @Override public int top(int x, int z) { return x <= side ? from + 3 : 64; }
            };
            Runway.Blocks solid = (x, y, z) -> world.at(x, y, z) != Kind.AIR;
            var v = Arrival.judge(world, new Cell(0, 64, 0), true, List.of(), c -> false, c -> Runway.any(c.x() + 0.5, c.y(), c.z() + 0.5, 320, solid));
            assertEquals(Arrival.How.GOOD, v.how(), "edge " + edge + ", leaves " + high + " up");
            for (int want = -180; want < 180; want += 7) assertFalse(Float.isNaN(Runway.find(v.out().x() + 0.5, 64, v.out().z() + 0.5, want, 320, solid)));
        }
    }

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
