package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** Out of made-up caves. {@link World} complains about every block that lets lava or water in, or that falls on it. */
class DigUpTest {
    private static final int RUNS = 1500 * Integer.getInteger("many", 1), WIDE = 40, LOWEST = -64, HIGH = 160;

    /** Rock with a cave around the middle, and all the things in it that are in the way. */
    private static final class Rock implements Blocks {
        final Kind[] all = new Kind[(2 * WIDE + 1) * (2 * WIDE + 1) * HIGH];
        final int[] ground = new int[(2 * WIDE + 1) * (2 * WIDE + 1)];
        final int floor;
        final String what;

        Rock(Random r, int kind) {
            floor = r.nextInt(-50, 61);
            boolean ocean = kind == 1, shore = kind == 2, desert = kind == 3, high = kind == 4;
            what = ocean ? "under the sea" : shore ? "at a shore" : desert ? "under sand" : high ? "high cave" : "hills";
            double a = r.nextDouble(6), b = r.nextDouble(6), steep = r.nextDouble(6);
            int coast = r.nextInt(-10, 15), sand = r.nextInt(1, 5);
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                boolean sea = ocean || shore && x < coast;
                int top = sea ? 45 + r.nextInt(2) : (int) (72 + steep * Math.sin(x / 9.0 + a) + steep * Math.cos(z / 7.0 + b));
                ground[at(x, z)] = sea ? 63 : top;
                for (int y = LOWEST; y < LOWEST + HIGH; y++) {
                    Kind k = y < top ? Kind.GROUND : sea && y < 63 ? Kind.WATER : Kind.AIR;
                    if ((desert || sea) && y < top && y >= top - sand) k = desert ? Kind.SAND : Kind.GRAVEL;
                    put(x, y, z, k);
                }
            }
            for (int i = r.nextInt(60); i > 0; i--) blob(r, Kind.LAVA, 1 + r.nextInt(3));
            for (int i = r.nextInt(40); i > 0; i--) blob(r, Kind.WATER, 1 + r.nextInt(2));
            for (int i = r.nextInt(90); i > 0; i--) blob(r, Kind.GRAVEL, 1 + r.nextInt(3));
            for (int i = r.nextInt(25); i > 0; i--) blob(r, Kind.AIR, 1 + r.nextInt(4));
            double wide = r.nextDouble(2.5, 7), tall = high ? r.nextDouble(12, 28) : r.nextDouble(2.5, 6);
            for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
                for (int y = floor; y < floor + tall && y < 64; y++) if (Math.abs(x) < 2 && Math.abs(z) < 2 && y < floor + 3 || (x * x + z * z) / (wide * wide) + Math.pow((y - floor) / tall, 2) < 1) put(x, y, z, Kind.AIR);
                if (at(x, floor - 1, z) != Kind.GROUND) put(x, floor - 1, z, Kind.GROUND);
            }
            // Trees.
            if (!sea(kind)) for (int i = r.nextInt(80); i > 0; i--) {
                int x = r.nextInt(-20, 21), z = r.nextInt(-20, 21), y = ground[at(x, z)];
                if (at(x, y, z) == Kind.WATER) continue;
                for (int up = 0; up < 5; up++) put(x, y + up, z, Kind.BLOCK);
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int up = 3; up < 6; up++) if (at(x + dx, y + up, z + dz) == Kind.AIR) put(x + dx, y + up, z + dz, Kind.BLOCK);
            }
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                int y = LOWEST + HIGH - 1;
                while (at(x, y, z) == Kind.AIR) y--;
                ground[at(x, z)] = y + 1;
            }
        }

        private static boolean sea(int kind) { return kind == 1; }

        private void blob(Random r, Kind k, int size) {
            int bx = r.nextInt(-20, 21), by = r.nextInt(floor - 4, 70), bz = r.nextInt(-20, 21);
            for (int x = bx - size; x <= bx + size; x++) for (int y = by - size; y <= by + size; y++) for (int z = bz - size; z <= bz + size; z++) {
                if ((x - bx) * (x - bx) + (y - by) * (y - by) + (z - bz) * (z - bz) > size * size || Math.abs(x) > WIDE || Math.abs(z) > WIDE) continue;
                if (at(x, y, z) == Kind.GROUND) put(x, y, z, k);
            }
        }

        private static int at(int x, int z) { return (x + WIDE) * (2 * WIDE + 1) + z + WIDE; }
        private void put(int x, int y, int z, Kind k) { all[at(x, z) * HIGH + y - LOWEST] = k; }

        @Override public Kind at(int x, int y, int z) {
            if (Math.abs(x) > WIDE || Math.abs(z) > WIDE) return Kind.UNKNOWN;
            return y < LOWEST ? Kind.PART : y >= LOWEST + HIGH ? Kind.AIR : all[at(x, z) * HIGH + y - LOWEST];
        }
        @Override public int top(int x, int z) { return Math.abs(x) > WIDE || Math.abs(z) > WIDE ? Integer.MIN_VALUE : ground[at(x, z)]; }
    }

    @Test void outOfCaves() {
        Map<String, int[]> ends = new TreeMap<>();
        Map<String, Integer> why = new TreeMap<>();
        long ticks = 0, slowest = 0;
        int longest = 0, up = 0;
        for (int run = 0; run < RUNS; run++) {
            Random r = new Random(run);
            Rock rock = new Rock(r, run % 6);
            World w = new World(rock, r);
            w.falls = true;
            w.bag.put(Stuff.FILLER, r.nextInt(3) == 0 ? 0 : r.nextInt(20));
            w.bag.put(Stuff.OBSIDIAN, 38);
            int obsidian = w.has(Stuff.FILLER) - w.bag.get(Stuff.FILLER);
            assertEquals(38 - Frame.PIECES, obsidian);
            w.delay = run % 4 == 0 ? 0 : r.nextInt(1, 21);
            w.refuse = run % 5 == 0 ? 0.03 : 0;
            w.stand(0.5, rock.floor, 0.5);
            for (int i = 0; i < 10; i++) w.run(Act.look(0, 0));
            Builder b = builder(w);
            int t = 0;
            for (; t < 20_000 && b.state() == Builder.State.WORKING; t++) {
                if (run % 3 == 0 && r.nextInt(500) == 0) {
                    w.cut(false);
                    b = builder(w);
                }
                long since = System.nanoTime();
                Act a = b.tick(w, true);
                slowest = Math.max(slowest, System.nanoTime() - since);
                try {
                    w.run(a);
                } catch (RuntimeException e) {
                    throw new AssertionError("run " + run + " " + rock.what + ", tick " + t + " at " + w.x + " " + w.y + " " + w.z + " " + b.why() + column(w, (int) w.y), e);
                }
            }
            assertNotEquals(Builder.State.WORKING, b.state(), "run " + run + " " + rock.what + " never ended at " + w.x + " " + w.y + " " + w.z);
            boolean out = b.state() == Builder.State.DONE;
            // It still slides a few millimetres after its last look.
            assertTrue(!out || Math.hypot(w.x - Walk.feet(w).middleX(), w.z - Walk.feet(w).middleZ()) < Walk.MIDDLE + 0.01, "run " + run + ": leaves half a step beside it could be in the way");
            int[] n = ends.computeIfAbsent(rock.what, k -> new int[2]);
            n[out ? 0 : 1]++;
            assertTrue(w.worstFall < 3, "run " + run + " fell " + w.worstFall);
            assertTrue(w.bag.get(Stuff.OBSIDIAN) >= Frame.PIECES, "nothing left for another portal");
            if (out) {
                assertTrue(DigUp.sky(w, Walk.feet(w)), "run " + run);
                up += Walk.feet(w).y() - rock.floor;
                ticks += t;
                longest = Math.max(longest, t);
            } else why.merge(rock.what + ": " + b.why() + (Walk.feet(w).y() > rock.floor + 3 ? ", further up" : ""), 1, Integer::sum);
        }
        int all = 0;
        for (var e : ends.entrySet()) {
            System.out.println("caves, " + e.getKey() + ": " + e.getValue()[0] + " out, " + e.getValue()[1] + " not");
            all += e.getValue()[0];
        }
        why.forEach((k, v) -> System.out.println("    " + v + " x " + k));
        System.out.printf("caves: %d of %d out, %.1f blocks up and %.0f seconds each, longest %.0f, slowest tick %d ms%n", all, RUNS, (double) up / all, ticks / 20.0 / all, longest / 20.0, slowest / 1_000_000);
        assertTrue(all > RUNS * 0.6);
    }

    private static String column(World w, int floor) {
        StringBuilder s = new StringBuilder();
        for (int y = floor + 9; y >= floor - 1; y--) {
            s.append("\n  DBG ").append(y);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) s.append(' ').append(w.real(new Cell((int) Math.floor(w.x) + x, y, (int) Math.floor(w.z) + z)));
        }
        return s.toString();
    }

    private static Builder builder(World w) { return new Builder(new DigUp(c -> true), 6); }
}
