package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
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
        int up = 0, down = 0, least = 300;
        long ticks = 0;
        for (int run = 0; run < RUNS; run++) {
            Random r = new Random(run);
            Sea sea = new Sea(r);
            World w = new World(sea, r);
            w.falls = w.sea = true;
            w.bag.put(Stuff.FILLER, r.nextInt(3) == 0 ? 0 : 10);
            w.bag.put(Stuff.OBSIDIAN, 34);
            w.delay = r.nextInt(5);
            w.refuse = run % 5 == 0 ? 0.03 : 0;
            w.stand(0.5, sea.cave, 0.5);
            for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
            Cell door = new Cell(0, sea.cave, 0);
            SeaUp s = new SeaUp(door, c -> true, 6);
            boolean foe = run % 6 == 1, dark = run % 6 == 2, cuts = run % 6 == 3;
            int t = 0;
            for (; t < 30_000 && s.state() == SeaUp.State.WORKING; t++) {
                // A login in the water, too.
                if (cuts && r.nextInt(s.doing().startsWith("Swimming") ? 60 : 600) == 0) {
                    w.cut(false);
                    s = new SeaUp(door, c -> true, 6);
                }
                String at = "run " + run + ", floor at " + sea.bed + ", tick " + t + " at " + w.x + " " + w.y + " " + w.z + ", " + s.doing();
                try {
                    w.run(s.tick(w, true, new SeaUp.Now(w.breath, !dark, true, foe && t > 200 && w.y > sea.bed - 2, false)));
                } catch (RuntimeException e) {
                    throw new AssertionError(at + around(w), e);
                }
            }
            String at = "run " + run + ", floor at " + sea.bed + " with " + sea.loose + " loose, from " + sea.cave + ", " + t + " ticks, at " + w.x + " " + w.y + " " + w.z + ", " + s.doing() + ": " + s.why() + around(w);
            assertNotEquals(SeaUp.State.WORKING, s.state(), at);
            assertTrue(w.worstFall < 3, at);
            least = Math.min(least, w.least);
            if (s.state() == SeaUp.State.DONE) {
                up++;
                ticks += t;
                assertEquals(TOP, w.y, 0.01, at);
            } else {
                down++;
                why.merge(s.why(), 1, Integer::sum);
                // The way back into the portal is there.
                if (!cuts) assertEquals(door, Walk.feet(w), at);
            }
        }
        System.out.println("sea: " + up + " up, " + down + " back, " + ticks / 20 / Math.max(1, up) + " seconds each, least breath " + least);
        why.forEach((k, v) -> System.out.println("sea:    " + v + " x " + k));
        assertTrue(up > RUNS / 3);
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
