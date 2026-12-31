package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Portals the game puts where there is nothing beside them to stand on. */
class WayOutTest {
    private static final int RUNS = 300 * Integer.getInteger("many", 1);

    /** What is beside the portal: x is 1 on one side and -1 on the other, y counts from the feet. */
    private static World portal(int seed, Function<Cell, Kind> beside) {
        World w = land(seed, beside);
        assertTrue(Walk.exits(w, Walk.feet(w)).isEmpty());
        return w;
    }

    private static World land(int seed, Function<Cell, Kind> beside) {
        Flat land = new Flat() {
            @Override public Kind at(int x, int y, int z) {
                if (x != 0) return y < 60 ? Kind.LAVA : beside.apply(new Cell(x, y - 64, z));
                if (z < -1 || z > 2 || y < 63 || y > 67) return beside.apply(new Cell(1, y - 64, z));
                return z == -1 || z == 2 || y == 63 || y == 67 ? Kind.OBSIDIAN : Kind.PORTAL;
            }
        };
        World w = new World(land, new Random(seed));
        w.quick = 2; // blocks in the air are fine there
        w.delay = seed % 4 * 7;
        w.frame = new Frame(new Cell(0, 63, -1), false);
        w.stand(0.5, 64, 0.5);
        assertEquals(Kind.PORTAL, w.at(0, 64, 0));
        return w;
    }

    private static WayOut run(World w) {
        WayOut o = new WayOut(6);
        for (int i = 0; i < 20; i++) w.run(Act.still(w));
        for (int t = 0; t < 2000 && o.state() == WayOut.State.WORKING; t++) w.run(o.tick(w));
        for (int i = 0; i < 60; i++) w.run(Act.still(w));
        assertEquals(new Cell(0, 64, 0), Walk.feet(w), "it stays in the portal");
        return o;
    }

    private static void opens(World w) {
        WayOut o = run(w);
        assertEquals(WayOut.State.DONE, o.state(), o.why());
        var exits = Walk.exits(w, Walk.feet(w));
        assertFalse(exits.isEmpty());
        for (Cell c : exits) for (Side s : Side.values()) if (s != Side.DOWN) assertNotEquals(Kind.LAVA, w.real(c.to(s)));
        assertTrue(w.frame.lit(w));
    }

    @Test void onALedge() {
        for (int i = 0; i < RUNS; i++) opens(portal(i, c -> Kind.AIR));
    }

    @Test void inRock() {
        for (int i = 0; i < RUNS; i++) opens(portal(i, c -> Kind.GROUND));
    }

    /** As it was found on the test server: a pool of lava on one side, and nothing on the other. */
    @Test void awayFromThePool() {
        for (int i = 0; i < RUNS; i++) {
            World w = portal(i, c -> c.x() < 0 && c.y() < 0 ? Kind.LAVA : c.y() < -1 ? Kind.HARM : Kind.AIR);
            opens(w);
            assertEquals(Kind.LAVA, w.real(new Cell(-1, 63, 0)));
        }
    }

    /** As it was found in a delta: magma all around, and lava three blocks away on one side. It can take off from there then. */
    @Test void putsABlockWhereMagmaWas() {
        for (int i = 0; i < RUNS; i++) {
            World w = portal(i, c -> c.y() == -1 ? c.x() > 1 ? Kind.LAVA : Kind.HARM : c.y() < 0 ? Kind.GROUND : Kind.AIR);
            opens(w);
            var v = Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false);
            assertEquals(Arrival.How.GOOD, v.how(), v.why());
            assertTrue(v.out().x() < 0, "away from the lava");
        }
    }

    @Test void leavesMagmaBesideLava() {
        assertEquals(WayOut.State.FAILED, run(portal(0, c -> c.y() < 0 ? Math.abs(c.x()) > 1 ? Kind.LAVA : Kind.HARM : Kind.AIR)).state());
    }

    /** As the server made 3 of 200: in a flat pool of lava. It steps up onto a block that it puts there, and back in, and never touches the lava. */
    @Test void stepsUpOutOfAPool() {
        for (int i = 0; i < RUNS; i++) {
            Kind pool = i % 3 == 0 ? Kind.WATER : Kind.LAVA;
            World w = land(i, c -> c.y() < 0 ? Kind.GROUND : c.y() == 0 ? pool : Kind.AIR);
            WayOut o = run(w);
            assertEquals(WayOut.State.DONE, o.state(), "run " + i + " " + o.why());
            var v = Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false);
            assertEquals(pool == Kind.LAVA ? Arrival.How.BAD : Arrival.How.GOOD, v.how());
            assertNotNull(v.out(), "it can go back");
            StepOut out = new StepOut(v.out());
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) dry(w, out.tick(w), i);
            assertTrue(out.done(), "run " + i + ", at " + w.x + " " + w.y + " " + w.z);
            assertEquals(65, w.y, 1e-6);
            Builder b = new Builder(w.frame, true, 6, 2);
            for (int t = 0; t < 600 && b.state() == Builder.State.WORKING; t++) dry(w, b.tick(w, true), i);
            for (int t = 0; t < 40; t++) dry(w, Act.still(w), i);
            assertEquals(Kind.PORTAL, w.at(Walk.feet(w)), "run " + i + ", at " + w.x + " " + w.y + " " + w.z + " " + b.state() + " " + b.why());
        }
    }

    /** A ghast is enough for that. The lava runs in where it stands, so it doesn't look round, light it again or walk back in. */
    @Test void leavesAPoolWhenThePortalGoesOut() {
        for (int i = 0; i < 200; i++) {
            World w = land(i, c -> c.y() < 0 ? Kind.GROUND : c.y() == 0 ? Kind.LAVA : Kind.AIR);
            assertEquals(WayOut.State.DONE, run(w).state());
            assertFalse(Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false).soon());
            assertFalse(w.frame.floods(w));
            for (int[] in : Frame.INSIDE) w.set(w.frame.cell(in), Kind.AIR);
            for (int t = 0; t < 40; t++) w.run(Act.still(w));
            assertTrue(w.frame.floods(w));
            var v = Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false);
            assertTrue(v.soon());
            assertEquals(65, v.start().y());
            StepOut out = new StepOut(v.start());
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) dry(w, out.tick(w), i);
            assertTrue(out.done(), "run " + i + ", at " + w.x + " " + w.y + " " + w.z);
            // Once it is up there, too.
            v = Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false);
            assertEquals(Walk.feet(w), v.start());
        }
    }

    /** The same before it has put anything there. One block, and up onto it. */
    @Test void putsABlockWhenThePortalGoesOutFirst() {
        for (int i = 0; i < 200; i++) {
            World w = land(i, c -> c.y() < 0 ? Kind.GROUND : c.y() == 0 ? Kind.LAVA : Kind.AIR);
            for (int[] in : Frame.INSIDE) w.set(w.frame.cell(in), Kind.AIR);
            for (int t = 0; t < 40; t++) w.run(Act.still(w));
            var v = Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false);
            assertTrue(v.soon());
            assertNull(v.start());
            int blocks = w.bag.get(Stuff.FILLER);
            WayOut o = new WayOut(6);
            int took = 0;
            for (; took < 2000 && o.state() == WayOut.State.WORKING; took++) dry(w, o.tick(w), i);
            assertEquals(WayOut.State.DONE, o.state(), "run " + i + " " + o.why());
            v = Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false);
            assertEquals(65, v.start().y());
            StepOut out = new StepOut(v.start());
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) dry(w, out.tick(w), i);
            assertTrue(out.done(), "run " + i + ", at " + w.x + " " + w.y + " " + w.z);
        }
    }

    /** One of 112 stood on a beach like that. Gravel with nothing below would come down with it. */
    @Test void walksOutOnGravel() {
        for (Kind k : new Kind[]{Kind.GRAVEL, Kind.SAND}) {
            World w = land(1, c -> c.y() < 0 ? k : Kind.AIR);
            assertEquals(Arrival.How.GOOD, Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false).how());
            StepOut out = new StepOut(new Cell(4, 64, 1));
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) w.run(out.tick(w));
            assertTrue(out.done());
            World thin = land(1, c -> c.y() == -1 ? k : c.y() < 0 ? Kind.LAVA : Kind.AIR);
            assertTrue(Walk.exits(thin, Walk.feet(thin)).isEmpty());
            assertNotEquals(WayOut.State.DONE, run(thin).state());
        }
    }

    /** What it opened is in front of one half of the portal only. It has to get back in there, too. */
    @Test void backInFromEitherHalf() {
        for (int i = 0; i < RUNS; i++) for (int half = 0; half < 2; half++) {
            World w = land(i, c -> Kind.AIR);
            w.stand(0.5, 64, half + 0.5);
            WayOut o = new WayOut(6);
            for (int t = 0; t < 2000 && o.state() == WayOut.State.WORKING; t++) w.run(o.tick(w));
            assertEquals(WayOut.State.DONE, o.state(), o.why());
            StepOut out = new StepOut(Walk.exits(w, Walk.feet(w)).getFirst());
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) w.run(out.tick(w));
            assertTrue(out.done());
            Builder b = new Builder(w.frame, true, 6, 2);
            for (int t = 0; t < 640; t++) w.run(b.tick(w, true));
            assertEquals(Kind.PORTAL, w.at(Walk.feet(w)), "run " + i + ", half " + half + " " + b.why());
        }
    }

    private static void dry(World w, Act a, int run) {
        w.run(a);
        assertFalse(Walk.inTrouble(w), "run " + run + ", at " + w.x + " " + w.y + " " + w.z);
    }

    @Test void notIntoLavaOnBothSides() {
        assertEquals(WayOut.State.FAILED, run(portal(0, c -> c.y() < 0 ? Kind.LAVA : Kind.AIR)).state());
    }

    @Test void neverLetsLavaIn() {
        for (int i = 0; i < 40; i++) {
            World w = portal(i, c -> Math.abs(c.x()) > 1 ? Kind.LAVA : Kind.GROUND);
            WayOut o = run(w);
            assertEquals(WayOut.State.FAILED, o.state());
            assertEquals(Kind.GROUND, w.real(new Cell(1, 65, 0)));
        }
    }

    @Test void givesUpWhenNothingStaysInTheAir() {
        for (int i = 0; i < 40; i++) {
            World w = portal(i, c -> Kind.AIR);
            w.noAir = true;
            assertEquals(WayOut.State.FAILED, run(w).state());
        }
    }

    /** A swamp: mud on both sides. It walks out on that, and stands a bit lower there. */
    @Test void walksOutOnMud() {
        for (int i = 0; i < 40; i++) {
            World w = land(i, c -> c.y() < 0 ? Kind.LOW : Kind.AIR);
            assertEquals(Arrival.How.GOOD, Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false).how());
            StepOut out = new StepOut(new Cell(4, 64, 1));
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) w.run(out.tick(w));
            assertTrue(out.done(), "run " + i + ", at " + w.x + " " + w.y + " " + w.z);
            assertEquals(new Cell(4, 64, 1), Walk.feet(w));
            assertEquals(63.875, w.y, 1e-6);
            assertTrue(Walk.stands(w));
            assertTrue(w.frame.lit(w));
            assertEquals(w.frame, Frame.burning(w, Walk.at(w, w.x, w.y, w.z), 6), "it finds the portal again from there");
        }
    }

    /** A frozen sea. It slides there, and stops all the same. */
    @Test void walksOutOnIce() {
        for (int i = 0; i < 40; i++) {
            World w = land(i, c -> c.y() < 0 ? Kind.ICE : Kind.AIR);
            var v = Arrival.judge(w, Walk.feet(w), false, java.util.List.of(), c -> false);
            assertEquals(Arrival.How.GOOD, v.how(), v.why());
            Cell goal = new Cell(i % 2 == 0 ? 4 : -3, 64, i % 5 - 2);
            StepOut out = new StepOut(goal);
            int t = 0;
            for (; t < 600 && !out.done() && !out.failed(); t++) w.run(out.tick(w));
            assertTrue(out.done(), "run " + i + ", at " + w.x + " " + w.y + " " + w.z);
            for (int k = 0; k < 40; k++) w.run(Act.still(w));
            assertEquals(goal, Walk.feet(w), "it doesn't slide on");
        }
    }

    /** Full blocks and lower ones mixed, one up and down at a time. */
    @Test void walksOverMixedGround() {
        for (int i = 0; i < 10 * RUNS; i++) {
            Random r = new Random(i);
            java.util.Map<Cell, Kind> tops = new java.util.HashMap<>();
            java.util.Map<Cell, Integer> levels = new java.util.HashMap<>();
            for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
                Cell c = new Cell(x, 0, z);
                tops.put(c, r.nextBoolean() ? Kind.LOW : Kind.GROUND);
                levels.put(c, r.nextInt(5) == 0 ? 64 : 63);
            }
            Blocks b = new Blocks() {
                @Override public Kind at(int x, int y, int z) {
                    int level = levels.getOrDefault(new Cell(x, 0, z), 63);
                    return y > level ? Kind.AIR : y == level ? tops.getOrDefault(new Cell(x, 0, z), Kind.GROUND) : Kind.GROUND;
                }
                @Override public int top(int x, int z) { return levels.getOrDefault(new Cell(x, 0, z), 63) + 1; }
            };
            World w = new World(b, r);
            w.stand(0.5, 66, 0.5);
            for (int t = 0; t < 40; t++) w.run(Act.still(w));
            Cell to = new Cell(r.nextInt(-6, 7), 0, r.nextInt(-6, 7)), goal = to.up(levels.get(to) + 1);
            if (Walk.next(w, Walk.feet(w), goal) == null) continue;
            StepOut out = new StepOut(goal);
            for (int t = 0; t < 600 && !out.done() && !out.failed(); t++) w.run(out.tick(w));
            assertTrue(out.done(), "run " + i + " to " + goal + ", now at " + w.x + " " + w.y + " " + w.z);
        }
    }

    /** What lies there is dug away, also when it is what would be stood on. */
    @Test void digsScrapAway() {
        for (int i = 0; i < RUNS; i++) {
            opens(portal(i, c -> c.y() < 0 ? Kind.GROUND : Kind.SCRAP));
            opens(portal(i, c -> c.y() == -1 ? Kind.SCRAP : c.y() < -1 ? Kind.GROUND : Kind.AIR));
        }
    }

    /** Somebody's chest or a door stays. */
    @Test void leavesOtherThingsAlone() {
        World w = portal(0, c -> c.y() < 0 ? Kind.GROUND : Kind.PART);
        assertEquals(WayOut.State.FAILED, run(w).state());
        assertEquals(Kind.PART, w.real(new Cell(1, 64, 0)));
    }

    /** It comes back to a portal the server made, some blocks away. A ghast may have put it out, or half of it is gone. */
    @Test void findsThePortalAgain() {
        World w = land(1, c -> c.y() < 0 ? Kind.GROUND : Kind.AIR);
        Cell feet = new Cell(7, 64, 3);
        assertEquals(w.frame, Frame.there(w, feet, 9));
        for (int[] i : Frame.INSIDE) w.seen.put(w.frame.cell(i), Kind.AIR);
        assertEquals(w.frame, Frame.there(w, feet, 9), "it only has to be lit");
        assertNull(Builder.missing(w, w.frame));
        w.seen.put(w.frame.cell(3, 2), Kind.AIR);
        assertNull(Frame.there(w, feet, 9), "it builds another one");
        World shut = land(1, c -> c.y() < 0 ? Kind.GROUND : Math.abs(c.x()) == 2 ? Kind.GROUND : Kind.AIR);
        assertNull(Frame.there(shut, feet, 9), "behind a wall");
    }
}
