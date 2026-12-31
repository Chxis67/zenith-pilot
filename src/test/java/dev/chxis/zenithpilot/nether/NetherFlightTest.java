package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.nether.NetherFlight.Bag;
import dev.chxis.zenithpilot.nether.NetherFlight.Body;
import dev.chxis.zenithpilot.nether.NetherFlight.Kind;
import dev.chxis.zenithpilot.nether.NetherFlight.Now;
import dev.chxis.zenithpilot.nether.NetherFlight.Use;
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

    /** Its effect takes a health each second for 40 seconds, also over a logout. Something to eat is there, but only enchanted apples. */
    @Test void eatsAfterASkullInsteadOfLeavingForGood() {
        for (long seed = 1; seed <= 4; seed++) {
            var g = new FakeGame(caves(seed), NetherSim.faults("normal"), seed, new RouteSearch(), 128.5, 66, 24.5, 128, 1230, 30);
            g.skullAt = 200;
            g.apples = 0;
            g.enchanted = 64;
            assertFalse(NetherSim.fly(g));
            assertTrue(g.flight.arrived(), "seed " + seed + ": " + g.end + ", ate " + g.ateEnchanted);
        }
    }

    /** The server stands still for one to five seconds, several times on the way, and then puts it back by up to a hundred blocks. */
    @Test void livesThroughAServerThatStopsAndPutsItFarBack() {
        double farthest = 0;
        int backs = 0;
        // Knowing of the silence it stops, and is hardly ever put back. So also without.
        for (long seed = 1; seed <= 8; seed++) {
            var stops = NetherSim.faults("2b2t");
            stops.tellsSilence = seed > 6;
            stops.stall = 1 / 300.0;
            stops.farBack = true;
            stops.loseGlide = 0.5;
            var g = new FakeGame(caves(seed), stops, seed, new RouteSearch(), 128.5, 66, 24.5, 128, 1230, 30);
            assertFalse(NetherSim.fly(g));
            assertFalse(g.dead, "seed " + seed + ": " + g.end);
            farthest = Math.max(farthest, g.farthest);
            backs += g.farBacks;
        }
        assertTrue(backs > 10 && farthest > 60, backs + " times, " + farthest + " blocks");
    }

    /** Corridors as in a fortress, 3 by 3 blocks, from a dead end round three corners into the open. */
    private static Terrain corridors(int wide, boolean out) {
        return Terrain.made(16, 48, (x, y, z) -> {
            boolean open = z >= 100 && z < 760 && x > 8 && x < 248 && y > 40 && y < 110;
            boolean one = in(x, 60, wide) && z >= 20 && z < 60 + wide, two = in(z, 60, wide) && x >= 60 && x < 120 + wide, three = in(x, 120, wide) && z >= 60 && z < (out ? 101 : 90);
            return open || in(y, 80, 3) && (one || two || three) ? Terrain.AIR : Terrain.SOLID;
        });
    }

    private static boolean in(int v, int from, int wide) { return v >= from && v < from + wide; }

    /** A hollow 3 high under the roof, cut in two by a wall with a gap one block wide. A shaft leads down from the far half. */
    private static Terrain hollow() {
        return Terrain.made(16, 80, (x, y, z) -> {
            boolean hollow = in(x, 122, 10) && in(y, 117, 3) && in(z, 20, 17), wall = z == 28 && x != 124;
            boolean shaft = in(x, 124, 6) && in(y, 60, 58) && in(z, 30, 6), cave = in(x, 90, 80) && in(y, 50, 40) && in(z, 30, 1230);
            return hollow && !wall || shaft || cave ? Terrain.AIR : Terrain.SOLID;
        });
    }

    private static FakeGame inHollow(long seed, double z, boolean stands) {
        var g = new FakeGame(hollow(), NetherSim.faults("normal"), seed, new RouteSearch(), 126.5, stands ? 117 : 118, z, 128, 1200, 30);
        g.ping = 3;
        g.gliding = !stands;
        g.onGround = stands;
        while (g.t < 1500 && g.tick() && g.y > 85) { }
        return g;
    }

    @Test void saysSoWhereItIsTooTightToFlyInsteadOfCircling() {
        for (long seed = 1; seed <= 4; seed++) {
            var g = inHollow(seed, 25.5, true);
            assertStarts(NetherFlight.TIGHT, g.end);
            assertTrue(g.end.contains("to the south") && g.end.contains("gap"), g.end);
            assertTrue(g.t < 60, "after " + g.t);
            assertEquals(0, g.usedRockets);
            assertTrue(g.onGround && g.y == 117);
            // After a login it may be in the air there. Then it comes down first, and the rocket it began with burns to its end.
            g = inHollow(seed, 24.5, false);
            assertStarts(NetherFlight.TIGHT, g.end);
            assertTrue(g.t < 150, "after " + g.t);
            assertTrue(g.usedRockets <= 1 && g.damage == 0, g.usedRockets + " rockets, " + g.damage);
            assertTrue(g.onGround);
        }
    }

    @Test void fliesOutOfTheSameHollowFromTheRightSideOfTheWall() {
        for (long seed = 1; seed <= 4; seed++) {
            var g = inHollow(seed, 31.5, true);
            assertNull(g.end);
            assertTrue(g.y <= 85 && g.t < 150, "after " + g.t);
            assertEquals(0, g.damage);
        }
    }

    @Test void getsOutOfNarrowCorridors() {
        for (long seed = 1; seed <= 4; seed++) {
            var g = new FakeGame(corridors(3, true), NetherSim.faults("normal"), seed, new RouteSearch(), 61.5, 81, 24.5, 128, 700, 30);
            assertFalse(NetherSim.fly(g), "took too long");
            assertTrue(g.flight.arrived(), g.end);
            // Slowly against the roof is nothing. What the server has for our speed at a wall is what hurts.
            assertEquals(0, g.walls + g.damage);
            assertTrue(g.touches <= 2, g.touches + " touches");
            assertTrue(g.hungTicks < 200, g.hungTicks + " ticks in one place");
            assertTrue(g.mostAMinute < 35, g.mostAMinute + " rockets in a minute");
        }
    }

    /** Three move-backs in ten seconds make it go slowly, which is staying in one place. In a corridor that was for ever. */
    @Test void movedBackInACorridorItStillGetsOut() {
        // In the last one it is pressed against the wall, where the search once found nothing to begin from.
        for (long seed : new long[]{75, 81, 104, 85}) {
            var g = new FakeGame(corridors(3, true), NetherSim.faults("normal"), seed, new RouteSearch(), 61.5, 81, 24.5, 128, 700, 30);
            g.faults.moveBack = 0.01;
            assertFalse(NetherSim.fly(g), "took too long");
            assertTrue(g.flight.arrived(), g.end);
        }
    }

    /** Everything it did in the meantime would come to pass at once when the server goes on. */
    @Test void doesNothingWhileTheServerIsSilent() {
        for (int seconds : new int[]{2, 8, 20}) for (boolean open : new boolean[]{true, false}) {
            var g = open ? new FakeGame(caves(1), NetherSim.faults("normal"), seconds, new RouteSearch(), 128.5, 66, 24.5, 128, 1230, 30)
                : new FakeGame(corridors(3, true), NetherSim.faults("normal"), seconds, new RouteSearch(), 61.5, 81, 24.5, 128, 700, 30);
            g.faults.stall = 0.01;
            g.faults.stallFor = seconds * 20;
            assertFalse(NetherSim.fly(g), "took too long");
            assertTrue(g.flight.arrived(), g.end);
            assertTrue(g.stalls > 2, "only " + g.stalls);
            assertTrue(g.mostAtOnce <= 1, g.mostAtOnce + " rockets at once after " + seconds + " s");
            assertTrue(g.swapsAtOnce <= 1);
            assertEquals(0, g.damage);
            assertTrue(g.touches <= 2, g.touches + " touches");
        }
    }

    /** Around a goal in rock it once went for all the land that wasn't loaded yet, for minutes and 800 blocks away. */
    @Test void doesntStrayAroundAGoalItCantGetTo() {
        for (long seed = 1; seed <= 3; seed++) {
            var g = new FakeGame(caves(seed).walled(128, 500, 40, 6, Double.NaN), NetherSim.faults("normal"), seed, new RouteSearch(), 128.5, 66, 200.5, 128, 500, 12);
            assertFalse(NetherSim.fly(g), "took too long");
            assertTrue(g.end.startsWith("Found no way"), g.end);
            assertTrue(g.t < 1500, g.t + " ticks");
            var in = new FakeGame(caves(seed).walled(128, 500, 40, 6, 1.6), NetherSim.faults("normal"), seed, new RouteSearch(), 128.5, 66, 200.5, 128, 500, 20);
            assertFalse(NetherSim.fly(in), "took too long");
            assertTrue(in.flight.arrived(), in.end);
        }
    }

    @Test void saysSoWhereItCantGetOut() {
        for (int wide = 2; wide <= 3; wide++) {
            // Of two blocks the way is known, but nothing flies round those corners.
            var g = new FakeGame(corridors(wide, wide == 2), NetherSim.faults("normal"), 1, new RouteSearch(), 61, 81, 24.5, 128, 700, 30);
            assertFalse(NetherSim.fly(g), "took too long");
            if (wide == 3) {
                assertStarts(NetherFlight.TIGHT, g.end);
                assertTrue(g.onGround && g.t < 200, "after " + g.t);
            } else assertTrue(g.flight.arrived() || g.end.startsWith("Found no way") || g.end.equals("Asks to be landed: It doesn't get away from here"), g.end);
            assertTrue(g.usedRockets < 40, g.usedRockets + " rockets in " + g.t + " ticks: " + g.end);
        }
    }

    @Test void takesTheNextRocketOnlyWhenTheLastIsOver() {
        // Right above the ground, where it needs one all the time.
        var land = Terrain.made(16, 16, (x, y, z) -> x > 100 && x < 156 && z > 100 && z < 156 && y > 60 && y < 67 ? Terrain.AIR : Terrain.SOLID);
        var g = new FakeGame(land, NetherSim.faults("normal"), 1, new RouteSearch(), 128.5, 63, 128.5, 128, 130, 30);
        for (int i = 0; i < 2400 && g.tick(); i++) { }
        assertTrue(g.flight.arrived(), g.end);
        assertTrue(g.t >= 2400, g.end);
        assertTrue(g.usedRockets < 2400 / 35, g.usedRockets + " rockets");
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

    /** Looking back every tick keeps it in place with a rocket on, but it went nine times round in a second. */
    @Test void doesntWhirlRound() {
        int flips = 0, ticks = 0;
        for (long seed = 1; seed <= 3; seed++) {
            var g = fly(caves(seed), "normal", seed);
            flips += g.flips;
            ticks += g.t;
            assertTrue(g.mostTurns <= 4, g.mostTurns + " turns in a second");
        }
        assertTrue(flips * 50 < ticks, flips + " of " + ticks);
    }

    /** Skeletons everywhere below. Standing still for the land above one it was shot down to half its health. */
    @Test void doesntStandStillWhereSomethingShoots() {
        for (boolean sees : new boolean[]{true, false}) {
            int hits = 0;
            for (long seed = 1; seed <= 3; seed++) {
                var slow = NetherSim.faults("newland");
                slow.fireball = 0;
                slow.archers = 16;
                slow.seesShooters = sees;
                var g = new FakeGame(caves(seed), slow, seed, new RouteSearch(), 128.5, 66, 24.5, 128, 1230, 30);
                assertFalse(NetherSim.fly(g));
                assertTrue(g.flight.arrived(), g.end);
                hits += g.arrowHits;
            }
            assertTrue(hits <= (sees ? 1 : 20), hits + " hits, told of them: " + sees);
        }
    }

    /** Halls over the lava sea with low doors between them. It waited 2 blocks above the lava, and a fireball knocked it in. */
    @Test void standsStillHighAboveLava() {
        var halls = Terrain.made(16, 80, (x, y, z) -> y < 5 || y > (z % 96 < 16 ? 44 : 100) || x < 40 || x > 216 ? Terrain.SOLID : y < 32 ? Terrain.LAVA : Terrain.AIR);
        int low = 0;
        for (long seed = 1; seed <= 4; seed++) {
            var g = new FakeGame(halls, NetherSim.faults("newland"), seed, new RouteSearch(), 128.5, 40, 24.5, 128, 1230, 30);
            assertFalse(NetherSim.fly(g));
            assertTrue(g.flight.arrived(), g.end);
            low += g.stoodLow;
        }
        assertTrue(low < 150, low + " ticks");
    }

    /** The server moves it back and doesn't take the next starts. Each looked like a glide, so it never saw how far it fell, and ended in lava. */
    @Test void leavesWhenItCannotGlideOverLava() {
        var sea = Terrain.made(16, 80, (x, y, z) -> y < 5 || y > 110 || x < 40 || x > 216 ? Terrain.SOLID : y < 32 ? Terrain.LAVA : Terrain.AIR);
        for (int lost : new int[]{1, 40}) for (long seed = 1; seed <= 4; seed++) {
            var g = new FakeGame(sea, NetherSim.faults("normal"), seed, new RouteSearch(), 128.5, 60, 24.5, 128, 1230, 30);
            while (g.t < 200) assertTrue(g.tick());
            g.refuseStarts();
            g.refuses = lost;
            g.back(new double[]{g.x, lost == 1 ? 50 : 44, g.z, 0, 0, 0});
            g.gliding = false;
            assertFalse(NetherSim.fly(g));
            assertTrue(g.flight.arrived(), g.end);
            assertEquals(0, g.lavaTicks);
            assertEquals(lost == 1 ? 0 : 1, g.rejoins);
        }
    }

    @Test void saysThatItHangsOverLava() {
        var sea = Terrain.made(16, 80, (x, y, z) -> y < 5 || y > 110 || x < 40 || x > 216 ? Terrain.SOLID : y < 32 ? Terrain.LAVA : Terrain.AIR);
        var g = new FakeGame(sea, NetherSim.faults("normal"), 1, new RouteSearch(), 128.5, 60, 24.5, 128, 1230, 30);
        while (g.t < 200) assertTrue(g.tick());
        g.faults.refuseStays = 1;
        g.refuseStarts();
        g.refuses = 1000;
        g.back(new double[]{g.x, 60, g.z, 0, 0, 0});
        g.gliding = false;
        assertFalse(NetherSim.fly(g));
        assertEquals(0, g.lavaTicks);
        assertTrue(g.end.contains("LOW OVER LAVA"), g.end);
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

    private void air() { ground(new long[Land.LONGS]); }

    private void ground(long[] blocked) {
        long[] none = new long[Land.LONGS];
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) land.came(x, z, new Land.Blocks(blocked, none, none, none));
        do land.settle((x, z) -> true); while (!land.followed());
    }

    private static final Bag BAG = new Bag(64, 16, 8, 0, 5, true);
    private static Body body(double health) { return new Body(health, 0, 20, 10, 0, false); }

    /** Still in the air, or in lava. */
    private static Now now(boolean inLava, boolean gliding, Body body, Bag bag, boolean popped) {
        return new Now(8, 70, 8, 0, 0, 0, false, inLava, gliding, false, body, bag, 100, 400, 2, 4, false, popped, List.of());
    }

    private static Now now(boolean gliding, double health, int rockets, int wear, int spares, boolean back) {
        return new Now(8, 70, 8, 0, 0, 0.8, false, false, gliding, false, body(health), BAG, rockets, wear, spares, 4, back, false, List.of());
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

    private static final Bag NO_TOTEM = new Bag(64, 16, 8, 0, 0, false), NOTHING = new Bag(0, 0, 0, 0, 0, false);

    private static void assertStarts(String what, String text) { assertTrue(text != null && text.startsWith(what), text); }

    private NetherFlight another() {
        return new NetherFlight(land, 8, 900, 20, new Router() {
            @Override public void ask(RouteSearch.Want want) { }
            @Override public RouteSearch.Route take() { return null; }
            @Override public boolean busy() { return true; }
        });
    }

    @Test void lowHealthAloneIsNoReasonToLeave() {
        air();
        for (double health : new double[]{1, 5, 10}) for (Bag bag : new Bag[]{BAG, NO_TOTEM, NOTHING}) {
            var f = another();
            boolean ate = false;
            for (int i = 0; i < 1100; i++) {
                // A rocket burns now and then, which is when it eats.
                var order = f.tick(new Now(8, 70, 8, 0, 0, 0.8, false, false, true, i % 60 < 40, new Body(health, 0, 17, 0, 0, false), bag, 100, 400, 2, 4, false, false, List.of()));
                assertEquals(Kind.FLY, order.kind(), "health " + health + ": " + order.why());
                ate |= order.use() == Use.GOLDEN_APPLE;
                assertNotEquals(Use.ENCHANTED_APPLE, order.use());
            }
            assertEquals(bag != NOTHING, ate);
        }
    }

    @Test void leavesForAWhileWhenHurtWithoutATotem() {
        air();
        for (int i = 0; i < 20; i++) flight.tick(now(false, true, body(20), NO_TOTEM, false));
        var order = flight.tick(now(false, true, body(7.5), NO_TOTEM, false));
        assertEquals("Only 8 health left, and no totem", order.why());
        assertTrue(order.comeBack());
        // The next time it begins with getting well.
        flight.rejoined();
        air();
        for (int i = 0; i < 200; i++) assertNotEquals(Kind.LOG_OUT, flight.tick(now(false, true, body(7.5), NO_TOTEM, false)).kind());
        assertEquals("Getting well again", flight.doing());
        // With a totem it doesn't leave at all.
        var other = another();
        for (int i = 0; i < 200; i++) assertNotEquals(Kind.LOG_OUT, other.tick(now(false, true, body(i < 20 ? 20 : 2), BAG, false)).kind());
    }

    /** An effect takes a health a second: it eats at 12, an ordinary one when there is one, and stays although no totem is left. */
    @Test void eatsSoonerWhenItGoesOn() {
        for (int apples = 0; apples <= 5; apples += 5) {
            air();
            var f = another();
            Use ate = Use.NOTHING;
            double at = 0;
            for (int i = 0; i < 200 && ate == Use.NOTHING; i++) {
                double health = i < 20 ? 20 : 14 - (i - 20) / 20;
                var order = f.tick(now(false, true, body(health), new Bag(0, apples, 64, 0, 0, false), false));
                assertEquals(Kind.FLY, order.kind());
                ate = order.use();
                at = health;
            }
            assertEquals(apples > 0 ? Use.GOLDEN_APPLE : Use.ENCHANTED_APPLE, ate);
            assertEquals(12, at, 1);
        }
    }

    /** An effect takes one health at a time and is still there after a login. A hit takes more, and then it is better to be gone. */
    @Test void doesntLeaveForAnEffect() {
        for (int lost = 1; lost <= 4; lost += 3) {
            air();
            var f = another();
            f.tick(now(false, true, body(9), new Bag(0, 16, 0, 0, 0, false), false));
            var order = f.tick(now(false, true, body(9 - lost), new Bag(0, 16, 0, 0, 0, false), false));
            assertEquals(lost == 1 ? Kind.FLY : Kind.LOG_OUT, order.kind());
        }
    }

    /** Hangs, move-backs, fireballs, a skull and slow land at once, without a totem. Standing still it once let the wither go on, with 16 apples. */
    @Test void eatsInsteadOfStandingStill() {
        for (long seed = 1; seed <= 4; seed++) {
            var g = new FakeGame(caves(seed), NetherSim.faults("rough"), seed, new RouteSearch(), 128.5, 66, 100.5, 128, 1200, 20);
            g.skullAt = 200;
            g.totems = 0;
            g.totemInHand = false;
            assertFalse(NetherSim.fly(g), "took too long");
            assertTrue(g.flight.arrived(), g.end);
            assertTrue(g.least >= 5, "lowest " + g.least);
        }
    }

    @Test void waitsForTheNewsOfATotem() {
        air();
        flight.tick(now(false, true, body(20), new Bag(64, 16, 8, 0, 1, true), false));
        for (int i = 0; i < 5; i++) assertEquals(Kind.FLY, flight.tick(now(false, true, body(1), NO_TOTEM, false)).kind());
        assertEquals("Only 1 health left, and no totem", flight.tick(now(false, true, body(1), NO_TOTEM, false)).why());
    }

    @Test void asksToBeLandedWhileItStillCan() {
        air();
        for (int i = 0; i < 40; i++) flight.tick(now(true, 20, 25, 400, 0, false));
        assertNull(flight.mustLand());
        for (int i = 0; i < 40; i++) assertEquals(Kind.FLY, flight.tick(now(true, 20, 24, 400, 2, false)).kind());
        assertEquals("Only 24 rockets left", flight.mustLand());
        for (int i = 0; i < 40; i++) flight.tick(now(true, 20, 100, 99, 1, false));
        assertNull(flight.mustLand(), "one more to wear");
        for (int i = 0; i < 40; i++) flight.tick(now(true, 20, 100, 99, 0, false));
        assertEquals("The last elytra is worn", flight.mustLand());
        // Nobody comes.
        NetherFlight.Order order;
        int waited = 0;
        do order = flight.tick(now(true, 20, 100, 99, 0, false)); while (order.kind() == Kind.FLY && ++waited < 5000);
        assertTrue(waited > 1000 && waited < 1300, "waited " + waited);
        assertFalse(order.comeBack());
    }

    /** Whoever starts it again after an end finds it as it was, and that must not be the end again. */
    @Test void noEndIsTheEndAgainRightAfterTheNextLogin() {
        air();
        var hurt = now(false, true, body(4), NO_TOTEM, false);
        Now[][] ends = {
            {now(true), now(false, true, body(4), NO_TOTEM, false)},
            {now(false, true, body(20), NO_TOTEM, false), hurt},
            {now(false, true, body(20), NO_TOTEM, false), now(false, true, new Body(3, 0, 20, 0, 0, true), NO_TOTEM, false)},
            {now(false, true, body(20), NOTHING, false), now(false, true, new Body(3, 0, 20, 0, 0, true), NOTHING, false)},
            {now(true, true, body(20), NOTHING, false), now(true, true, body(3), NOTHING, false)},
            {now(true), now(false, true, body(1), new Bag(64, 16, 8, 0, 1, true), true), now(false, true, body(1), new Bag(64, 16, 8, 0, 1, true), false)},
            {now(true), now(false, true, body(1), BAG, true), now(false, true, body(1), BAG, true)},
            {now(true, 1, 0, 400, 2, false)},
            {now(true, 1, 100, 1, 0, false)},
            {now(false, 1, 100, 1, 0, false)},
            {now(true, 20, 100, 400, 2, true)},
        };
        for (int e = 0; e < ends.length; e++) for (int again = 0; again < 2; again++) {
            var f = another();
            NetherFlight.Order order = null;
            for (int i = 0; i < 5000 && (order == null || order.kind() != Kind.LOG_OUT); i++) order = f.tick(ends[e][Math.min(i, ends[e].length - 1)]);
            assertEquals(Kind.LOG_OUT, order.kind(), "end " + e);
            if (again == 0) f = another();
            else if (!order.comeBack()) continue;
            f.rejoined();
            air();
            Now last = ends[e][ends[e].length - 1];
            for (int i = 0; i < 600; i++) {
                var next = f.tick(new Now(8, 70, 8, 0, 0, 0, false, last.inLava(), i > 2, false, last.body(), last.bag(), last.rockets(), last.wearLeft(), last.spares(), 4, false, false, List.of()));
                assertNotEquals(Kind.LOG_OUT, next.kind(), "end " + e + " again after " + i + " ticks: " + next.why());
                assertNotEquals("Waiting for the world to load", f.doing());
            }
        }
    }

    /** Falling with nothing to open: a totem and solid ground are better than leaving over and over. */
    @Test void fallsOnATotemWhenThereAreNoElytraLeft() {
        long[] ground = new long[Land.LONGS];
        for (int i = 0; i < ground.length; i += 2) ground[i] = (1L << 41) - 1;
        ground(ground);
        for (boolean totem : new boolean[]{true, false}) {
            var f = another();
            double y = 90, vy = 0;
            NetherFlight.Order order;
            do {
                order = f.tick(new Now(8, y, 8, 0, vy, 0, false, false, false, false, body(20), totem ? BAG : NO_TOTEM, 100, 1, 0, 4, false, false, List.of()));
                y += vy;
                vy = (vy - 0.08) * 0.98;
            } while (order.kind() == Kind.FLY && y > 41);
            assertEquals(totem ? Kind.FLY : Kind.LOG_OUT, order.kind());
        }
    }

    @Test void changesTheElytraInTime() {
        air();
        assertFalse(flight.tick(now(true)).swap());
        assertTrue(flight.tick(now(true, 20, 100, 30, 2, false)).swap());
        assertFalse(flight.tick(now(true, 20, 100, 30, 2, false)).swap(), "once is enough until the answer is here");
        for (int i = 0; i < 40; i++) flight.tick(now(true, 20, 100, 1, 0, false));
        assertEquals("No elytra left", flight.mustLand());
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
            for (int t = 0; t < 30; t++) if (f.tick(new Now(8, 70, 8, 0, 0, 0, false, false, false, false, body(20), BAG, 100, 1, 2, ping, false, false, List.of())).swap()) swaps++;
            assertTrue(swaps >= 4 && swaps <= 8, swaps + " at " + ping);
        }
    }

    @Test void leavesInTheAirInsteadOfHittingTheGround() {
        long[] ground = new long[Land.LONGS];
        for (int i = 0; i < ground.length; i += 2) ground[i] = (1L << 41) - 1;
        ground(ground);
        double y = 90, vy = 0;
        NetherFlight.Order order;
        do {
            order = flight.tick(new Now(8, y, 8, 0, vy, 0, false, false, false, false, body(20), BAG, 100, 1, 1, 4, false, false, List.of()));
            y += vy;
            vy = (vy - 0.08) * 0.98;
        } while (order.kind() == Kind.FLY && y > 41);
        assertEquals(Kind.LOG_OUT, order.kind());
        assertTrue(order.comeBack());
        assertTrue(y < 50, "not before it has to, at " + y);
    }

    @Test void getsOutOfLava() {
        air();
        var order = flight.tick(now(true, false, body(16), BAG, false));
        assertTrue(order.jump());
        assertTrue(order.pitch() < -70);
        // First the rocket, since that is only one click, and then the apple until it is eaten.
        order = flight.tick(now(true, true, body(16), BAG, false));
        assertTrue(order.jump() && order.rocket());
        assertEquals(Use.NOTHING, order.use());
        for (int i = 0; i < 34; i++) {
            order = flight.tick(now(true, true, body(12), BAG, false));
            assertEquals(Use.ENCHANTED_APPLE, order.use(), "tick " + i);
            assertFalse(order.rocket());
        }
        // Fireproof it has better things to do than eating.
        for (int i = 0; i < 20; i++) order = flight.tick(now(true, true, new Body(12, 16, 20, 5, 5900, true), new Bag(64, 16, 7, 0, 5, true), false));
        assertEquals(Use.NOTHING, order.use());
    }

    @Test void drinksBeforeItEatsTheGoodApples() {
        air();
        var bag = new Bag(64, 16, 8, 1, 5, true);
        flight.tick(now(true, true, body(20), bag, false));
        assertEquals(Use.FIRE_POTION, flight.tick(now(true, true, body(20), bag, false)).use());
    }

    @Test void neverLogsOutInLavaBecauseOfItsHealth() {
        air();
        assertEquals(Kind.FLY, flight.tick(now(true, true, body(3), BAG, false)).kind());
        assertEquals(Kind.FLY, flight.tick(now(false, true, new Body(3, 0, 20, 5, 0, true), BAG, false)).kind(), "still burning");
        // Only when there is nothing else left at all.
        for (int i = 0; i < 70; i++) assertEquals(Kind.FLY, flight.tick(now(true, true, body(3), NOTHING, false)).kind());
        assertStarts("Only 2 health left, and it is in lava. It has nothing", flight.tick(now(true, true, body(2), NOTHING, false)).why());
    }

    /** What it eats when nothing hurts it. */
    private static Use ordinary(Body body, Bag bag) {
        var care = new Care(2);
        var now = now(false, true, body, bag, false);
        care.look(now);
        return care.eat(now, true);
    }

    @Test void eatsOrdinaryFoodAndKeepsTheGoodApples() {
        assertEquals(Use.NOTHING, ordinary(body(20), BAG));
        assertEquals(Use.FOOD, ordinary(new Body(15, 0, 19, 0, 0, false), BAG));
        assertEquals(Use.FOOD, ordinary(new Body(20, 0, 16, 0, 0, false), BAG));
        assertEquals(Use.NOTHING, ordinary(new Body(15, 0, 20, 8, 0, false), BAG), "heals by itself");
        assertEquals(Use.GOLDEN_APPLE, ordinary(new Body(11, 0, 20, 0, 0, false), BAG));
        assertEquals(Use.NOTHING, ordinary(new Body(11, 0, 20, 0, 0, false), new Bag(64, 0, 8, 0, 5, true)), "not for that");
    }

    /** After lava at a portal it burned from 15.7 health down to 7.7 with 64 good apples in the bag, and ate carrots. */
    @Test void eatsAnAppleBeforeTheFireTakesTooMuch() {
        var good = new Bag(64, 0, 64, 0, 5, true);
        assertEquals(Use.NOTHING, ordinary(new Body(20, 0, 20, 5, 0, true), good), "the fire doesn't take that much");
        assertEquals(Use.ENCHANTED_APPLE, ordinary(new Body(15.7, 0, 20, 5, 0, true), good));
        assertEquals(Use.GOLDEN_APPLE, ordinary(new Body(15.7, 0, 20, 5, 0, true), BAG), "an ordinary one will do");
        assertEquals(Use.ENCHANTED_APPLE, ordinary(new Body(10, 0, 20, 5, 0, true), BAG));
        assertNotEquals(Use.ENCHANTED_APPLE, ordinary(new Body(10, 0, 20, 5, 300, true), good), "fireproof already");
        assertNotEquals(Use.ENCHANTED_APPLE, ordinary(new Body(10, 0, 20, 5, 0, false), good), "nothing burns");
    }

    @Test void dropsTheCarrotForTheApple() {
        var care = new Care(2);
        var hungry = now(false, true, new Body(16, 0, 17, 0, 0, false), BAG, false);
        for (int i = 0; i < 10; i++) {
            care.look(hungry);
            assertEquals(Use.FOOD, care.eat(hungry, true));
        }
        var burning = now(false, true, new Body(9, 0, 17, 0, 0, true), BAG, false);
        care.look(burning);
        assertEquals(Use.NOTHING, care.eat(burning, false), "the key has to be let go");
        for (int i = 0; i < 32; i++) {
            care.look(burning);
            assertEquals(Use.ENCHANTED_APPLE, care.eat(burning, false));
        }
    }

    private NetherFlight.Order popped(int limit, int left) {
        air();
        flight.keepTotems(limit);
        flight.tick(now(true));
        var bag = new Bag(64, 16, 8, 0, left, false);
        var order = flight.tick(now(false, true, new Body(1, 8, 20, 5, 800, false), bag, true));
        assertTrue(left == 0 || order.totem(), "the next one goes into the hand at once");
        for (int i = 0; i < 40 && order.kind() == Kind.FLY; i++) order = flight.tick(now(false, true, new Body(4, 8, 20, 5, 700, false), bag, false));
        return order;
    }

    @Test void leavesAfterATotemOnlyWithTooFewLeft() {
        assertStarts("A totem went off, and only 1 are left. It stays out below 2.", popped(2, 1).why());
    }

    @Test void goesOnAfterATotemWithEnoughLeft() {
        assertEquals(Kind.FLY, popped(2, 2).kind());
        assertEquals("Getting well again", flight.doing());
        flight.tick(now(true));
        assertNotEquals("Getting well again", flight.doing());
        // A second one so soon means that something is clearly wrong here.
        assertStarts("Two totems went off within two minutes. ", flight.tick(now(false, true, body(1), BAG, true)).why());
    }

    @Test void canLeaveAfterTheFirstTotemWhateverIsLeft() {
        assertFalse(popped(99, 30).comeBack());
        assertNotNull(flight.over());
    }

    @Test void getsOutOfTheLavaBeforeItLeaves() {
        air();
        flight.tick(now(true));
        var bag = new Bag(64, 16, 8, 0, 1, true);
        var order = flight.tick(now(true, true, new Body(1, 8, 20, 5, 800, true), bag, true));
        for (int i = 0; i < 500; i++) {
            order = flight.tick(now(true, true, new Body(1, 8, 20, 5, 800 - i, true), bag, false));
            assertEquals(Kind.FLY, order.kind());
        }
        assertEquals(Kind.LOG_OUT, flight.tick(now(false, true, new Body(10, 0, 20, 5, 300, false), bag, false)).kind());
    }

    @Test void livesInPoolsOfAnyDepth() {
        // A lake 25 deep, half of it under a ceiling.
        var lake = Terrain.made(12, 30, (x, y, z) -> y < 6 || y > 110 || y > 31 && y < 60 && z / 24 % 2 == 1 ? Terrain.SOLID : y < 32 ? Terrain.LAVA : Terrain.AIR).findRoom();
        var search = new RouteSearch();
        int used = 0;
        for (int i = 0; i < 80; i++) {
            var g = LavaSim.game(lake, i, "all", search, 1 + i % 20, i % 3 == 0, new boolean[1]);
            assertTrue(LavaSim.fly(g), "start " + i + ": " + g.end);
            assertFalse(g.dead);
            used += g.pops;
        }
        assertTrue(used <= 2, used + " totems");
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
