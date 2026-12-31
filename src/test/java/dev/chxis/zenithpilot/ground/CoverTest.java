package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Closing a finished frame in before it burns, and digging out of it again. */
class CoverTest {
    private static final int RUNS = 200 * Integer.getInteger("many", 1);
    private static final Blocks NOTHING = new Blocks() {
        @Override public Kind at(int x, int y, int z) { return y < 0 ? Kind.GROUND : Kind.AIR; }
        @Override public int top(int x, int z) { return 0; }
    };

    /** In the middle of a finished frame, where it is lit from. The bottom of it hangs in the air, with the two blocks in front. */
    private static SkySim inside(int seed) {
        SkySim w = new SkySim(NOTHING, new Random(seed));
        w.msUp = w.random.nextInt(126);
        w.msDown = w.random.nextInt(126);
        w.frame = new Frame(new Cell(seed % 7 - 3, 100, 5), seed % 2 == 0);
        for (int[] o : Frame.OBSIDIAN) w.real.put(w.frame.cell(o), Kind.OBSIDIAN);
        for (int column = 1; column <= 2; column++) w.real.put(w.frame.before(column, 0, 1), Kind.OBSIDIAN);
        w.seen.putAll(w.real);
        Cell low = w.frame.cell(2, 1);
        w.start(low.middleX(), low.y(), low.middleZ(), 0, 0, 0, 0);
        w.gliding = false;
        for (int i = 0; i < 10; i++) w.run(Act.still(w));
        return w;
    }

    private static Cover close(SkySim w, int most) {
        Cover c = new Cover(w.frame, most, 6, 10);
        for (int i = 0; i < 700 && !c.done(); i++) w.run(c.tick(w));
        assertTrue(c.done());
        assertEquals(w.frame.cell(2, 1), Walk.feet(w), "it stays where it is");
        assertEquals(0, w.ownWay + w.wrongClicks, w.wrong);
        return c;
    }

    private static int closed(SkySim w) {
        int n = 0;
        for (int column = 1; column <= 2; column++) for (int off = -1; off <= 1; off += 2) if (w.truth.at(w.frame.before(column, 2, off)).full()) n++;
        return n;
    }

    @Test void closesInAndGetsOutAgain() {
        int longest = 0, digs = 0;
        for (int seed = 0; seed < RUNS; seed++) {
            SkySim w = inside(seed);
            int from = w.tick;
            assertEquals(Cover.CELLS, close(w, Cover.CELLS).blocks());
            longest = Math.max(longest, w.tick - from);
            assertEquals(Cover.CELLS, closed(w));
            assertFalse(Cover.shut(w, Walk.feet(w)), "it doesn't burn yet");
            // It can still light it, and that is all there is left to do.
            Builder b = new Builder(w.frame, true, 6, 0);
            for (int i = 0; i < 200 && b.state() == Builder.State.WORKING; i++) w.run(b.tick(w, true));
            assertEquals(Builder.State.DONE, b.state(), b.why());
            assertTrue(w.frame.lit(w.truth));
            // Back through it from a bad exit.
            assertTrue(Cover.shut(w, Walk.feet(w)));
            assertEquals(w.frame, SkyBase.at(w, Walk.feet(w)), "after a login it still knows the portal");
            from = w.tick;
            for (Act dig; w.tick < from + 600 && (dig = Cover.open(w)) != null; ) w.run(dig);
            for (int i = 0; i < 20; i++) w.run(Act.still(w));
            digs = Math.max(digs, w.tick - from);
            assertFalse(Cover.shut(w, Walk.feet(w)));
            assertFalse(Walk.exits(w, Walk.feet(w)).isEmpty(), "there is a way out");
            assertTrue(w.frame.complete(w.truth) && w.frame.lit(w.truth), "the portal is still there");
            assertEquals(0, w.wrongClicks, w.wrong);
        }
        System.out.println("closed in after " + longest + " ticks at most, out again after " + digs);
        assertTrue(longest < 200 && digs < 200);
    }

    @Test void leavesAPortalThatSomebodyElseClosedIn() {
        SkySim w = inside(0);
        for (int[] i : Frame.INSIDE) w.real.put(w.frame.cell(i), Kind.PORTAL);
        for (int row = 0; row < 4; row++) for (int column = 1; column <= 2; column++) for (int off = -1; off <= 1; off += 2) w.real.put(w.frame.before(column, row, off), Kind.BLOCK);
        w.seen.putAll(w.real);
        assertTrue(Walk.exits(w, Walk.feet(w)).isEmpty());
        assertFalse(Cover.shut(w, Walk.feet(w)));
        assertNull(Cover.open(w));
    }

    @Test void usesNoMoreThanItMay() {
        for (int seed = 0; seed < 20; seed++) for (int most = -3; most < Cover.CELLS; most++) {
            SkySim w = inside(seed);
            close(w, most);
            assertEquals(Math.max(0, most), closed(w));
        }
    }

    @Test void doesntWaitForAServerThatRefuses() {
        for (int seed = 0; seed < 50; seed++) {
            SkySim w = inside(seed);
            w.refuseAir = 1;
            int from = w.tick;
            close(w, Cover.CELLS);
            assertEquals(0, closed(w));
            assertTrue(w.tick - from < 80, w.tick - from + " ticks");
        }
    }
}
