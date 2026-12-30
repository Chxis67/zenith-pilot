package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.nether.NetherFlight.Kind;
import dev.chxis.zenithpilot.nether.NetherFlight.Now;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class NetherFlightTest {
    /** Up and down, pillars from the ground to the roof, lava lakes and vines. Hard to fly through, and always the same. */
    static Terrain caves(long seed) {
        Random r = new Random(seed);
        List<List<double[]>> pillars = new ArrayList<>();
        for (int z = 0; z < 1280; z++) pillars.add(new ArrayList<>());
        for (int i = 0; i < 90; i++) {
            double[] p = {r.nextInt(256), 40 + r.nextInt(1200), 3 + r.nextInt(12)};
            for (int z = (int) Math.max(0, p[1] - p[2]); z < p[1] + p[2] && z < 1280; z++) pillars.get(z).add(p);
        }
        double a = r.nextDouble() * 6, b = r.nextDouble() * 6;
        return Terrain.made(16, 80, (x, y, z) -> {
            if (y < 5 || y > 122) return Terrain.SOLID;
            double floor = 34 + 14 * Math.sin(x / 23.0 + a) * Math.cos(z / 31.0), roof = 92 + 16 * Math.sin(z / 27.0 + b) * Math.cos(x / 19.0);
            if (y < floor || y > roof) return Terrain.SOLID;
            for (double[] p : pillars.get(z)) if (Math.hypot(x - p[0], z - p[1]) < p[2] + 2 * Math.sin(y / 9.0)) return Terrain.SOLID;
            if (y < 31) return Terrain.LAVA;
            return y > roof - 12 && (x * 31 + z * 17) % 97 == 0 ? Terrain.SOFT : Terrain.AIR;
        });
    }

    private static FakeGame fly(Terrain land, String faults, long seed) {
        var g = new FakeGame(land, NetherSim.faults(faults), seed, new RouteSearch(), 128.5, 66, 24.5, 128, 1230, 30);
        assertFalse(NetherSim.fly(g), "took too long");
        return g;
    }

    @Test void getsThroughCavesWithoutTouchingThem() {
        for (long seed = 1; seed <= 4; seed++) {
            var g = fly(caves(seed), "normal", seed);
            assertTrue(g.flight.arrived(), g.end);
            assertEquals(0, g.touches + g.softTouches + g.lavaTicks);
            assertEquals(20, g.health);
        }
    }

    @Test void livesThroughEverythingThatGoesWrong() {
        for (long seed = 1; seed <= 4; seed++) {
            var g = fly(caves(seed), "all", seed);
            assertFalse(g.dead, g.end);
            assertTrue(g.flight.arrived() || g.end != null);
            assertEquals(0, g.stoodStill);
        }
    }

    @Test void waitsForLandThatComesLate() {
        var slow = NetherSim.faults("normal");
        slow.chunksFrom = slow.chunksTo = 8;
        slow.viewFrom = slow.viewTo = 5;
        var g = new FakeGame(caves(5), slow, 5, new RouteSearch(), 128.5, 66, 24.5, 128, 1230, 30);
        assertFalse(NetherSim.fly(g));
        assertTrue(g.flight.arrived(), g.end);
        assertTrue(g.waits > 200, "waited " + g.waits);
        assertEquals(0, g.touches + g.lavaTicks + g.ownBacks);
    }

    @Test void goesAroundLandThatNeverComes() {
        for (long seed = 1; seed <= 3; seed++) {
            var holes = NetherSim.faults("normal");
            holes.never = 0.08;
            var g = new FakeGame(caves(seed), holes, seed, new RouteSearch(), 128.5, 66, 24.5, 128, 1230, 30);
            assertFalse(NetherSim.fly(g));
            assertTrue(g.flight.arrived(), g.end);
            assertEquals(0, g.touches + g.ownBacks);
        }
    }

    @Test void saysSoWhenThereIsNoWay() {
        var open = caves(1);
        var land = Terrain.made(16, 40, (x, y, z) -> z > 400 ? Terrain.SOLID : open.block(x, y, z));
        var g = new FakeGame(land, NetherSim.faults("normal"), 1, new RouteSearch(), 128.5, 66, 24.5, 128, 600, 30);
        assertFalse(NetherSim.fly(g));
        assertFalse(g.flight.arrived());
        assertTrue(g.end.startsWith("Found no way to the goal"), g.end);
        assertEquals(g.end, g.flight.over());
    }

    /** A room with one gap of 3 by 3, right on the border of the cells, so that in cells of 4 there is no way out. */
    @Test void squeezesOutOfANarrowRoom() {
        var land = Terrain.made(16, 40, (x, y, z) -> {
            if (y < 32 || y > 100 || z < 40 && Math.abs(x - 128) > 24) return Terrain.SOLID;
            boolean wall = z >= 40 && z < 44, gap = Math.abs(x - 128) <= 1 && Math.abs(y - 68) <= 1;
            return wall && !gap ? Terrain.SOLID : Terrain.AIR;
        });
        var g = new FakeGame(land, NetherSim.faults("normal"), 1, new RouteSearch(), 128.5, 66, 20.5, 128, 500, 30);
        assertFalse(NetherSim.fly(g));
        assertTrue(g.flight.arrived(), g.end);
        assertEquals(0, g.touches);
    }

    // ---- single rules ----

    private final Land land = new Land();
    private final NetherFlight flight = new NetherFlight(land, 8, 900, 20, new Router() {
        @Override public void ask(RouteSearch.Want want) { }
        @Override public RouteSearch.Route take() { return null; }
        @Override public boolean busy() { return true; }
    });

    private void air() {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) land.came(x, z, new long[Land.LONGS], new long[Land.LONGS]);
        land.settle((x, z) -> true);
    }

    private static Now now(boolean gliding, double health, int rockets, int wear, int spares, boolean back) {
        return new Now(8, 70, 8, 0, 0, 0.8, false, false, gliding, false, health, rockets, wear, spares, 4, back, List.of());
    }
    private static Now now(boolean gliding) { return now(gliding, 20, 100, 400, 2, false); }

    @Test void startsTheGlideAgainWithinTwoTicks() {
        air();
        flight.tick(now(true));
        assertTrue(flight.tick(now(false, 20, 100, 400, 2, true)).jump());
        // The server took the new one as well. Jump has to be let go for one tick.
        assertFalse(flight.tick(now(false)).jump());
        assertTrue(flight.tick(now(false)).jump());
    }

    @Test void standsStillWhereNothingIsLoaded() {
        assertEquals(Kind.HOLD, flight.tick(now(false)).kind());
        air();
        assertEquals(Kind.FLY, flight.tick(now(false)).kind());
    }

    @Test void comesBackLaterWhenTheLandNeverLoads() {
        for (int i = 0; i < 4; i++) {
            NetherFlight.Order last = flight.tick(now(false));
            for (int t = 0; t < 5000 && last.kind() != Kind.LOG_OUT; t++) last = flight.tick(now(false));
            assertEquals(Kind.LOG_OUT, last.kind());
            assertEquals(i < 3, last.comeBack());
            flight.rejoined();
        }
        assertNotNull(flight.over());
    }

    @Test void leavesWhenItIsMovedBackAllTheTime() {
        air();
        for (int i = 0; i < 9; i++) assertEquals(Kind.FLY, flight.tick(now(true, 20, 100, 400, 2, true)).kind());
        var order = flight.tick(now(true, 20, 100, 400, 2, true));
        assertEquals(Kind.LOG_OUT, order.kind());
        assertTrue(order.comeBack());
    }

    @Test void logsOutBeforeItDies() {
        air();
        assertEquals("Only 8 health left", flight.tick(now(true, 7.5, 100, 400, 2, false)).why());
        // And stays with it.
        assertEquals(Kind.LOG_OUT, flight.tick(now(true)).kind());
    }

    @Test void changesTheElytraInTime() {
        air();
        assertFalse(flight.tick(now(true)).swap());
        assertTrue(flight.tick(now(true, 20, 100, 30, 2, false)).swap());
        assertFalse(flight.tick(now(true, 20, 100, 30, 2, false)).swap(), "once is enough until the answer is here");
        assertEquals("No elytra left", flight.tick(now(true, 20, 100, 1, 0, false)).why());
    }

    @Test void changesABrokenElytraAtAnyPing() {
        for (int ping = 0; ping < 20; ping++) {
            var f = new NetherFlight(land, 8, 900, 20, new Router() {
                @Override public void ask(RouteSearch.Want want) { }
                @Override public RouteSearch.Route take() { return null; }
                @Override public boolean busy() { return true; }
            });
            air();
            int swaps = 0;
            for (int t = 0; t < 30; t++) if (f.tick(new Now(8, 70, 8, 0, 0, 0, false, false, false, false, 20, 100, 1, 2, ping, false, List.of())).swap()) swaps++;
            assertTrue(swaps >= 4 && swaps <= 8, swaps + " at " + ping);
        }
    }

    @Test void leavesInTheAirInsteadOfHittingTheGround() {
        long[] ground = new long[Land.LONGS];
        for (int i = 0; i < ground.length; i += 2) ground[i] = (1L << 41) - 1;
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) land.came(x, z, ground, new long[Land.LONGS]);
        land.settle((x, z) -> true);
        double y = 90, vy = 0;
        NetherFlight.Order order;
        do {
            order = flight.tick(new Now(8, y, 8, 0, vy, 0, false, false, false, false, 20, 100, 1, 1, 4, false, List.of()));
            y += vy;
            vy = (vy - 0.08) * 0.98;
        } while (order.kind() == Kind.FLY && y > 41);
        assertEquals(Kind.LOG_OUT, order.kind());
        assertTrue(order.comeBack());
        assertTrue(y < 50, "not before it has to, at " + y);
    }

    @Test void getsOutOfLava() {
        air();
        var order = flight.tick(new Now(8, 40, 8, 0, 0, 0, false, true, false, false, 16, 100, 400, 2, 4, false, List.of()));
        assertTrue(order.jump());
        assertTrue(order.pitch() < -80);
        order = flight.tick(new Now(8, 40, 8, 0, 0, 0, false, true, true, false, 16, 100, 400, 2, 4, false, List.of()));
        assertTrue(order.jump() && order.rocket());
    }

    @Test void theGlideIsTheGames() {
        // The simulator has the game's own order and rounding, see FakeGame. Here what both have to give for one tick.
        var g = new Glide().set(0, 0, 0, 1, -0.2, 1);
        var look = new Glide.Look().at(-45, -10);
        g.step(look);
        double c = Math.cos(Math.toRadians(10)), up = Math.sin(Math.toRadians(10)), vy = -0.2 + 0.08 * (c * c * 0.75 - 1), lift = vy * -0.1 * c * c;
        double fast = Math.sqrt(2), climb = fast * up * 0.04;
        assertEquals((vy + lift + climb * 3.2) * 0.98, g.vy, 1e-9);
        double flat = fast + lift - climb;
        assertEquals((flat + (fast - flat) * 0.1) * 0.99, Math.hypot(g.vx, g.vz), 1e-9);
        for (int i = 0; i < 40; i++) g.push(look);
        assertEquals(1.7, g.speed(), 1e-6);
    }
}
