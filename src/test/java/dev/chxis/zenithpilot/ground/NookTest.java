package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The portal closed in against those that walk. They only hit what their eyes see. */
class NookTest {
    /** A cave with a portal in the middle of it. */
    private static final class Cave implements Blocks {
        final Map<Cell, Kind> put = new HashMap<>();
        final int wide, high;

        Cave(int wide, int high) {
            this.wide = wide;
            this.high = high;
            for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) put.put(new Cell(x, y, 0), x < 0 || x > 1 || y < 0 || y > 2 ? Kind.OBSIDIAN : Kind.PORTAL);
        }

        @Override public Kind at(int x, int y, int z) { return put.getOrDefault(new Cell(x, y, z), y < 0 || y >= high || Math.abs(z) > wide || Math.abs(x) > 12 ? Kind.GROUND : Kind.AIR); }
        @Override public int top(int x, int z) { return 200; }
        void close(Nook n) { for (Cell c : n.walls()) if (at(c) == Kind.AIR) put.put(c, Kind.BLOCK); }
    }

    /** From where anything that tall can stand near enough to hit it. */
    private static String seen(Cave w, List<Cell> inside, double eyes) {
        for (Cell in : inside) for (double x = -8.033; x < 9; x += 0.25) for (double z = -w.wide + 0.3; z <= w.wide + 0.7; z += 0.2) {
            boolean stands = true;
            for (int i = 0; i < 4; i++) for (int up = 0; up < 2; up++) {
                Cell c = Cell.at(x + (i < 2 ? -0.3 : 0.3), up, z + (i % 2 == 0 ? -0.3 : 0.3));
                stands &= w.at(c) == Kind.AIR && !inside.contains(c) && !inside.contains(c.up(-1));
            }
            if (!stands) continue;
            double dx = in.middleX() - x, dy = in.y() + 1.62 - eyes, dz = in.middleZ() - z;
            if (Math.hypot(dx, dz) > 3) continue;
            int steps = 3000;
            boolean free = true;
            for (int i = 0; i <= steps && free; i++) free = !w.at(Cell.at(x + dx * i / steps, eyes + dy * i / steps, z + dz * i / steps)).full();
            if (free) return String.format("%.2f %.2f sees %s", x, z, in);
        }
        return null;
    }

    private static final Cell FEET = new Cell(0, 0, 0);

    @Test void nothingThatWalksSeesItInThere() {
        Cave w = new Cave(4, 10);
        Nook n = Nook.of(w, FEET, List.of(new Cell(5, 0, 0)));
        assertNotNull(seen(w, List.of(FEET), 1.79));
        assertEquals(5, n.walls().size(), n.walls().toString());
        w.close(n);
        assertTrue(n.closed(w));
        for (double eyes : new double[]{1.19, 1.79, 2.1}) assertNull(seen(w, List.of(FEET, new Cell(1, 0, 0), n.front()), eyes));
        assertEquals(List.of(n.front()), Walk.exits(w, FEET));
    }

    /** So that they can't stand where the walls of a tunnel belong. */
    @Test void takesTheStepsToTheRockInWhenThatIsClose() {
        Cave w = new Cave(2, 10);
        Nook n = Nook.of(w, FEET, List.of(new Cell(5, 0, 0)));
        assertEquals(6, n.walls().size(), n.walls().toString());
        w.close(n);
        int out = n.front().z();
        assertNull(seen(w, List.of(FEET, n.front(), new Cell(0, 0, 2 * out)), 1.79));
        var way = new ArrayList<>(List.of(n.front()));
        for (int i = 2; i < 9; i++) way.add(new Cell(0, 0, out * i));
        assertTrue(n.along(w, way).closed(w));
    }

    @Test void takesTheSideWhereNoneOfThemStands() {
        Cave w = new Cave(2, 10);
        for (int side = -1; side <= 1; side += 2) for (int far = 1; far <= 2; far++) {
            Nook n = Nook.of(w, FEET, List.of(new Cell(0, 0, side * far)));
            assertEquals(new Cell(0, 0, -side), n.front(), side + " " + far);
        }
    }

    @Test void closesOnlyThePortalWhenTheyStandOnBothSides() {
        Cave w = new Cave(4, 10);
        for (int far = 1; far <= 2; far++) {
            Nook n = Nook.of(w, FEET, List.of(new Cell(0, 0, far), new Cell(0, 0, -far)));
            assertTrue(n.shell(w));
            assertEquals(4, n.walls().size(), n.walls().toString());
            assertEquals(0, n.up(w));
        }
        Nook n = Nook.of(w, FEET, List.of(new Cell(0, 0, 2), new Cell(0, 0, -2)));
        w.close(n);
        assertTrue(n.closed(w));
        for (double eyes : new double[]{1.19, 1.79, 2.1}) assertNull(seen(w, List.of(FEET, new Cell(1, 0, 0)), eyes));
    }

    /** Their bodies reach into the next block, and nothing goes there either. */
    @Test void knowsWhatTheyStandInTheWayOf() {
        assertEquals(1, Nook.stands(4.5, 0, 0.5).size());
        assertTrue(Nook.stands(4.5, 0, 0.8).contains(new Cell(4, 0, 1)));
        assertEquals(4, Nook.stands(4.9, 0, 0.8).size());
        Cave w = new Cave(4, 10);
        // Right beside the portal it is in the way of the wall there, a bit further off it isn't.
        for (int side = -1; side <= 1; side += 2) {
            var beside = Nook.stands(0.5, 0, 0.5 + side * 1.4);
            assertTrue(Nook.of(w, FEET, beside).blocked(w, beside));
            var off = Nook.stands(0.5, 0, 0.5 + side * 2.4);
            assertFalse(Nook.of(w, FEET, off).blocked(w, off));
        }
    }

    @Test void beginsWhereTheyComeFrom() {
        Nook n = Nook.of(new Cave(4, 10), FEET, List.of(new Cell(-6, 0, 3)));
        assertTrue(n.walls().getFirst().x() <= 0 && n.walls().getLast().x() > 0, n.walls().toString());
    }

    @Test void goesUpToTheTopOfTheFrameOrNotAtAll() {
        Cave high = new Cave(4, 10), low = new Cave(4, 7);
        assertEquals(4, Nook.of(high, FEET, List.of()).up(high));
        assertEquals(0, Nook.of(low, FEET, List.of()).up(low));
    }

    @Test void nothingSeesItWhileItGoesIntoTheRock() {
        for (int step = -1; step <= 1; step++) {
            Cave w = new Cave(2, 10);
            Nook n = Nook.of(w, FEET, List.of(new Cell(5, 0, 0)));
            w.close(n);
            int out = n.front().z();
            var way = new ArrayList<>(List.of(n.front()));
            for (int i = 2; i < 9; i++) way.add(new Cell(0, i == 2 ? 0 : step, out * i));
            Nook more = n.along(w, way);
            assertNotNull(more, "step " + step);
            w.close(more);
            for (int i = 1; i < way.size(); i++) for (Cell c : Hollow.cells(way.get(i - 1), way.get(i))) w.put.put(c, Kind.AIR);
            assertTrue(more.closed(w), "step " + step);
            for (double eyes : new double[]{1.19, 1.79}) assertNull(seen(w, way, eyes), "step " + step);
        }
    }

    /** Under the floor nobody sees it, and who stands on top of that isn't in there. */
    @Test void goesDownUnderTheCave() {
        Cave w = new Cave(2, 10);
        Nook n = Nook.of(w, FEET, List.of(new Cell(5, 0, 0)));
        w.close(n);
        int out = n.front().z();
        var way = List.of(n.front(), new Cell(0, 0, 2 * out), new Cell(0, -1, 3 * out), new Cell(1, -2, 3 * out), new Cell(2, -3, 3 * out), new Cell(2, -3, 2 * out), new Cell(2, -3, out));
        Nook more = n.along(w, way);
        assertNotNull(more);
        assertEquals(n.walls().size() + 2, more.walls().size(), "on the way down they would see it at the height of the feet");
        w.close(more);
        for (int i = 1; i < way.size(); i++) for (Cell c : Hollow.cells(way.get(i - 1), way.get(i))) w.put.put(c, Kind.AIR);
        assertNull(seen(w, way, 1.79));
        assertFalse(more.in(w, new Cell(2, 0, 2 * out)));
        assertTrue(more.in(w, new Cell(2, -3, 2 * out)));
    }

    @Test void doesNotGoFarThroughTheOpen() {
        Cave w = new Cave(9, 10);
        Nook n = Nook.of(w, FEET, List.of(new Cell(5, 0, 0)));
        w.close(n);
        var way = new ArrayList<>(List.of(n.front()));
        for (int i = 2; i < 14; i++) way.add(new Cell(0, 0, n.front().z() * i));
        assertNull(n.along(w, way));
    }
}
