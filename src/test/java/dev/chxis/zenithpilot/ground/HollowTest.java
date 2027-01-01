package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/** Small hollows in the nether with a wide place somewhere behind the rock. {@link World} complains about whatever lets lava in or falls on it. */
class HollowTest {
    private static final int RUNS = 400 * Integer.getInteger("many", 1), WIDE = 40, HIGH = 128;
    private static final Hollow.Facts PLAIN = facts(null, null);

    private static Hollow.Facts facts(Cell built, Cell slow) {
        return new Hollow.Facts() {
            @Override public boolean built(Cell c) { return c.equals(built); }
            @Override public boolean slow(Cell c) { return c.equals(slow); }
        };
    }

    private static final class Nest implements Blocks {
        final Kind[] all = new Kind[(2 * WIDE + 1) * (2 * WIDE + 1) * HIGH];
        Cell unknown;

        Nest() { box(-WIDE, 0, -WIDE, WIDE, HIGH - 1, WIDE, Kind.GROUND); }

        void box(int x1, int y1, int z1, int x2, int y2, int z2, Kind k) { for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) put(x, y, z, k); }
        private static int i(int x, int y, int z) { return ((x + WIDE) * (2 * WIDE + 1) + z + WIDE) * HIGH + y; }
        void put(int x, int y, int z, Kind k) { all[i(x, y, z)] = k; }
        @Override public Kind at(int x, int y, int z) { return Math.abs(x) > WIDE || Math.abs(z) > WIDE ? Kind.UNKNOWN : y < 0 || y >= HIGH ? Kind.PART : all[i(x, y, z)]; }
        @Override public int top(int x, int z) { return HIGH; }
    }

    private static final Cell HERE = new Cell(0, 60, 0);

    /** Four high, with a wide place in the east behind so many blocks of rock. */
    private static Nest nest(int rock) {
        Nest n = new Nest();
        n.box(-3, 60, -3, 3, 63, 3, Kind.AIR);
        n.box(4 + rock, 50, -10, WIDE, 75, 10, Kind.AIR);
        return n;
    }

    private static Hollow.View look(Blocks b) { return Hollow.look(b, PLAIN, HERE, 999, true, false); }

    private static World world(Blocks b, Random r, int delay) {
        World w = new World(b, r);
        w.falls = true;
        w.delay = delay;
        w.stand(0.5, 60, 0.5);
        for (int i = 0; i < 5; i++) w.run(Act.look(0, 0));
        return w;
    }

    private static int dig(World w, Tunnel t) {
        int ticks = 0;
        for (; ticks < 6000 && t.state() == Tunnel.State.WORKING; ticks++) w.run(t.tick(w, true));
        return ticks;
    }

    @Test void digsToTheWidePlace() {
        for (int rock = 1; rock <= Hollow.LONG; rock++) {
            var v = look(nest(rock));
            assertTrue(v.narrow() && v.shut(), v.toString());
            assertEquals(rock, v.way().dug());
            assertEquals(Hollow.Do.DIG, v.next(false));
            World w = world(nest(rock), new Random(rock), 5);
            Tunnel t = new Tunnel(v.way(), 6);
            int ticks = dig(w, t);
            assertEquals(Tunnel.State.DONE, t.state(), t.why());
            assertEquals(v.way().end(), Walk.feet(w));
            assertEquals(3 + rock, Walk.feet(w).x(), "right at the edge, and not over it");
            assertEquals(v.way().blocks(), w.dug);
            assertTrue(w.at(Walk.feet(w).up(2)).free() && w.at(Walk.feet(w).up(3)).free(), "room to jump");
            if (rock % 4 == 0) System.out.println("tunnel " + rock + " long, " + v.way().blocks() + " blocks: " + ticks / 20 + " s");
        }
        assertNull(look(nest(Hollow.LONG + 1)).way());
        assertEquals(Hollow.Do.BACK, look(nest(Hollow.LONG + 1)).next(false));
    }

    @Test void fliesWhereItIsWide() {
        Nest n = new Nest();
        n.box(-WIDE, 60, -8, WIDE, 80, 8, Kind.AIR);
        assertEquals(Hollow.Do.FLY, look(n).next(false));
    }

    /** It could get out there, but with lag it hits the walls of a gap like that. Only without a tunnel it tries. */
    @Test void digsRatherThanFlyingThroughAGap() {
        for (int rock = 1; rock <= 6; rock++) {
            Nest n = nest(rock);
            n.box(-3, 64, -3, 3, 70, -1, Kind.AIR);
            n.box(4, 68, -2, 3 + rock, 69, -1, Kind.AIR);
            n.box(4 + rock, 50, -WIDE, WIDE, 75, WIDE, Kind.AIR);
            var v = look(n);
            assertFalse(v.shut(), v.toString());
            assertEquals(Hollow.Do.DIG, v.next(false));
            var none = new Hollow.View(v.high(), v.steps(), false, null, v.out());
            assertEquals(Hollow.Do.FLY, none.next(false));
            assertEquals(Hollow.Do.BACK, none.next(true), "after it couldn't fly out");
        }
    }

    /** A room that doesn't lead anywhere is no better. */
    @Test void notIntoAClosedRoom() {
        Nest n = new Nest();
        n.box(-3, 60, -3, 3, 63, 3, Kind.AIR);
        n.box(5, 56, -5, 15, 67, 5, Kind.AIR);
        assertNull(look(n).way());
        assertTrue(look(n).shut());
    }

    /** Room enough to circle in, and nothing leads out: that isn't wide either. */
    @Test void seesThatALargeCaveIsShut() {
        for (int rock = 1; rock <= 6; rock++) {
            Nest n = new Nest();
            n.box(-WIDE, 0, -WIDE, WIDE, HIGH - 1, WIDE, Kind.GROUND);
            n.box(-12, 60, -12, 12, 74, 12, Kind.AIR);
            n.box(13 + rock, 50, -10, WIDE, 75, 10, Kind.AIR);
            var v = look(n);
            assertTrue(v.shut(), v.toString());
            assertEquals(rock, v.way().dug());
            assertEquals(Hollow.Do.DIG, v.next(false));
            // A gap of two blocks: it may fly out there, but not for long.
            n.box(13, 62, 0, 13 + rock, 63, 1, Kind.AIR);
            assertFalse(look(n).shut());
            assertTrue(look(n).narrow());
        }
    }

    /** One free block after the other leads far away, but nobody flies through there. */
    @Test void aCrackIsNoWayOut() {
        Nest n = new Nest();
        n.box(-12, 60, -12, 12, 74, 12, Kind.AIR);
        assertTrue(look(n).shut());
        n.box(13, 62, 0, WIDE, 62, 0, Kind.AIR);
        assertTrue(look(n).shut(), "one wide and one high");
        n.box(13, 62, 0, WIDE, 70, 0, Kind.AIR);
        assertTrue(look(n).shut(), "one wide and high");
        n.box(13, 62, 0, WIDE, 63, 1, Kind.AIR);
        assertFalse(look(n).shut());
    }

    /** The frame cuts the hollow in two. It has to come out on the side that leads on, whichever that is. */
    @Test void takesTheSideThatLeadsOn() {
        for (int side = -1; side <= 1; side += 2) {
            Nest n = new Nest();
            n.box(-1, 60, -4, 2, 64, 4, Kind.AIR);
            n.box(-WIDE, 55, side > 0 ? 2 : -WIDE, WIDE, 75, side > 0 ? WIDE : -2, Kind.AIR);
            n.box(-1, 59, -4, 2, 59, 4, Kind.GROUND);
            n.box(-1, 60, 0, 2, 64, 0, Kind.GROUND);
            n.box(0, 60, 0, 1, 62, 0, Kind.PORTAL);
            var v = look(n);
            assertFalse(v.narrow() || v.shut(), v.toString());
            assertEquals(Hollow.Do.FLY, v.next(false));
            assertEquals(side, Integer.signum(v.out().z()), v.out().toString());
        }
    }

    /** With lava behind the shortest wall it goes round that, and with lava everywhere not at all. */
    @Test void keepsAwayFromLava() {
        Nest n = nest(4);
        n.box(5, 60, -1, 5, 61, 1, Kind.LAVA);
        var v = look(n);
        assertNotNull(v.way());
        for (int i = 0; i < v.way().way().size(); i++) for (int up = 0; up < 2; up++) assertTrue(Hollow.safe(n, v.way().way().get(i).up(up)));
        World w = world(n, new Random(1), 5);
        Tunnel t = new Tunnel(v.way(), 6);
        dig(w, t);
        assertEquals(Tunnel.State.DONE, t.state(), t.why());
        n.box(4, 57, -10, 4, 67, 10, Kind.LAVA);
        n.box(-10, 57, -10, 10, 58, 10, Kind.LAVA);
        n.box(-10, 57, 4, 10, 67, 4, Kind.LAVA);
        n.box(-10, 57, -4, 10, 67, -4, Kind.LAVA);
        n.box(-4, 57, -10, -4, 67, 10, Kind.LAVA);
        assertNull(look(n).way());
        assertEquals(Hollow.Do.BACK, look(n).next(false));
    }

    @Test void neverThroughAFortressAndRatherNotThroughBasalt() {
        Nest n = nest(2);
        var straight = look(n).way();
        Cell first = straight.way().stream().filter(c -> c.x() == 4).findFirst().orElseThrow();
        var round = Hollow.look(n, facts(null, first), HERE, 999, true, false).way();
        assertFalse(round.way().contains(first));
        var past = Hollow.look(n, facts(first, null), HERE, 999, true, false).way();
        for (Cell c : past.way()) assertTrue(c.distance(first) > 1 && c.up(1).distance(first) > 1);
        assertNull(Hollow.look(n, PLAIN, HERE, 0, true, false).way(), "without a pickaxe");
    }

    /** Longer ones, also cut off in the middle: from there it goes on, or back on foot. */
    /** In the middle of the rock, closed in on both sides against what stands at the end. */
    @Test void findsAWayOutOfWhereItIsClosedIn() {
        Nest n = new Nest();
        n.box(0, 60, 0, 0, 61, 0, Kind.AIR);
        n.box(12, 50, -10, WIDE, 75, 10, Kind.AIR);
        var way = look(n).way();
        assertNotNull(way);
        assertEquals(HERE, way.start());
        World w = world(n, new Random(1), 2);
        Tunnel t = new Tunnel(way, 6);
        dig(w, t);
        assertEquals(Tunnel.State.DONE, t.state(), t.why());
    }

    @Test void goesOnOrBackFromTheMiddle() {
        for (int rock : new int[]{15, 22, 28}) for (int cut = 3; cut < rock; cut += 6) {
            Nest n = nest(rock);
            var way = look(n).way();
            assertNotNull(way, "rock " + rock);
            assertEquals(rock, way.dug());
            World w = world(n, new Random(cut), cut % 5);
            Tunnel t = new Tunnel(way, 6);
            for (int i = 0; i < 6000 && t.gone() < way.way().size() - rock + cut; i++) w.run(t.tick(w, true));
            Cell feet = Walk.feet(w);
            var back = Hollow.back(w, feet, way.start());
            assertNotNull(back);
            assertEquals(way.start(), back.end());
            var on = Hollow.look(w, PLAIN, feet, 999, true, true).way();
            assertNotNull(on);
            assertTrue(on.dug() <= rock - cut + 1, on.toString());
            Tunnel rest = new Tunnel(cut % 2 == 0 ? on : back, 6);
            dig(w, rest);
            assertEquals(Tunnel.State.DONE, rest.state(), rest.why());
            assertEquals(cut % 2 == 0 ? on.end() : way.start(), Walk.feet(w));
        }
    }

    @Test void onlyWhatThePickaxeCanDo() {
        Nest n = nest(20);
        int blocks = look(n).way().blocks();
        assertNotNull(Hollow.look(n, PLAIN, HERE, blocks, true, false).way());
        assertNull(Hollow.look(n, PLAIN, HERE, blocks - 1, true, false).way());
    }

    /** Someone has filled the wide place meanwhile. */
    @Test void doesNotBreakThroughToWhereThereIsNoRoomAnyMore() {
        Nest n = nest(16);
        var way = look(n).way();
        World w = world(n, new Random(1), 2);
        Tunnel t = new Tunnel(way, 6);
        for (int i = 0; i < 6000 && t.gone() < 10; i++) w.run(t.tick(w, true));
        w.set(way.room().add(3, 3, 3), Kind.GROUND);
        dig(w, t);
        assertEquals(Tunnel.State.FAILED, t.state());
        assertTrue(t.gone() < way.way().size() - 1);
    }

    @Test void waitsForTheLandAround() {
        Nest n = nest(2);
        Blocks part = new Blocks() {
            @Override public Kind at(int x, int y, int z) { return x > 20 ? Kind.UNKNOWN : n.at(x, y, z); }
            @Override public int top(int x, int z) { return n.top(x, z); }
        };
        assertNull(Hollow.look(part, PLAIN, HERE, 999, false, false));
        assertNotNull(Hollow.look(part, PLAIN, HERE, 999, true, false));
    }

    /** From somewhere the server hadn't told about. It is closed in, and the way back stays free. */
    @Test void closesWhatRunsIn() {
        int closed = 0;
        for (int run = 0; run < 60; run++) {
            Nest n = nest(8);
            var way = look(n).way();
            World w = world(n, new Random(run), run % 5);
            w.bag.put(Stuff.FILLER, 10);
            Tunnel t = new Tunnel(way, 6);
            for (int i = 0; i < 3000 && Walk.feet(w).x() < 6 + run % 3; i++) w.run(t.tick(w, true));
            Cell head = way.way().stream().filter(c -> c.x() == Walk.feet(w).x() + 1).findFirst().orElseThrow().up(run % 2);
            w.falls = false;
            w.set(head, Kind.LAVA);
            for (int i = 0; i < 400 && t.state() == Tunnel.State.WORKING; i++) w.run(t.tick(w, true));
            assertEquals(Tunnel.State.FAILED, t.state());
            if (w.real(head).full()) closed++;
        }
        assertEquals(60, closed);
    }

    /** Lava, gravel and gaps all over the rock, with lag and refused clicks. */
    @Test void throughAnything() {
        Map<String, Integer> ends = new TreeMap<>();
        int blocks = 0, ticks = 0, slowest = 0;
        for (int run = 0; run < RUNS; run++) {
            Random r = new Random(run);
            Nest n = nest(1 + r.nextInt(8));
            for (int i = r.nextInt(60); i > 0; i--) {
                Kind k = r.nextInt(3) == 0 ? Kind.AIR : r.nextBoolean() ? Kind.LAVA : r.nextBoolean() ? Kind.GRAVEL : Kind.LOW;
                int x = r.nextInt(-14, 20), y = r.nextInt(52, 72), z = r.nextInt(-14, 15), size = r.nextInt(3);
                for (int dx = 0; dx <= size; dx++) for (int dy = 0; dy <= size; dy++) for (int dz = 0; dz <= size; dz++) if (n.at(x + dx, y + dy, z + dz) == Kind.GROUND) n.put(x + dx, y + dy, z + dz, k);
            }
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) n.put(x, 59, z, Kind.GROUND);
            long since = System.nanoTime();
            var v = look(n);
            slowest = Math.max(slowest, (int) ((System.nanoTime() - since) / 1_000_000));
            if (v.way() == null) {
                ends.merge("no tunnel", 1, Integer::sum);
                continue;
            }
            World w = world(n, r, r.nextInt(12));
            w.refuse = run % 4 == 0 ? 0.05 : 0;
            Tunnel t = new Tunnel(v.way(), 6);
            int took;
            try {
                took = dig(w, t);
            } catch (RuntimeException e) {
                throw new AssertionError("run " + run + " " + v + " " + v.way() + " at " + w.x + " " + w.y + " " + w.z, e);
            }
            assertNotEquals(Tunnel.State.WORKING, t.state(), "run " + run + " never ended");
            assertTrue(w.worstFall < 3, "run " + run + " fell " + w.worstFall);
            ends.merge(t.state() == Tunnel.State.DONE ? "dug" : t.why(), 1, Integer::sum);
            if (t.state() == Tunnel.State.DONE) {
                assertEquals(v.way().end(), Walk.feet(w));
                blocks += w.dug;
                ticks += took;
            }
        }
        int dug = ends.getOrDefault("dug", 0), none = ends.getOrDefault("no tunnel", 0);
        System.out.printf("tunnels: %s, %.1f blocks and %.1f s each, slowest look %d ms%n", ends, (double) blocks / dug, ticks / 20.0 / dug, slowest);
        assertTrue(dug > 0.95 * (RUNS - none));
    }

    @Test void knowsWhenItIsAway() {
        var w = new Hollow.Watch(HERE);
        for (int i = 1; i < Hollow.TIME; i++) w.tick();
        assertFalse(w.stuck());
        w.tick();
        assertTrue(w.stuck());
        var hit = new Hollow.Watch(HERE);
        hit.hit();
        assertTrue(hit.stuck());
        assertFalse(hit.away(20, 60, 20));
        assertTrue(hit.away(22, 70, 22));
    }

    @Test void landsCloseToThePortal() {
        var all = Hollow.floors(nest(3), HERE);
        assertFalse(all.isEmpty());
        assertEquals(HERE, all.getFirst());
        for (Cell c : all) assertTrue(Math.abs(c.x()) <= 2 && Math.abs(c.z()) <= 2);
    }
}
