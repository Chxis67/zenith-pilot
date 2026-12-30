package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PatternTest {
    /** The account sees 13 chunks across, so the usual gap is 11. */
    private static final int GAP = 11;

    private static PatternFlight fly(Sim sim, Legs legs, Vec2 spot, boolean arriving) {
        PatternFlight f = new PatternFlight(legs, spot, arriving, () -> 30);
        sim.follow(f);
        return f;
    }

    private static void sawAll(Sim sim, int left, int top, int right, int bottom) {
        int missing = 0;
        for (int x = left; x <= right; x++) for (int z = top; z <= bottom; z++) if (!sim.saw(x, z)) missing++;
        assertEquals(0, missing, "chunks missed");
    }

    @Test void spiralCornersGoOutwards() {
        Legs l = Legs.spiral(new Vec2(0, 0), 180, 10);
        List<Vec2> corners = List.of(new Vec2(0, -160), new Vec2(160, -160), new Vec2(160, 160), new Vec2(-160, 160), new Vec2(-160, -320));
        for (Vec2 c : corners) {
            assertEquals(c, l.end());
            l.next();
        }
    }

    @Test void spiralSeesEveryChunk() {
        Sim sim = new Sim(5, 5, 170);
        PatternFlight f = fly(sim, Legs.spiral(sim.at(), 180, GAP), sim.at(), false);
        while (f.ahead(2).size() < 2 || corner(f) < 60 * 16) sim.tick();
        sawAll(sim, -50, -50, 50, 50);
    }

    private static double corner(PatternFlight f) {
        Vec2 v = f.ahead(2).get(1);
        return Math.min(Math.abs(v.x()), Math.abs(v.z()));
    }

    @Test void everyGapChangeKeepsTheSpiralWhole() {
        for (int change : new int[]{5, 8, 16}) for (int when : new int[]{100, 2500, 9000, 9500, 12_345}) {
            Sim sim = new Sim(0, 0, 0);
            // Sees as much as each gap needs, no more than two chunks extra.
            sim.view = (GAP + 1) / 2;
            PatternFlight f = fly(sim, Legs.spiral(sim.at(), 0, GAP), sim.at(), false);
            sim.fly(when);
            f.setGap(change);
            sim.view = Math.max(sim.view, change / 2 + 1);
            while (corner(f) < 70 * 16) sim.tick();
            sawAll(sim, -50, -50, 50, 50);
            assertTrue(f.describe().contains("gap " + change));
        }
    }

    @Test void boxSeesEveryChunkFromAnyCorner() {
        for (Vec2 from : List.of(new Vec2(-3000, -900), new Vec2(3000, -900), new Vec2(3000, 2500), new Vec2(-3000, 2500))) {
            for (int[] size : new int[][]{{99, 60}, {30, 80}, {5, 5}, {0, 40}, {50, 11}}) {
                Sim sim = new Sim(from.x(), from.z(), 90);
                Box box = Box.of(10, -20, 10 + size[0], -20 + size[1]);
                PatternFlight f = fly(sim, Legs.box(box, from, GAP), Legs.box(box, from, GAP).start(), true);
                for (int t = 0; !f.isDone(); t++) {
                    assertTrue(t < 60_000, "never done");
                    sim.tick();
                }
                sawAll(sim, box.left(), box.top(), box.right(), box.bottom());
                assertEquals(List.of(Flight.Kind.ARRIVED, Flight.Kind.BOX_DONE), f.events().stream().map(Flight.Event::kind).toList());
            }
        }
    }

    @Test void boxStaysWholeWhenTheGapChanges() {
        for (int change : new int[]{4, 7, 15}) for (int when : new int[]{1500, 4000, 6100, 9000}) {
            Sim sim = new Sim(0, 0, 0);
            Box box = Box.of(0, 0, 99, 70);
            PatternFlight f = fly(sim, Legs.box(box, sim.at(), GAP), new Vec2(0, 0), true);
            sim.fly(when);
            f.setGap(change);
            sim.view = Math.max(6, change / 2 + 1);
            for (int t = 0; !f.isDone(); t++) {
                assertTrue(t < 100_000, "never done");
                sim.tick();
            }
            sawAll(sim, 0, 0, 99, 70);
        }
    }

    @Test void boxGoesOnBesideItself() {
        Sim sim = new Sim(0, 0, 0);
        PatternFlight f = fly(sim, Legs.box(Box.of(0, 0, 60, 30), sim.at(), GAP), new Vec2(0, 0), true);
        while (!f.isDone()) sim.tick();
        f.goOn();
        sim.fly(6000);
        assertTrue(f.describe().startsWith("Lanes"));
        sawAll(sim, 5, 0, 55, 40);
    }

    @Test void boxTimeIsCloseToTheRealOne() {
        Sim sim = new Sim(0, 0, -90);
        PatternFlight f = fly(sim, Legs.box(Box.of(0, 0, 150, 90), sim.at(), GAP), new Vec2(0, 0), true);
        while (f.describe().startsWith("Flying")) sim.tick();
        double said = f.secondsLeft();
        int ticks = 0;
        for (; !f.isDone(); ticks++) sim.tick();
        assertEquals(1, said * 20 / ticks, 0.1);
    }

    @Test void lanesInAnyDirection() {
        Sim sim = new Sim(0, 0, 45);
        Legs l = Legs.lanes(sim.at(), 45, 10, 3200);
        assertEquals(-3200 / Math.sqrt(2), l.end().x(), 0.001);
        assertEquals(3200 / Math.sqrt(2), l.end().z(), 0.001);
        // The next lanes go to the right, which is north-west.
        l.next();
        assertTrue(l.end().x() < l.start().x() && l.end().z() < l.start().z());
        assertEquals(160, l.length(), 0.001);
    }

    @Test void goesBackToWhereItWasThrown() {
        Sim sim = new Sim(0, 0, 0);
        PatternFlight f = fly(sim, Legs.spiral(sim.at(), 0, GAP), sim.at(), false);
        sim.fly(12_000);
        Vec2 was = sim.at();
        sim.x += 3000;
        sim.z -= 5000;
        sim.tick();
        assertTrue(f.describe().startsWith("Flying back"));
        sim.fly(6500);
        assertTrue(sim.at().distance(was) < 2500);
        while (corner(f) < 60 * 16) sim.tick();
        sawAll(sim, -50, -50, 50, 50);
    }

    @Test void neverStuckAtTightGaps() {
        for (int gap = 1; gap < 8; gap++) {
            Sim sim = new Sim(0, 0, 0);
            PatternFlight f = fly(sim, Legs.spiral(sim.at(), 0, gap), sim.at(), false);
            sim.fly(40_000);
            assertTrue(corner(f) > 10 * gap * 16, "gap " + gap + " got out to " + corner(f));
        }
    }
}
