package dev.chxis.zenithpilot.nether;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FallsTest {
    /** A hall from 32 to 100 with one spring in its ceiling, above x 15 and z 40, right at the border of two chunks. */
    private static final Terrain HALL = Terrain.made(4, 8, (x, y, z) -> x == 15 && y == 101 && z == 40 ? Terrain.LAVA : y < 32 || y > 100 ? Terrain.SOLID : Terrain.AIR);

    private static Land seen(Terrain t) {
        Land land = new Land();
        for (int z = 0; z < t.length; z++) for (int x = 0; x < t.width; x++) land.came(x, z, t.at(x, z).blocks());
        do land.settle((x, z) -> true); while (!land.followed());
        return land;
    }

    @Test void knowsWhereLavaWillRunBeforeItDoes() {
        var land = seen(HALL);
        for (int y = 32; y <= 100; y++) assertTrue(land.coming(15, y, 40), "at " + y);
        // On the ground it spreads by 7, also into the next chunk, and nowhere else.
        assertTrue(land.coming(22, 32, 40));
        assertFalse(land.coming(23, 32, 40));
        assertFalse(land.coming(16, 33, 40));
        assertFalse(land.clear(15.5, 70, 40.5, 0));
        assertFalse(land.clear(13, 70, 40.5, 18, 70, 40.5, 0), "through it");
        assertTrue(land.clear(17.5, 70, 40.5, 0.5));
        assertEquals(0, land.seen(0, 2).free[2 * 4 + 3] >>> 17 & 1);
        assertFalse(land.lava(15, 70, 40), "it isn't there yet");
    }

    /** That is no place to build at, although nothing is there now. */
    @Test void isKnownAroundAPlace() {
        var land = seen(HALL);
        assertTrue(land.comesNear(19, 40, 40, 4, 10));
        assertTrue(land.comesNear(15, 40, 44, 4, 10));
        assertFalse(land.comesNear(24, 40, 40, 4, 10));
        land.changed(15, 101, 40, true, false, false, false);
        land.settle((x, z) -> true);
        assertFalse(land.comesNear(19, 40, 40, 4, 10));
    }

    @Test void takesItBackWhenTheSpringIsClosed() {
        var land = seen(HALL);
        land.changed(15, 101, 40, true, false, false, false);
        land.settle((x, z) -> true);
        assertFalse(land.coming(15, 70, 40));
        assertTrue(land.clear(13, 70, 40.5, 18, 70, 40.5, 0.5));
        assertEquals(1, land.seen(0, 2).free[2 * 4 + 3] >>> 17 & 1);
    }

    @Test void followsLavaFromSomewhereItCannotSee() {
        var land = seen(Terrain.made(4, 8, (x, y, z) -> y < 32 || y > 100 ? Terrain.SOLID : Terrain.AIR));
        land.changed(30, 90, 30, true, true, false, false);
        land.settle((x, z) -> true);
        assertTrue(land.coming(30, 40, 30));
        // It stops on something that is put under it.
        land.changed(30, 60, 30, true, false, false, false);
        land.settle((x, z) -> true);
        assertFalse(land.coming(30, 40, 30) && !land.coming(31, 61, 30));
    }

    @Test void inTheWayOfItOnlyWhatIsNearCounts() {
        var land = seen(HALL);
        land.we(17.5, 70, 40.5, 3);
        assertEquals(Land.ALL, land.heed());
        land.we(15.5, 70, 40.5, 3);
        assertEquals(Land.SOON, land.heed());
        assertTrue(land.clear(15.5, 70, 40.5, 0));
        assertFalse(land.clear(15.5, 98.5, 40.5, 0), "there it can be before we hear of it");
        land.we(15.5, 98.5, 40.5, 3);
        assertEquals(Land.THERE, land.heed());
    }

    /** What is foreseen against lava that really runs, which was compared to that of a real server. */
    @Test void isRightAboutWhereLavaRuns() {
        for (long seed = 1; seed <= 3; seed++) {
            var t = Terrain.made(12, 12, NetherFlightTest.caves(seed)::block);
            assertTrue(t.moreSprings(40) > 5);
            var land = seen(t);
            int[] ran = {0, 0};
            var flow = new Flow(t, seed, (x, y, z, lava) -> {
                if (lava) ran[0]++;
                if (lava && !land.coming(x, y, z)) ran[1]++;
            });
            for (int i = 1; i < 2500; i++) {
                flow.around(6, 6, 7);
                flow.tick(i);
            }
            assertTrue(ran[0] > 300, "ran to " + ran[0]);
            // What runs down a long slope is only followed for two chunks at a time.
            assertTrue(ran[1] < ran[0] / 30, "didn't see " + ran[1] + " of " + ran[0] + " coming");
            int extra = 0;
            for (int x = 0; x < 192; x++) for (int z = 0; z < 192; z++) for (int y = 0; y < 128; y++) if (land.coming(x, y, z) && !flow.lava(x, y, z)) extra++;
            assertTrue(extra < ran[0] / 10, extra + " blocks too many");
        }
    }

    /** The only way on is a shaft with lava falling down the middle of it. */
    @Test void passesBesideAFallButNotThroughIt() {
        for (int wide = 7; wide <= 9; wide += 2) {
            int half = wide / 2;
            var t = Terrain.made(8, 30, (x, y, z) -> {
                if (y < 32 || y > 100 || Math.abs(x - 64) > 40) return Terrain.SOLID;
                if (z < 160 || z > 230) return Terrain.AIR;
                boolean tunnel = Math.abs(x - 64) <= half && y >= 60 && y < 70;
                return tunnel ? Terrain.AIR : z % 23 == 0 && x == 64 && y == 70 ? Terrain.LAVA : Terrain.SOLID;
            });
            for (long seed = 1; seed <= 3; seed++) {
                var g = new FakeGame(t, NetherSim.faults("normal"), seed, new RouteSearch(), 64.5, 66, 24.5, 64, 440, 20);
                assertFalse(NetherSim.fly(g));
                assertTrue(g.flight.arrived(), wide + " wide: " + g.end);
                assertEquals(0, g.lavaTicks, wide + " wide");
            }
        }
    }

    @Test void searchGoesAroundWhatIsOnlyComing() {
        var land = seen(HALL);
        var way = new RouteSearch().find(new RouteSearch.Want(land, new double[][]{{14, 65.7, 10, 0}}, 14, 100, 6, List.of()));
        assertTrue(way.arrives());
        for (double[] p : way.points()) assertTrue(Math.hypot(p[0] - 15.5, p[2] - 40.5) > 2);
    }
}
