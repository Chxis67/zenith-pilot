package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The whole way from the flight to a portal in the air, with a line of 0 to 125 ms each way and everything that can go wrong. */
class SkyPortalTest {
    private static final int RUNS = 60 * Integer.getInteger("many", 1);

    /** Nothing but water, and no land to see. */
    private static final Blocks SEA = new Blocks() {
        @Override public Kind at(int x, int y, int z) { return y < 40 ? Kind.GROUND : y < 63 ? Kind.WATER : Kind.AIR; }
        @Override public int top(int x, int z) { return 63; }
    };

    /** High halls over a sea of lava, with thick pillars, and lava that comes out of the roof here and there. */
    private record Halls(long seed) implements Blocks {
        private static final int GRID = 48;
        @Override public Kind at(int x, int y, int z) {
            if (y < 5 || y >= 122) return Kind.BLOCK;
            int gx = Math.floorDiv(x, GRID), gz = Math.floorDiv(z, GRID);
            Random r = new Random(seed * 31 + gx * 341873128712L + gz * 132897987541L);
            r.nextInt();
            double px = gx * GRID + r.nextDouble(10, 38), pz = gz * GRID + r.nextDouble(10, 38), away = Math.hypot(x - px, z - pz);
            boolean falls = r.nextInt(4) == 0;
            if (falls ? away < 1 : away < 4 + 6 * r.nextDouble()) return falls ? Kind.LAVA : Kind.GROUND;
            return y < 32 ? Kind.LAVA : Kind.AIR;
        }
        @Override public int top(int x, int z) { return 128; }
    }

    private static SkyTries overworld(String trouble, int runs) {
        SkyTries all = new SkyTries();
        String name = SkyTries.TROUBLES.keySet().stream().filter(k -> k.startsWith(trouble)).findFirst().orElseThrow();
        for (int i = 0; i < runs; i++) {
            SkySim w = SkyTries.world(i % 3 == 0 ? SEA : new Hills(i % 7), i * 31L + trouble.charAt(0) + 1_000_000, name);
            SkyTries.cruise(w);
            all.add(new SkyRun(w, false, 10, null), name, 24_000);
        }
        System.out.println(name + ": " + all);
        safe(all);
        return all;
    }

    private static void safe(SkyTries all) {
        assertEquals(0, all.deaths, all.toString());
        assertEquals(0, all.ownWay, all.toString());
    }

    @Test void withALineThatIsOnlySlow() {
        SkyTries all = overworld("0", RUNS * 3);
        assertEquals(all.tries, all.done, all.toString());
        assertEquals(0, all.falls + all.hurt + all.wrong + all.bumps + all.nothing, all.toString());
        assertEquals(all.taken, all.clicks, "nothing is refused");
        assertTrue(all.clicks <= 9 * all.tries, "one below itself, three beside that, and those of the frame with nothing beside them");
        assertTrue(all.used.stream().allMatch(n -> n == 12), "ten for the frame and two to stand on");
    }

    @Test void whenTheFirstBlocksAreRefused() {
        for (String t : new String[]{"1", "2", "3", "a"}) {
            SkyTries all = overworld(t, RUNS);
            assertEquals(all.tries, all.done, all.toString());
            assertEquals(0, all.falls + all.hurt, all.toString());
        }
    }

    @Test void whenLaterBlocksAreRefusedAndItIsPushedAround() {
        for (String t : new String[]{"4", "5", "7", "c"}) {
            SkyTries all = overworld(t, RUNS);
            assertTrue(all.done >= all.tries * 0.95, all.toString());
            assertEquals(0, all.hurt, all.toString());
        }
        SkyTries pushed = overworld("6", RUNS);
        assertTrue(pushed.done >= pushed.tries * 0.8, pushed.toString());
    }

    /** It never walks on a block that the server says nothing about. */
    @Test void whenTheServerLosesClicks() {
        SkyTries all = overworld("d", RUNS);
        assertEquals(0, all.falls + all.hurt, all.toString());
        assertTrue(all.done >= all.tries * 0.7, all.toString());
    }

    @Test void withoutAnElytraItCatchesItself() {
        SkyTries all = overworld("8", RUNS * 2);
        assertEquals(all.tries, all.done, all.toString());
        assertTrue(all.worstDamage <= 8, all.toString());
    }

    /** Then the ground is next, and there has to be height left for that. */
    @Test void givesUpHighAboveTheLandWhenNothingIsTaken() {
        SkyTries all = overworld("9", RUNS);
        assertEquals(0, all.done + all.hurt + all.taken);
        assertEquals(all.tries * 2 * SkyDown.CLICKS, all.clicks, "one place for each way of clicking: " + all);
        assertTrue(all.lowest > 200, all.toString());
    }

    @Test void inTheNether() {
        for (String t : new String[]{"0", "1", "5", "9", "g", "h"}) {
            SkyTries all = new SkyTries();
            String name = SkyTries.TROUBLES.keySet().stream().filter(k -> k.startsWith(t)).findFirst().orElseThrow();
            for (int i = 0; i < RUNS; i++) {
                Halls halls = new Halls(i);
                SkySim w = SkyTries.world(halls, i * 31L + t.charAt(0), name);
                SkyRun run = new SkyRun(w, true, 10, r -> circle(r, w, halls));
                circle(null, w, halls);
                all.add(run, name, 40_000);
                if (run.done()) {
                    int y = run.frame.start().y();
                    assertTrue(y >= SkySites.LOWER - SkyDown.NOT_LOWER && y <= SkySites.HIGHEST + 1, "at " + y);
                }
            }
            System.out.println("nether, " + name + ": " + all);
            safe(all);
            assertTrue(all.hurt == 0 && all.leastHealth > 4, all.toString());
            // With so many refused it runs out of places now and then, and lands on the ground.
            if (!t.equals("9")) assertTrue(all.done >= all.tries * (t.equals("1") ? 0.85 : 0.95), all.toString());
            else assertEquals(0, all.done);
        }
    }

    /** Stands in for the flyer: above one of the places that were found, or anywhere. */
    private static void circle(SkyRun run, SkySim w, Blocks b) {
        List<Cell> found = run == null ? List.of() : run.down.found();
        for (int i = 0; ; i++) {
            Cell c = found.isEmpty() || i > 200 ? new Cell(w.random.nextInt(-90, 90), 90, w.random.nextInt(-90, 90)) : found.get(w.random.nextInt(found.size()));
            double x = c.x() + w.random.nextDouble(-12, 12), y = Math.min(116, c.y() + w.random.nextDouble(6, 24)), z = c.z() + w.random.nextDouble(-12, 12);
            boolean open = true;
            for (int dx = -3; dx <= 3 && open; dx++) for (int dy = -3; dy <= 3 && open; dy++) for (int dz = -3; dz <= 3 && open; dz++) open = b.at((int) Math.floor(x) + dx, (int) Math.floor(y) + dy, (int) Math.floor(z) + dz) == Kind.AIR;
            if (!open) continue;
            double a = w.random.nextDouble(6.283), s = w.random.nextDouble(0.6, 1.6);
            w.elsewhere(x, y, z, s * Math.cos(a), w.random.nextDouble(-0.5, 0.3), s * Math.sin(a));
            return;
        }
    }

    /** With every part of the work done, whoever comes back finds the same portal again. */
    @Test void knowsItsPortalAgain() {
        for (int way = 0; way < 2; way++) {
            Frame f = new Frame(new Cell(100, 250, -40), way == 0);
            List<Cell> order = new ArrayList<>(List.of(f.cell(2, 0), f.before(2, 0, 1), f.cell(1, 0), f.before(1, 0, 1), f.cell(0, 0), f.cell(3, 0)));
            for (int[] o : Frame.OBSIDIAN) if (!order.contains(f.cell(o))) order.add(f.cell(o));
            Flat world = new Flat();
            for (int n = 0; n < order.size(); n++) {
                Cell c = order.get(n);
                boolean ours = false;
                for (int[] o : Frame.OBSIDIAN) ours |= f.cell(o).equals(c);
                world.set(c.x(), c.y(), c.z(), ours ? Kind.OBSIDIAN : Kind.BLOCK);
                if (n < 2) continue; // one or two blocks fit more than one portal, and then any of them will do
                Frame again = SkyBase.at(world, f.cell(2, 1));
                assertNotNull(again, "after " + (n + 1));
                assertTrue(again.done(world) >= f.done(world), "after " + (n + 1) + ": " + again + " for " + f);
            }
            assertEquals(f, SkyBase.at(world, f.cell(2, 1)));
            assertTrue(SkyBase.ready(world, f, true));
        }
        assertNull(SkyBase.at(new Flat(), new Cell(0, 64, 0)), "the ground is no portal");
    }

    @Test void keepsAwayFromLavaAndRock() {
        Flat open = new Flat();
        SkySites sites = new SkySites(SkyDown.BELOW);
        Cell c = new Cell(0, 100, 0);
        assertTrue(sites.good(open, c));
        open.set(-9, 98, -9, Kind.LAVA);
        assertFalse(sites.good(open, c), "lava beside it");
        open.set.clear();
        open.set(3, 120, 3, Kind.LAVA);
        assertFalse(sites.good(open, c), "lava in the rock above");
        open.set.clear();
        open.set(0, 87, 9, Kind.LAVA);
        assertFalse(sites.good(open, c), "lava under the room for the tries that fail");
        open.set.clear();
        open.set(5, 91, 0, Kind.GROUND);
        assertFalse(sites.good(open, c), "no room for the tries that fail");
    }

    @Test void levelGroundIsNoEdgeWhateverItIsMadeOf() {
        for (Kind k : new Kind[]{Kind.GROUND, Kind.ICE, Kind.LOW}) {
            Blocks level = new Blocks() {
                @Override public Kind at(int x, int y, int z) { return y < 62 ? Kind.WATER : y == 62 ? k : Kind.AIR; }
                @Override public int top(int x, int z) { return 63; }
            };
            assertFalse(SkyBase.high(level, 0.5, k == Kind.LOW ? 62.875 : 63, 0.5), k.name());
        }
        assertTrue(SkyBase.high(SEA, 0.5, 100, 0.5));
    }

    @Test void goesAsideRatherThanLow() {
        Blocks halls = new Blocks() {
            @Override public Kind at(int x, int y, int z) { return y > 40 && y < (Math.abs(x - 72) < 15 ? 125 : Math.abs(x) < 30 ? 95 : 0) ? Kind.AIR : Kind.GROUND; }
            @Override public int top(int x, int z) { return 128; }
        };
        SkySites sites = new SkySites(SkyDown.BELOW);
        while (sites.rounds() < 1) sites.look(halls, 0, 0);
        Cell first = sites.found().getFirst();
        assertTrue(first.y() >= 105 && first.x() > 50, first + " in " + sites.found());
        assertTrue(sites.found().stream().allMatch(c -> c.y() >= SkySites.GOOD || Math.abs(c.x()) < 30));
    }
}
