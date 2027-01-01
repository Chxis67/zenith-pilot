package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class ArrivalTest {
    private static final Predicate<Cell> NATURAL = c -> false;
    private static final Cell IN = new Cell(1, 65, 0);

    /** Everything is rock or air, apart from what is put there. The way the server makes a portal: 14 obsidian, let into the floor. */
    private static final class Made extends Flat {
        final Kind rest;
        Made(Kind rest) { this.rest = rest; }

        @Override public Kind at(int x, int y, int z) {
            Kind k = set.get(new Cell(x, y, z));
            return k != null ? k : rest;
        }
        @Override public int top(int x, int z) {
            for (int y = 127; y > 0; y--) if (at(x, y - 1, z) != Kind.AIR) return y;
            return 0;
        }
        void fill(int x1, int y1, int z1, int x2, int y2, int z2, Kind k) {
            for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) set(x, y, z, k);
        }
        Made portal() {
            fill(0, 64, 0, 3, 68, 0, Kind.OBSIDIAN);
            fill(1, 65, 0, 2, 67, 0, Kind.PORTAL);
            return this;
        }
    }

    /** Under a tree it goes on to where it can take off. */
    @Test void stepsOutFromUnderATree() {
        Flat f = new Flat();
        Cell here = new Cell(1, 64, 0);
        assertEquals(Arrival.How.GOOD, Arrival.judge(f, here, true, List.of(), NATURAL, c -> c.distance(here) > 7).how());
        assertTrue(Arrival.judge(f, here, true, List.of(), NATURAL, c -> c.distance(here) > 7).out().distance(here) > 7);
        assertEquals("it came out in a cave", Arrival.judge(f, here, true, List.of(), NATURAL, c -> false).why());
    }

    private static Arrival.Verdict judge(Blocks b, boolean sky) { return Arrival.judge(b, IN, sky, List.of(), NATURAL); }

    /** The floor that the server lays when there is none. */
    private static Made platform(Kind below) {
        Made m = new Made(Kind.AIR);
        m.fill(1, 64, -1, 2, 64, 1, Kind.OBSIDIAN);
        if (below != null) m.fill(-30, 20, -30, 30, 31, 30, below);
        return m.portal();
    }

    @Test void overLava() {
        Made m = platform(Kind.LAVA);
        var v = judge(m, false);
        assertEquals(Arrival.How.GOOD, v.how(), v.why());
        walk(m, v.out());
    }

    @Test void inRock() {
        Made m = new Made(Kind.GROUND);
        m.fill(0, 65, -1, 3, 68, 1, Kind.AIR);
        assertEquals("there is no room to take off", judge(m.portal(), false).why());
        m.fill(-6, 65, 1, 9, 71, 9, Kind.AIR);
        var v = judge(m, false);
        assertEquals(Arrival.How.GOOD, v.how(), "a big room is enough, the flyer finds the way out");
        walk(m, v.out());
    }

    @Test void walledIn() {
        Made m = platform(null);
        m.fill(0, 65, -1, 3, 68, -1, Kind.OBSIDIAN);
        m.fill(0, 65, 1, 3, 68, 1, Kind.OBSIDIAN);
        assertEquals("the portal is closed in", judge(m, false).why());
    }

    @Test void lavaAtThePortal() {
        Made m = platform(null);
        m.set(1, 66, 2, Kind.LAVA);
        m.set(2, 66, -2, Kind.LAVA);
        assertEquals("lava or fire is at the portal", judge(m, false).why());
        // With ground to walk on it gets away from it.
        m.fill(-12, 64, 1, 12, 64, 2, Kind.GROUND);
        m.fill(1, 64, 3, 12, 64, 12, Kind.GROUND);
        var v = judge(m, false);
        assertEquals(Arrival.How.GOOD, v.how(), v.why());
        for (int d = -2; d <= 2; d++) assertNotEquals(Kind.LAVA, m.at(v.out().add(d, 1, 0)));
    }

    /** Still some blocks away, but it comes. On the other side it has to go around the frame first. */
    @Test void outOnTheSideThatLavaReachesLast() {
        for (int side : new int[] {-1, 1}) {
            Made m = platform(null);
            m.fill(-9, 64, -9, 12, 64, 9, Kind.GROUND);
            Made dry = m.portal();
            m.fill(-2, 65, 4 * side, 5, 65, 4 * side, Kind.LAVA);
            var v = judge(dry, false);
            assertEquals(Arrival.How.GOOD, v.how(), v.why());
            assertTrue(v.out().z() * side < 0, v.out() + " with lava on side " + side);
        }
    }

    /** Its own blocks are on the other side of the portal, and it stands on this one. From here the other side can't be reached, and its own can. */
    @Test void backFromThisSideOfItsOwnWalls() {
        Made m = platform(null);
        m.fill(-9, 64, -9, 12, 64, 9, Kind.GROUND);
        Made b = m.portal();
        m.fill(0, 65, -1, 3, 68, -1, Kind.GROUND);
        // Low, and lava a bit off.
        m.fill(-9, 68, -9, 12, 69, 9, Kind.GROUND);
        m.fill(-3, 65, 5, 6, 65, 5, Kind.LAVA);
        World w = new World(m, new Random(1));
        w.stand(1.5, 65, 1.5);
        for (int i = 0; i < 5; i++) w.run(Act.look(0, 0));
        var v = judge(b, Walk.feet(w));
        assertNotEquals(Arrival.How.GOOD, v.how());
        assertNotNull(v.out(), v.why());
        StepOut other = new StepOut(new Cell(1, 65, -1)), here = new StepOut(v.out());
        for (int i = 0; i < 100 && !other.failed(); i++) w.run(other.tick(w));
        assertTrue(other.failed());
        for (int i = 0; i < 100 && !here.done(); i++) {
            w.run(here.tick(w));
            assertFalse(here.failed(), "to " + v.out());
        }
        assertTrue(here.done());
        assertFalse(Walk.inTrouble(w));
    }

    private static Arrival.Verdict judge(Blocks b, Cell feet) { return Arrival.judge(b, feet, false, List.of(), NATURAL); }

    /** A floor three blocks wide in a lake. It has to go out for a moment, or the portal doesn't take it back. */
    @Test void lavaAllAround() {
        Made m = new Made(Kind.AIR);
        m.fill(-9, 63, -9, 12, 63, 9, Kind.GROUND);
        m.fill(-9, 64, -9, 12, 64, 9, Kind.LAVA);
        m.fill(-2, 64, -1, 5, 64, 1, Kind.GROUND);
        var v = judge(m.portal(), false);
        assertEquals("lava or fire is at the portal", v.why());
        assertNotNull(v.out());
        walk(m, v.out());
        // Above the floor it flows, and then there is no place to stand.
        m.fill(-2, 65, 2, 5, 65, 2, Kind.LAVA);
        m.fill(-2, 65, -2, 5, 65, -2, Kind.LAVA);
        assertNull(judge(m, false).out());
    }

    @Test void company() {
        Made m = platform(null);
        assertEquals("something dangerous is near", Arrival.judge(m, IN, false, List.of(new Site.Thing(8, 66, 6)), NATURAL).why());
        assertEquals(Arrival.How.GOOD, Arrival.judge(m, IN, false, List.of(new Site.Thing(40, 66, 6)), NATURAL).how());
        Set<Cell> bricks = new HashSet<>();
        for (int x = -4; x < 5; x++) for (int z = 2; z < 7; z++) bricks.add(new Cell(x, 63, z));
        assertEquals("something is built here", Arrival.judge(m, IN, false, List.of(), bricks::contains).why());
    }

    @Test void inTheOverworld() {
        Made field = new Made(Kind.AIR);
        field.fill(-20, 60, -20, 20, 64, 20, Kind.GROUND);
        var v = judge(field.portal(), true);
        assertEquals(Arrival.How.GOOD, v.how(), v.why());
        walk(field, v.out());

        Made cave = new Made(Kind.GROUND);
        cave.fill(-12, 65, -12, 12, 72, 12, Kind.AIR);
        assertEquals("it came out in a cave", judge(cave.portal(), true).why());
        // A hole in the roof within a few steps is as good as the surface.
        cave.fill(5, 65, 5, 9, 127, 9, Kind.AIR);
        v = judge(cave, true);
        assertEquals(Arrival.How.GOOD, v.how(), v.why());
        walk(cave, v.out());
        assertEquals(Arrival.How.GOOD, judge(platform(Kind.WATER), true).how(), "a platform over the sea");
    }

    /** The ones it builds itself stand on the ground, so it is a step down. */
    /** The surface is 16 blocks of water above it, frozen or not. */
    @Test void inACaveUnderTheSea() {
        for (Kind top : new Kind[]{Kind.WATER, Kind.ICE, Kind.GROUND}) {
            Made m = new Made(Kind.GROUND);
            m.fill(-6, 65, -9, 9, 69, 9, Kind.AIR);
            m.fill(-30, 80, -30, 30, 95, 30, Kind.WATER);
            m.fill(-30, 96, -30, 30, 96, 30, top);
            m.fill(-30, 97, -30, 30, 127, 30, Kind.AIR);
            var v = judge(m.portal(), true);
            assertEquals(Arrival.How.CAVE, v.how(), v.why());
            assertEquals(top != Kind.GROUND, v.sea());
        }
    }

    /** Back at a portal that it built in the air over the sea: two blocks in front of it, and nothing else. */
    @Test void backAtOneInTheAir() {
        for (int side = -1; side <= 1; side += 2) {
            Made m = new Made(Kind.AIR);
            m.fill(-60, 0, -60, 60, 40, 60, Kind.WATER);
            m.portal();
            m.fill(1, 64, side, 2, 64, side, Kind.GROUND);
            var v = judge(m, true);
            assertEquals(Arrival.How.GOOD, v.how(), v.why());
            walk(m, v.out());
        }
    }

    @Test void standingOnTheGround() {
        for (int seed = 0; seed < 60; seed++) {
            Random r = new Random(seed);
            Made m = new Made(Kind.AIR);
            m.fill(-20, 60, -20, 20, 63, 20, Kind.GROUND);
            for (int i = 0; i < seed; i++) m.set(r.nextInt(-12, 13), 64, r.nextInt(-12, 13), r.nextInt(3) == 0 ? Kind.GROUND : Kind.PLANT);
            m.portal();
            m.set(0, 64, 0, Kind.BLOCK);
            var v = judge(m, true);
            if (v.how() == Arrival.How.GOOD) walk(m, v.out());
        }
    }

    /** On a ledge, where the only place with open sky is a step up. */
    @Test void upAStep() {
        Made m = new Made(Kind.AIR);
        m.fill(-20, 55, -2, 20, 63, 0, Kind.GROUND);
        m.fill(4, 64, -9, 20, 64, 9, Kind.GROUND);
        m.portal();
        walk(m, new Cell(5, 65, -1));
        walk(m, new Cell(9, 65, -4));
    }

    @Test void notLoaded() {
        Made m = platform(null);
        m.set(7, 65, 6, Kind.UNKNOWN);
        assertEquals(Arrival.How.UNKNOWN, judge(m, false).how());
    }

    /** Lava runs in after it has begun to step out, at any moment of that. It isn't touched by it, and gets back into the portal. */
    @Test void backWhenLavaComes() {
        for (int seed = 0; seed < 120; seed++) {
            Random r = new Random(seed);
            Made m = platform(null);
            Cell out = judge(m, false).out();
            assertNotNull(out);
            World w = new World(m, r);
            w.stand(1.3 + r.nextDouble() * 1.4, 65, 0.5);
            for (int i = 0; i < 5; i++) w.run(Act.look(0, 0));
            StepOut o = new StepOut(out, true);
            // Toward it from the far side of the platform, one block in ten ticks as in the nether.
            int from = r.nextInt(25), way = Integer.signum(out.z()), t = 0;
            for (; !o.failed() && !o.done(); t++) {
                lava(m, out, way, t - from);
                w.run(o.tick(w));
                assertTrue(t < 200);
            }
            if (!o.failed()) continue; // off before it came
            String failed = t + " " + w.x + " " + w.y + " " + w.z;
            Cell aside = Arrival.aside(m, Walk.feet(w));
            if (aside == null) continue;
            StepOut back = new StepOut(aside);
            for (; !back.done(); t++) {
                lava(m, out, way, t - from);
                assertFalse(back.failed(), "seed " + seed);
                w.run(back.tick(w));
                assertFalse(Walk.inTrouble(w), "seed " + seed + " in it at " + t + " from " + from + " out " + out + " aside " + aside + " at " + w.x + " " + w.y + " " + w.z + " failed at " + failed);
            }
        }
    }

    private static void lava(Made m, Cell out, int way, int since) {
        int far = 3 - since / 10;
        if (since >= 0 && far >= 0) for (int x = -3; x <= 6; x++) if (m.at(x, 65, out.z() + way * far).free()) m.set(x, 65, out.z() + way * far, Kind.LAVA);
    }

    /** Out, and back in through the same portal, from anywhere in it. */
    private static void walk(Made m, Cell out) {
        for (int seed = 0; seed < 40; seed++) {
            World w = new World(m, new Random(seed));
            w.stand(1.3 + w.random.nextDouble() * 1.4, 65, 0.5);
            for (int i = 0; i < 5; i++) w.run(Act.look(0, 0));
            StepOut o = new StepOut(out);
            int t = 0;
            for (; !o.done(); t++) {
                assertTrue(t < 400 && !o.failed(), "seed " + seed + " stuck at " + w.x + " " + w.y + " " + w.z + " on the way to " + out);
                w.run(o.tick(w));
                assertNotEquals(Kind.LAVA, m.at((int) Math.floor(w.x), 64, (int) Math.floor(w.z)), "seed " + seed + " over lava");
            }
            assertEquals(out, Walk.feet(w));
            assertNotEquals(Kind.PORTAL, m.at(Walk.feet(w)));
            Frame f = Frame.burning(w, Walk.feet(w), 14);
            assertNotNull(f);
            assertNull(Builder.missing(w, f) == null ? null : "asks for things");
            Builder b = new Builder(f, true, 6, 2);
            for (t = 0; b.state() == Builder.State.WORKING; t++) {
                assertTrue(t < 600, "didn't get back in");
                w.run(b.tick(w, true));
                assertNotEquals(Kind.LAVA, m.at((int) Math.floor(w.x), 64, (int) Math.floor(w.z)), "seed " + seed + " over lava");
            }
            assertEquals(Builder.State.DONE, b.state(), b.why());
            assertEquals(Kind.PORTAL, m.at(Walk.feet(w)));
            assertEquals(0, w.clicks);
            assertTrue(w.worstFall < 2, "fell " + w.worstFall);
        }
    }
}
