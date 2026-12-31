package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class BuilderTest {
    private static final int RUNS = 2000 * Integer.getInteger("many", 1);

    private static final int[] QUICK = {2, 1, 2, 3, 0};

    private static final class Result {
        int ticks, cuts;
        Builder.State state;
        String why;
    }

    private World world(long seed) {
        Random r = new Random(seed);
        Flat f = new Flat();
        World w = new World(f, r);
        w.quick = QUICK[(int) (seed / 4 % QUICK.length)];
        w.noAir = seed % 40 >= 32;
        // Bumps and plants around, so that not every place fits.
        for (int i = 0; i < r.nextInt(12); i++) f.set(r.nextInt(-7, 8), 64, r.nextInt(-7, 8), r.nextInt(4) == 0 ? Kind.GROUND : Kind.PLANT);
        w.stand(r.nextDouble(-2, 2), 65, r.nextDouble(-2, 2));
        w.yaw = r.nextInt(-3, 4) * 360;
        for (int i = 0; i < 20; i++) w.run(Act.look(0, 0));
        return w;
    }

    private Result build(World w, boolean inside, double cut, int longest) {
        Result res = new Result();
        w.frame = Frame.near(w, Walk.feet(w), 4);
        if (w.frame == null) return null;
        Builder b = new Builder(w.frame, inside, 6, w.quick);
        for (; res.ticks < longest && b.state() == Builder.State.WORKING; res.ticks++) {
            if (w.random.nextInt(600) == 0) w.save();
            if (cut > 0 && w.random.nextDouble() < cut) {
                w.cut(w.random.nextInt(3) == 0);
                b = new Builder(w.frame, inside, 6, w.quick);
                res.cuts++;
            }
            w.run(b.tick(w, w.alive()));
        }
        res.state = b.state();
        res.why = b.why();
        return res;
    }

    private static String map(World w) {
        StringBuilder s = new StringBuilder();
        for (int r = 4; r >= -1; r--) {
            s.append('\n');
            for (int c = -1; c < 5; c++) s.append(w.real(w.frame.cell(c, r)).name(), 0, 2).append(' ');
        }
        return s.toString();
    }

    private void check(World w, String at) {
        assertEquals(30, w.bag.get(Stuff.OBSIDIAN) + w.count(Kind.OBSIDIAN), at);
        assertTrue(w.worstFall < 3, at + " fell " + w.worstFall);
    }

    /** From the very middle of that block it sees the ground past the corner of the first obsidian, and from a hair beside it no more. */
    @Test void aimsFromWhereItStands() {
        World w = new World(new Flat(), new Random(5));
        w.real.put(new Cell(0, 64, 0), Kind.OBSIDIAN);
        w.seen.put(new Cell(0, 64, 0), Kind.OBSIDIAN);
        w.stand(1.5072, 64, 1.4953);
        w.frame = new Frame(new Cell(-2, 64, 0), true);
        Builder b = new Builder(w.frame, true, 6, 0);
        for (int i = 0; i < 5000 && b.state() == Builder.State.WORKING; i++) w.run(b.tick(w, w.alive()));
        assertEquals(Builder.State.DONE, b.state(), b.why());
    }

    /** A hit can throw it onto the side or the top of the frame. That is too high for walking down, and it gave up there. */
    @Test void getsDownFromTheFrame() {
        for (int seed = 0; seed < RUNS / 4; seed++) {
            Random r = new Random(seed);
            World w = new World(new Flat(), r);
            w.stand(0.5, 64, 0.5);
            int quick = seed % 3;
            w.frame = Frame.near(w, Walk.feet(w), 4);
            Builder b = new Builder(w.frame, seed % 2 == 0, 6, quick);
            int at = quick > 0 ? r.nextInt(8, 40) : r.nextInt(60, 260);
            for (int i = 0; i < 6000 && b.state() == Builder.State.WORKING; i++) {
                if (i == at) {
                    Cell top = w.frame.cell(r.nextInt(Frame.WIDE), Frame.HIGH);
                    while (top.y() > 64 && !w.real(top.up(-1)).full()) top = top.up(-1);
                    if (w.real(top) == Kind.AIR) w.stand(top.middleX(), top.y(), top.middleZ());
                    b = new Builder(w.frame, seed % 2 == 0, 6, quick);
                }
                w.run(b.tick(w, w.alive()));
            }
            assertEquals(Builder.State.DONE, b.state(), "seed " + seed + ": " + b.why() + map(w));
        }
    }

    /** With the fast frame it stands in there when they come, and the last job kept it from eating. */
    @Test void canEatWhenItIsFinished() {
        World w = new World(new Flat(), new Random(1));
        w.stand(0.5, 64, 0.5);
        w.frame = Frame.near(w, Walk.feet(w), 4);
        Builder b = new Builder(w.frame, true, 6, 2);
        for (int i = 0; i < 1000 && b.state() == Builder.State.WORKING; i++) w.run(b.tick(w, w.alive()));
        assertEquals(Builder.State.DONE, b.state());
        assertTrue(b.calm());
    }

    private static boolean inTheWay(Frame f, int x, int z) {
        for (int c = 0; c < Frame.WIDE; c++) if (f.cell(c, 0).distance(new Cell(x, 64, z)) < 1.5) return true;
        return false;
    }

    /** What it could only just reach from the middle, it never got to click from beside that. */
    @Test void reachesEverythingFromBesideTheMiddle() {
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) for (double off : new double[]{-0.094, 0.094}) for (int quick = 0; quick < 3; quick += 2) {
            World w = new World(new Flat(), new Random(1));
            w.frame = Frame.near(w, new Cell(0, 64, 0), 4);
            if (inTheWay(w.frame, x, z)) continue;
            w.set(w.frame.cell(2, 0), Kind.OBSIDIAN);
            w.stand(x + 0.5 + off, 64, z + 0.5);
            Builder b = new Builder(w.frame, false, 6, quick);
            for (int i = 0; i < 6000 && b.state() == Builder.State.WORKING; i++) w.run(b.tick(w, w.alive()));
            assertEquals(Builder.State.DONE, b.state(), x + " " + z + " " + off + ": " + b.why() + map(w));
        }
    }

    /** Between those two limits it said that the rest can't be reached. */
    @Test void comesBackToEveryFrameThatItKeeps() {
        for (int x = -18; x <= 18; x++) for (int z = -18; z <= 18; z++) for (int quick = 0; quick < 3; quick += 2) {
            World w = new World(new Flat(), new Random(1));
            w.frame = Frame.near(w, new Cell(0, 64, 0), 4);
            w.set(w.frame.cell(1, 0), Kind.OBSIDIAN);
            w.stand(x + 0.5, 64, z + 0.5);
            for (int i = 0; i < 40; i++) w.run(Act.look(0, 0));
            if (inTheWay(w.frame, x, z) || w.frame.left(w, Walk.feet(w))) continue;
            Builder b = new Builder(w.frame, false, 6, quick);
            for (int i = 0; i < 6000 && b.state() == Builder.State.WORKING; i++) w.run(b.tick(w, w.alive()));
            assertEquals(Builder.State.DONE, b.state(), x + " " + z + ": " + b.why());
        }
    }

    @Test void buildsOneWithoutTrouble() {
        for (boolean inside : new boolean[]{false, true}) {
            Flat f = new Flat();
            World w = new World(f, new Random(5));
            w.stand(0.5, 64, 0.5);
            Result r = build(w, inside, 0, 5000);
            assertEquals(Builder.State.DONE, r.state, r.why);
            assertTrue(w.frame.lit(w));
            assertEquals(20, w.has(Stuff.OBSIDIAN));
            assertEquals(28, w.bag.get(Stuff.FILLER));
            assertEquals(15, w.clicks);
            assertEquals(!inside, w.frame.off(Walk.feet(w)) != 0);
            System.out.println("portal, inside " + inside + ": " + r.ticks + " ticks");
        }
    }

    /** From one place in front of it, three of ten into the air, and not one block more than needed. */
    @Test void buildsItAllFromOnePlace() {
        for (int quick = 1; quick <= 4; quick++) for (int delay = 0; delay <= 4; delay += 2) for (boolean inside : new boolean[]{false, true}) {
            World w = new World(new Flat(), new Random(5));
            w.quick = quick;
            w.delay = delay;
            w.stand(0.5, 64, 0.5);
            Result r = build(w, inside, 0, 5000);
            assertEquals(Builder.State.DONE, r.state, r.why);
            assertTrue(w.frame.lit(w));
            assertEquals(20, w.bag.get(Stuff.OBSIDIAN));
            assertEquals(32, w.bag.get(Stuff.FILLER));
            assertEquals(11, w.clicks);
            assertEquals(3, w.inAir);
            assertEquals(0, w.dug);
            assertEquals(!inside, w.frame.off(Walk.feet(w)) != 0);
            assertTrue(r.ticks < 120, "took " + r.ticks);
            System.out.println("all from one place, " + quick + " ticks each, answers after up to " + 2 * delay + ", inside " + inside + ": " + r.ticks + " ticks");
        }
    }

    /** Digging needs a long look, so it waits until no enderman's eyes are behind the block. */
    @Test void doesNotDigWhileThatIsIntoTheEyesOfAnEnderman() {
        Flat f = new Flat();
        World w = new World(f, new Random(5));
        w.stand(0.5, 64, 0.5);
        w.frame = Frame.near(w, Walk.feet(w), 4);
        w.set(w.frame.cell(1, 1), Kind.GROUND);
        w.eyes = 90;
        Builder b = new Builder(w.frame, false, 6, 0);
        for (int i = 0; i < 5000 && b.state() == Builder.State.WORKING; i++) {
            assertTrue(w.tick >= 250 || w.real(w.frame.cell(1, 1)) == Kind.GROUND, "dug at " + w.tick);
            w.run(b.tick(w, w.alive()));
        }
        assertEquals(Builder.State.DONE, b.state(), b.why());
        assertNotEquals(Kind.GROUND, w.real(w.frame.cell(1, 1)));
    }

    /** A calm enderman once stood where the next block had to go, and it gave the whole portal up. */
    @Test void waitsUntilWhoeverStandsInTheFrameWalksOn() {
        for (int quick = 0; quick <= 1; quick++) {
            World w = new World(new Flat(), new Random(5));
            w.quick = quick;
            w.delay = 2;
            w.stand(0.5, 64, 0.5);
            w.taken = c -> w.tick < 250 && w.frame != null && (c.equals(w.frame.cell(3, 1)) || c.equals(w.frame.cell(3, 2)));
            Result r = build(w, false, 0, 5000);
            assertEquals(Builder.State.DONE, r.state, r.why);
            assertTrue(w.frame.lit(w));
        }
    }

    /** Where nothing may be put into the air it soon goes back to corners and steps. */
    @Test void goesTheOldWayWithoutAir() {
        for (int i = 0; i < 200; i++) {
            World w = new World(new Flat(), new Random(i));
            w.quick = 2;
            w.noAir = true;
            w.delay = i % 5;
            w.stand(0.5, 64, 0.5);
            Result r = build(w, i % 2 == 0, 0, 5000);
            assertEquals(Builder.State.DONE, r.state, r.why);
            assertTrue(w.inAir <= 2, "tried " + w.inAir + " in the air");
            assertEquals(20, w.bag.get(Stuff.OBSIDIAN));
        }
    }

    /** The old way finishes whatever is there of the ten when it takes over. */
    @Test void finishesAnyBeginning() {
        for (int have = 0; have < 1024; have++) for (int way = 0; way < 4; way++) {
            World w = new World(new Flat(), new Random(have));
            w.quick = way > 1 ? 2 : 0;
            w.stand(0.5, 64, 0.5);
            w.frame = Frame.near(w, Walk.feet(w), 4);
            for (int k = 0; k < 10; k++) if ((have >> k & 1) != 0) {
                w.real.put(w.frame.cell(Frame.OBSIDIAN[k]), Kind.OBSIDIAN);
                w.seen.put(w.frame.cell(Frame.OBSIDIAN[k]), Kind.OBSIDIAN);
            }
            Builder b = new Builder(w.frame, way % 2 == 0, 6, w.quick);
            for (int t = 0; t < 4000 && b.state() == Builder.State.WORKING; t++) w.run(b.tick(w, true));
            assertEquals(Builder.State.DONE, b.state(), "with " + Integer.toBinaryString(have) + " way " + way + ": " + b.why() + map(w));
        }
    }

    @Test void goesOnAfterEverythingThatGoesWrong() {
        int built = 0, gaveUp = 0, noPlace = 0, cuts = 0;
        long ticks = 0;
        for (int i = 0; i < RUNS; i++) {
            World w = world(i);
            w.delay = i % 4 == 0 ? 0 : w.random.nextInt(1, 41);
            w.refuse = i % 3 == 0 ? 0.1 : 0;
            w.silent = i % 5 == 0 ? 0.002 : 0;
            Result r;
            try {
                r = build(w, i % 2 == 0, i % 4 == 1 ? 0 : 0.004, 40_000);
            } catch (RuntimeException e) {
                throw new AssertionError("run " + i + " " + w.frame + " at " + w.x + " " + w.y + " " + w.z, e);
            }
            if (r == null) {
                noPlace++;
                continue;
            }
            check(w, "run " + i);
            cuts += r.cuts;
            ticks += r.ticks;
            if (r.state == Builder.State.DONE) built++;
            else {
                gaveUp++;
                String text = "run " + i + ": " + r.state + " " + r.why + " after " + r.ticks + ", " + w.frame.done(w) + " blocks, at " + (w.x - w.frame.start().x()) + " " + w.y + " " + (w.z - w.frame.start().z()) + " along x " + w.frame.alongX() + map(w);
                if (gaveUp < 12) System.out.println(text);
                if (w.refuse == 0) fail(text);
            }
        }
        System.out.printf("portals: %d built, %d gave up, %d without a place, %d cuts, %d ticks each%n", built, gaveUp, noPlace, cuts, ticks / Math.max(1, built + gaveUp));
        assertTrue(built > (built + gaveUp) * 0.97);
    }

    /** With nothing but obsidian it builds as well, and leaves enough for the next one. */
    @Test void obsidianForEverything() {
        int built = 0, tried = 0, least = 99;
        for (int i = 0; i < RUNS / 4; i++) {
            World w = world(i);
            w.bag.put(Stuff.FILLER, 0);
            w.bag.put(Stuff.OBSIDIAN, i % 2 == 0 ? 64 : 24);
            w.later = 1;
            w.delay = i % 4 == 0 ? 0 : w.random.nextInt(1, 41);
            Result r = build(w, i % 2 == 0, i % 4 == 1 ? 0 : 0.004, 60_000);
            if (r == null) continue;
            tried++;
            if (r.state == Builder.State.DONE) built++;
            else System.out.println("run " + i + " " + r.why + " after " + r.cuts + " cuts, " + w.bag + map(w));
            if (i % 2 == 0) least = Math.min(least, w.bag.get(Stuff.OBSIDIAN));
            assertTrue(w.bag.get(Stuff.OBSIDIAN) >= 10, "kept for the way out, " + w.bag);
        }
        System.out.printf("only obsidian: %d of %d built, at least %d of 64 left%n", built, tried, least);
        assertEquals(tried, built);
    }

    @Test void getsOutOfFire() {
        for (int side = 0; side < 8; side++) {
            Flat f = new Flat();
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) f.set(dx, 64, dz, Kind.FIRE);
            f.set(2, 64, 0, Kind.LAVA);
            World w = new World(f, new Random(side));
            w.stand(w.random.nextDouble(), 64, w.random.nextDouble());
            int t = 0;
            for (; Walk.inTrouble(w); t++) {
                assertTrue(t < 40, "still in it");
                Act a = Walk.out(w);
                assertNotNull(a);
                w.run(a);
                assertNotEquals(Kind.LAVA, f.at(Walk.feet(w)), "not into the lava");
            }
        }
        Flat all = new Flat();
        for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++) all.set(dx, 64, dz, Kind.LAVA);
        World w = new World(all, new Random(1));
        w.stand(0.5, 64, 0.5);
        assertNull(Walk.out(w));
    }

    /** One run is cut at every single tick in turn. */
    @Test void goesOnAfterACutAtAnyTick() {
        for (int at = 0; at < 700; at++) for (int way = 0; way < 8; way++) {
            if (way > 3 && at > 250) continue;
            World w = new World(new Flat(), new Random(at * 4L + way));
            w.quick = way > 3 ? 2 : 0;
            w.stand(0.5, 64, 0.5);
            w.delay = 4;
            w.frame = Frame.near(w, Walk.feet(w), 4);
            boolean inside = way % 2 == 0;
            Builder b = new Builder(w.frame, inside, 6, w.quick);
            for (int t = 0; b.state() == Builder.State.WORKING; t++) {
                assertTrue(t < 5000, "cut at " + at);
                if (t == Math.max(0, at - 60)) w.save();
                if (t == at) {
                    w.cut(way % 4 > 1);
                    b = new Builder(w.frame, inside, 6, w.quick);
                }
                w.run(b.tick(w, true));
            }
            assertEquals(Builder.State.DONE, b.state(), "cut at " + at + ": " + b.why());
            check(w, "cut at " + at);
        }
    }
}
