package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** Out of made-up caves under a sea. The {@link World} lets the water in, and whoever runs out of breath there fails the test. */
class SeaUpTest {
    private static final int RUNS = 300 * Integer.getInteger("many", 1), WIDE = 40, TOP = 63;

    /** Rock below water, with a cave, and lava, water, gravel and other caves in between. */
    private static final class Sea implements Blocks {
        final Map<Cell, Kind> other = new HashMap<>();
        final int cave, bed;
        final int loose;
        final double a, b;

        Sea(Random r) {
            bed = r.nextInt(33, 59);
            cave = r.nextInt(-40, bed - 12);
            loose = r.nextInt(5);
            a = r.nextDouble(6);
            b = r.nextDouble(6);
            for (int i = r.nextInt(40); i > 0; i--) blob(r, Kind.LAVA, 1 + r.nextInt(2));
            for (int i = r.nextInt(40); i > 0; i--) blob(r, Kind.WATER, 1 + r.nextInt(3));
            for (int i = r.nextInt(60); i > 0; i--) blob(r, Kind.GRAVEL, 1 + r.nextInt(3));
            for (int i = r.nextInt(20); i > 0; i--) blob(r, Kind.AIR, 1 + r.nextInt(3));
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = -1; y < 4; y++) other.put(new Cell(x, cave + y, z), y < 0 ? Kind.GROUND : Kind.AIR);
        }

        private void blob(Random r, Kind k, int size) {
            int bx = r.nextInt(-18, 19), bz = r.nextInt(-18, 19), by = r.nextInt(cave - 3, bed - 4);
            for (int x = -size; x <= size; x++) for (int y = -size; y <= size; y++) for (int z = -size; z <= size; z++)
                if (x * x + y * y + z * z <= size * size && by + y < bed - 5) other.put(new Cell(bx + x, by + y, bz + z), k);
        }

        int bed(int x, int z) { return Math.min(TOP - 1, bed + (int) Math.round(1.5 * Math.sin(x / 6.0 + a) + 1.5 * Math.cos(z / 5.0 + b))); }

        @Override public Kind at(int x, int y, int z) {
            if (Math.abs(x) > WIDE || Math.abs(z) > WIDE) return Kind.UNKNOWN;
            Kind k = other.get(new Cell(x, y, z));
            if (k != null) return k;
            int bed = bed(x, z);
            return y >= TOP ? Kind.AIR : y >= bed ? Kind.WATER : y >= bed - loose ? Kind.GRAVEL : Kind.GROUND;
        }
        @Override public int top(int x, int z) { return Math.abs(x) > WIDE || Math.abs(z) > WIDE ? Integer.MIN_VALUE : TOP; }
    }

    @Test void upThroughTheSea() {
        Map<String, Integer> why = new TreeMap<>();
        int up = 0, down = 0, least = 300, logins = 0;
        long ticks = 0;
        for (int run = 0; run < RUNS; run++) {
            Random r = new Random(run);
            Sea sea = new Sea(r);
            World w = new World(sea, r);
            w.falls = w.sea = true;
            w.bag.put(Stuff.FILLER, r.nextInt(3) == 0 ? 0 : 10);
            w.bag.put(Stuff.OBSIDIAN, 34);
            w.delay = r.nextInt(5);
            w.skips = run % 2 == 0;
            w.refuse = run % 5 == 0 ? 0.03 : 0;
            w.stand(0.5, sea.cave, 0.5);
            for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
            Cell door = new Cell(0, sea.cave, 0);
            SeaUp s = new SeaUp(door, c -> true, 6);
            boolean foe = run % 6 == 1, dark = run % 6 == 2, cuts = run % 6 == 3;
            int t = 0, wet = 0, nights = 0;
            for (; t < 30_000 && s.state() == SeaUp.State.WORKING; t++) {
                // A login in the water, too, but no more than three on one way up: that takes half a minute.
                boolean swims = s.doing().startsWith("Swimming");
                if (cuts && (!swims || wet < 3) && r.nextInt(swims ? 60 : 600) == 0) {
                    if (swims) wet++;
                    w.cut(false);
                    s = new SeaUp(door, c -> true, 6);
                    // It can't move right after the login.
                    for (int i = 0; i < 50; i++) s.tick(w, true, new SeaUp.Now(w.breath, true, true, false, false, SeaUp.Hearts.NONE));
                    logins++;
                }
                // It logs out until it is day, closed in on all sides and above.
                if (s.dark()) {
                    Cell feet = Walk.feet(w);
                    for (Side side : Side.FLAT) assertTrue(w.at(feet.to(side)).full() && w.at(feet.to(side).up(1)).full(), "open to the " + side + around(w));
                    assertTrue(w.at(feet.up(2)).full(), around(w));
                    w.cut(false);
                    s = new SeaUp(door, c -> true, 6);
                    dark = false;
                    nights++;
                }
                String at = "run " + run + ", floor at " + sea.bed + ", tick " + t + " at " + w.x + " " + w.y + " " + w.z + ", " + s.doing();
                try {
                    w.run(s.tick(w, true, new SeaUp.Now(w.breath, !dark, true, foe && t > 200 && w.y > sea.bed - 2, false, SeaUp.Hearts.NONE)));
                } catch (RuntimeException e) {
                    throw new AssertionError(at + around(w), e);
                }
            }
            String at = "run " + run + ", floor at " + sea.bed + " with " + sea.loose + " loose, from " + sea.cave + ", " + t + " ticks, at " + w.x + " " + w.y + " " + w.z + ", " + s.doing() + ": " + s.why() + around(w);
            assertNotEquals(SeaUp.State.WORKING, s.state(), at);
            assertTrue(w.worstFall < 3, at);
            assertTrue(!(run % 6 == 2) || nights == 1 || s.state() == SeaUp.State.FAILED, at);
            least = Math.min(least, w.least);
            if (s.state() == SeaUp.State.DONE) {
                up++;
                ticks += t;
                assertEquals(TOP, w.y, 0.01, at);
            } else {
                down++;
                why.merge((cuts ? "after a login: " : "") + s.why(), 1, Integer::sum);
                // The way back into the portal is there.
                if (!cuts) assertEquals(door, Walk.feet(w), at);
            }
        }
        System.out.println("sea: " + up + " up, " + down + " back, " + ticks / 20 / Math.max(1, up) + " seconds each, least breath " + least + ", logins " + logins);
        why.forEach((k, v) -> System.out.println("sea:    " + v + " x " + k));
        assertTrue(up > RUNS / 3);
    }

    /** A flat sea over a cave, without anything in between. It is in the water when this returns. */
    private static SeaUp swimming(World w) {
        w.falls = w.sea = true;
        w.bag.put(Stuff.FILLER, 10);
        w.stand(0.5, 30, 0.5);
        for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
        SeaUp s = new SeaUp(new Cell(0, 30, 0), c -> true, 6);
        for (int t = 0; t < 6000 && !(s.doing().startsWith("Swimming") && w.y > 50); t++) w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, false, false, SeaUp.Hearts.NONE)));
        assertTrue(s.doing().startsWith("Swimming"), s.doing() + around(w));
        return s;
    }

    private static Blocks flat() {
        return new Blocks() {
            @Override public Kind at(int x, int y, int z) {
                if (Math.abs(x) > WIDE || Math.abs(z) > WIDE) return Kind.UNKNOWN;
                return y >= TOP ? Kind.AIR : y >= 45 ? Kind.WATER : y >= 30 && y < 33 && Math.abs(x) < 3 && Math.abs(z) < 3 ? Kind.AIR : Kind.GROUND;
            }
            @Override public int top(int x, int z) { return Math.abs(x) > WIDE || Math.abs(z) > WIDE ? Integer.MIN_VALUE : TOP; }
        };
    }

    private static void goOn(World w, SeaUp s) {
        for (int t = 0; t < 6000 && s.state() == SeaUp.State.WORKING; t++) w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, false, false, SeaUp.Hearts.NONE)));
    }

    /** Kelp looks like water, and the server doesn't take a block there. A boat can be seen. Then it is the next side. */
    @Test void putsTheBlockWhereNothingIsInTheWay() {
        for (int free = 0; free < 4; free++) for (boolean boat : new boolean[] {false, true}) {
            World w = new World(flat(), new Random(1));
            SeaUp s = swimming(w);
            Cell column = Walk.at(w, w.x, w.y, w.z), only = new Cell(column.x(), TOP - 1, column.z()).to(Side.FLAT[free]);
            if (boat) w.taken = c -> !c.equals(only);
            else w.kelp = c -> !c.equals(only);
            goOn(w, s);
            assertEquals(SeaUp.State.DONE, s.state(), s.why() + around(w));
            assertEquals(only.up(1), Walk.feet(w), around(w));
        }
    }

    /** Ice closes the water above it. It goes back to the last step, shuts the sea out and tries beside that. With ice everywhere it is back beside the portal at the end. */
    @Test void goesBackBelowIce() {
        for (int wide : new int[] {1, 24}) {
            World w = new World(flat(), new Random(1));
            SeaUp s = swimming(w);
            Cell c = Walk.at(w, w.x, w.y, w.z);
            for (int dx = -wide; dx <= wide; dx++) for (int dz = -wide; dz <= wide; dz++) w.set(new Cell(c.x() + dx, TOP - 1, c.z() + dz), Kind.ICE);
            goOn(w, s);
            assertEquals(wide == 1 ? SeaUp.State.DONE : SeaUp.State.FAILED, s.state(), s.doing() + around(w));
            if (wide > 1) assertEquals(new Cell(0, 30, 0), Walk.feet(w), s.why() + around(w));
            assertTrue(w.least > 60, "breath " + w.least);
        }
    }

    /** A drowned that never goes away. With the hearts of an apple it goes past, and without them it doesn't. */
    @Test void swimsPastADrownedWithExtraHearts() {
        for (SeaUp.Hearts eaten : List.of(SeaUp.Hearts.HAS, SeaUp.Hearts.NONE)) {
            World w = new World(flat(), new Random(1));
            SeaUp s = swimming(w);
            boolean turned = false;
            for (int t = 0; t < 1000 && s.state() == SeaUp.State.WORKING; t++) {
                w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, true, false, eaten)));
                turned |= s.doing().startsWith("Below");
            }
            assertEquals(eaten == SeaUp.Hearts.HAS, s.state() == SeaUp.State.DONE, eaten + " " + s.why() + around(w));
            assertEquals(eaten != SeaUp.Hearts.HAS, turned, eaten + " " + s.doing());
        }
    }

    /** The apple is eaten while the sea is still shut out, and then it goes past a drowned that stays. */
    @Test void eatsBeforeItOpensTheSea() {
        World w = new World(flat(), new Random(1));
        w.falls = w.sea = true;
        w.bag.put(Stuff.FILLER, 10);
        w.stand(0.5, 30, 0.5);
        for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
        SeaUp s = new SeaUp(new Cell(0, 30, 0), c -> true, 6);
        boolean ate = false;
        for (int t = 0; t < 30_000 && s.state() == SeaUp.State.WORKING; t++) {
            if (s.opens() && !ate) {
                ate = true;
                assertFalse(SeaUp.swims(w, Cell.at(w.x, w.y, w.z)), "already in the water");
            }
            w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, true, false, ate ? SeaUp.Hearts.HAS : SeaUp.Hearts.CAN)));
        }
        assertTrue(ate);
        assertEquals(SeaUp.State.DONE, s.state(), s.why() + around(w));
    }

    /** Something swims there while it is in the water, and is gone later. It waits in the closed step instead of going all the way back. */
    @Test void triesAgainWhenItIsGone() {
        World w = new World(flat(), new Random(1));
        SeaUp s = swimming(w);
        for (int t = 0; t < 8000 && s.state() == SeaUp.State.WORKING; t++) {
            w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, t > 20 && t < 1500, false, SeaUp.Hearts.NONE)));
            if (t > 200 && t < 1400) assertTrue(w.at(Cell.at(w.x, w.eye(), w.z)) != Kind.WATER, s.doing() + around(w));
        }
        assertEquals(SeaUp.State.DONE, s.state(), s.why() + around(w));
    }

    /** The way back down isn't only steps down: a cave can go up again in between. */
    @Test void goesBackOverAHump() {
        Blocks b = new Blocks() {
            @Override public Kind at(int x, int y, int z) {
                if (Math.abs(x) > WIDE || Math.abs(z) > WIDE) return Kind.UNKNOWN;
                boolean hump = x == -4 || x == -5;
                if (z == 0 && x <= 0 && x >= -9 && y >= (hump ? 31 : 30) && y < 32 + (x <= -3 && x >= -6 ? 1 : 0)) return Kind.AIR;
                return y >= TOP ? Kind.AIR : y >= 33 && x > -2 ? Kind.WATER : Kind.GROUND;
            }
            @Override public int top(int x, int z) { return Math.abs(x) > WIDE || Math.abs(z) > WIDE ? Integer.MIN_VALUE : TOP; }
        };
        // From a place against the step, too. There is no run-up from there.
        for (double x = -2.5; x >= -2.7; x -= 0.04) {
            World w = new World(b, new Random(1));
            w.falls = w.sea = true;
            w.bag.put(Stuff.FILLER, 10);
            w.stand(0.5, 30, 0.5);
            for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
            Cell door = new Cell(-9, 30, 0);
            SeaUp s = new SeaUp(door, c -> true, 6);
            boolean moved = false;
            for (int t = 0; t < 5000 && s.state() == SeaUp.State.WORKING; t++) {
                w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, true, false, SeaUp.Hearts.NONE)));
                if (moved || w.x > -2) continue;
                moved = true;
                w.stand(x, 30, 0.5);
            }
            assertEquals(SeaUp.State.FAILED, s.state(), s.doing());
            assertEquals(door, Walk.feet(w), s.why() + around(w));
        }
    }

    /** Hurt somewhere in the water it goes to whatever air is nearer. After a login it doesn't know the way down, so it looks for it. */
    /** More sand came down than the hole has room for, the water came in over it, and then it was disconnected. */
    @Test void goesOnFromAStepFullOfWater() {
        Blocks b = new Blocks() {
            @Override public Kind at(int x, int y, int z) {
                if (Math.abs(x) > WIDE || Math.abs(z) > WIDE) return Kind.UNKNOWN;
                if (x == 0 && z == 0 && (y == 43 || y == 44)) return Kind.WATER;
                if (x == 0 && z == 1) return y >= TOP ? Kind.AIR : y >= 44 ? Kind.WATER : y >= 40 ? Kind.GRAVEL : Kind.GROUND;
                return y >= TOP ? Kind.AIR : y >= 46 ? Kind.WATER : Kind.GROUND;
            }
            @Override public int top(int x, int z) { return Math.abs(x) > WIDE || Math.abs(z) > WIDE ? Integer.MIN_VALUE : TOP; }
        };
        World w = new World(b, new Random(1));
        w.falls = w.sea = true;
        w.bag.put(Stuff.FILLER, 10);
        w.stand(0.5, 43, 0.5);
        SeaUp s = new SeaUp(new Cell(0, 30, 0), c -> true, 6);
        for (int t = 0; t < 2000 && s.state() == SeaUp.State.WORKING; t++) w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, false, false, SeaUp.Hearts.NONE)));
        assertEquals(SeaUp.State.DONE, s.state(), s.doing() + ": " + s.why() + ", at " + w.x + " " + w.y + " " + w.z + around(w));
    }

    @Test void fleesToTheNearestAir() {
        int up = 0, down = 0;
        for (int run = 0; run < RUNS; run++) {
            Random r = new Random(run);
            Sea sea = new Sea(r);
            World w = new World(sea, r);
            w.falls = w.sea = true;
            w.bag.put(Stuff.FILLER, 10);
            w.bag.put(Stuff.OBSIDIAN, 34);
            w.stand(0.5, sea.cave, 0.5);
            for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
            Cell door = new Cell(0, sea.cave, 0);
            SeaUp s = new SeaUp(door, c -> true, 6);
            double hurtAt = sea.bed + r.nextDouble(TOP - 1 - sea.bed);
            for (int t = 0; t < 30_000 && s.state() == SeaUp.State.WORKING && !(s.doing().startsWith("Swimming") && w.y > hurtAt); t++) w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, true, false, false, SeaUp.Hearts.NONE)));
            if (!s.doing().startsWith("Swimming")) continue;
            if (run % 2 == 0) {
                w.cut(false);
                s = new SeaUp(door, c -> true, 6);
            }
            double from = w.y;
            int t = 0;
            while (w.at(Cell.at(w.x, w.eye(), w.z)) == Kind.WATER && t++ < 400) try {
                w.run(s.tick(w, true, new SeaUp.Now(w.breath, true, false, true, true, SeaUp.Hearts.NONE)));
            } catch (RuntimeException e) {
                throw new AssertionError("run " + run + ", floor at " + sea.bed + ", from " + from + " to " + w.x + " " + w.y + " " + w.z + " in " + t + ", " + s.doing() + around(w), e);
            }
            String at = "run " + run + ", floor at " + sea.bed + ", from " + from + " to " + w.y + " in " + t;
            assertTrue(t < 200, at);
            if (w.y > from) up++;
            else down++;
        }
        System.out.println("sea: fled up " + up + ", down " + down);
        assertTrue(up > 20 && down > 20);
    }

    /** What is around it, for finding out what went wrong. */
    private static String around(World w) {
        StringBuilder s = new StringBuilder();
        Cell c = Cell.at(w.x, w.y, w.z);
        for (int dy = 4; dy >= -2; dy--) {
            s.append("\n  ").append(c.y() + dy).append(": ");
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) s.append(w.at(c.add(dx, dy, dz)).name(), 0, 2).append(' ');
                s.append(" | ");
            }
        }
        return s.toString();
    }
}
