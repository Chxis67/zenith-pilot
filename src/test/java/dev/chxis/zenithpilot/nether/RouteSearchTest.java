package dev.chxis.zenithpilot.nether;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RouteSearchTest {
    private final RouteSearch search = new RouteSearch();

    /** With rock on both sides. */
    static Land seen(Terrain t, int fromZ, int toZ) {
        Land land = new Land();
        for (int z = fromZ; z < toZ; z++) for (int x = -2; x < t.width + 2; x++) land.came(x, z, t.at(x, z).blocks());
        do land.settle((x, z) -> true); while (!land.followed());
        return land;
    }

    /** A hall with a wall across it that has one hole. */
    private static Terrain hall(int holeX, int holeY) {
        return Terrain.made(8, 16, (x, y, z) -> y < 32 || y > 100 || z / 8 == 16 && (Math.abs(x - holeX) > 8 || Math.abs(y - holeY) > 8) ? Terrain.SOLID : Terrain.AIR);
    }

    private RouteSearch.Route find(Land land, double x, double z, double goalX, double goalZ, List<double[]> avoid) {
        return search.find(new RouteSearch.Want(land, new double[][]{{x, 66, z, 0}}, goalX, goalZ, 10, avoid));
    }

    @Test void findsTheHoleInTheWall() {
        var land = seen(hall(100, 60), -2, 18);
        var way = find(land, 20, 20, 20, 230, List.of());
        assertTrue(way.arrives());
        boolean through = false;
        for (double[] p : way.points()) {
            assertTrue(land.clear(p[0], p[1], p[2], 0.2));
            through |= (int) p[2] / 8 == 16 && Math.abs(p[0] - 100) <= 8;
        }
        assertTrue(through);
    }

    /** The first start is a closed room. */
    @Test void beginsWhereThereIsAWayOut() {
        var t = Terrain.made(8, 16, (x, y, z) -> y < 32 || y > 100 || x < 8 && z < 24 && (x > 3 || z > 19 || y < 64 || y > 67) ? Terrain.SOLID : Terrain.AIR);
        var way = search.find(new RouteSearch.Want(seen(t, -2, 18), new double[][]{{2, 65.7, 18, 1}, {10, 65.7, 18, 8}}, 20, 230, 10, List.of()));
        assertTrue(way.arrives());
        assertEquals(10, way.points()[0][0]);
    }

    @Test void goesToTheEdgeOfWhatItKnows() {
        var way = find(seen(hall(100, 60), 0, 5), 20, 20, 20, 230, List.of());
        assertFalse(way.arrives());
        assertTrue(way.points()[way.points().length - 1][2] > 70);
    }

    /** The goal is reached with the first step out of the known land. */
    @Test void arrivesAtAGoalJustBehindTheEdge() {
        assertTrue(find(seen(hall(100, 60), 0, 5), 20, 20, 20, 91, List.of()).arrives());
    }

    @Test void saysSoWhenThereIsNoWay() {
        var t = Terrain.made(8, 16, (x, y, z) -> y < 32 || y > 100 || z / 8 == 16 ? Terrain.SOLID : Terrain.AIR);
        var land = seen(t, -2, 18);
        var way = find(land, 20, 20, 20, 230, List.of());
        assertEquals(0, way.points().length);
        assertFalse(way.cut());
    }

    /** A room of rock around the goal, with or without a hole, in land that goes on where nobody has been. */
    @Test void seesThatAGoalIsClosedIn() {
        for (boolean hole : new boolean[]{false, true}) {
            var t = Terrain.made(16, 16, (x, y, z) -> y < 32 || y > 100 || Math.max(Math.abs(x - 128), Math.abs(z - 160)) / 4 == 10 && !(hole && z > 170 && Math.abs(x - 128) < 8) ? Terrain.SOLID : Terrain.AIR);
            var way = find(seen(t, 1, 15), 128, 40, 128, 160, List.of());
            assertEquals(!hole, way.closed());
        }
        // What isn't known yet may lead there.
        var t = Terrain.made(16, 16, (x, y, z) -> y < 32 || y > 100 || z / 8 == 15 ? Terrain.SOLID : Terrain.AIR);
        assertFalse(find(seen(t, 1, 15), 128, 40, 128, 160, List.of()).closed());
    }

    @Test void doesntStrayFartherThanAsked() {
        var land = seen(hall(100, 60), 0, 8);
        var want = new RouteSearch.Want(land, new double[][]{{20, 66, 100, 0}}, 20, 60, 10, List.of(), 0, Land.HEIGHT, 50);
        for (double[] p : search.find(want).points()) assertTrue(Math.hypot(p[0] - 20, p[2] - 60) < 60);
        // Farther off only what isn't known is left, and there it doesn't go.
        var none = new RouteSearch.Want(land, new double[][]{{20, 66, 100, 0}}, 20, 60, 10, List.of(), 200, 300, 50);
        assertEquals(0, search.find(none).points().length);
    }

    @Test void staysAwayFromAPlaceItGotStuck() {
        var land = seen(Terrain.made(8, 16, (x, y, z) -> y < 32 || y > 100 ? Terrain.SOLID : Terrain.AIR), -2, 18);
        var way = find(land, 64, 20, 64, 230, List.of(new double[]{64, 66, 120, 0}));
        assertTrue(way.arrives());
        for (double[] p : way.points()) assertTrue(Math.hypot(p[0] - 64, p[2] - 120) > 12);
    }

    @Test void restsHighAndWithRoom() {
        var rest = find(seen(hall(100, 60), 0, 8), 60, 60, 20, 230, List.of()).rest();
        assertTrue(rest[1] > 60, "at " + rest[1]);
    }

    @Test void answersFromItsOwnThread() throws InterruptedException {
        var router = new RouteThread();
        router.ask(new RouteSearch.Want(seen(hall(100, 60), -2, 18), new double[][]{{20, 66, 20, 0}}, 20, 230, 10, List.of()));
        assertTrue(router.busy());
        RouteSearch.Route way = null;
        for (int i = 0; i < 500 && way == null; i++) {
            Thread.sleep(10);
            way = router.take();
        }
        assertNotNull(way);
        assertTrue(way.arrives());
        assertFalse(router.busy());
        assertNull(router.take());
        // Something wrong in there must not stop the flight for good.
        router.ask(new RouteSearch.Want(null, new double[0][], 0, 0, 0, List.of()));
        for (int i = 0; i < 500 && router.busy(); i++) {
            Thread.sleep(10);
            router.take();
        }
        assertFalse(router.busy());
        router.close();
    }
}
