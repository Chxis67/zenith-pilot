package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the website shows as searched is what was flown past, and nothing else. */
class JobTest {
    private static final Vec2 START = new Vec2(1000, -500);

    private static boolean inside(List<double[]> areas, double x, double z) {
        for (double[] p : areas) {
            boolean in = false;
            for (int i = 0, j = 6; i < 8; j = i, i += 2) {
                if (p[i + 1] > z != p[j + 1] > z && x < (p[j] - p[i]) * (z - p[i + 1]) / (p[j + 1] - p[i + 1]) + p[i]) in = !in;
            }
            if (in) return true;
        }
        return false;
    }

    /** Flies some legs and a part of the next. */
    private static void compare(Legs legs, int whole, double part, double side) {
        List<Vec2> flown = new ArrayList<>();
        for (int i = 0; i <= whole; i++) {
            double to = i == whole ? legs.length() * part : legs.length();
            for (double d = 0; d < to; d += 20) flown.add(legs.point(d));
            flown.add(legs.point(to));
            if (i < whole) assertTrue(legs.next());
        }
        List<double[]> areas = legs.searched(legs.length() * part);
        for (double x = -3000; x < 3000; x += 37) for (double z = -3000; z < 3000; z += 41) {
            double px = START.x() + x, pz = START.z() + z, least = Double.MAX_VALUE;
            for (Vec2 v : flown) least = Math.min(least, Math.max(Math.abs(v.x() - px), Math.abs(v.z() - pz)));
            if (Math.abs(least - side) < 21) continue; // on the edge
            assertEquals(least < side, inside(areas, px, pz), "leg " + whole + " at " + x + ", " + z);
        }
    }

    @Test void aSpiralIsSearchedWhereItFlew() {
        for (int yaw : new int[]{0, 90, 180, -90}) for (int whole = 0; whole < 7; whole++) compare(Legs.spiral(START, yaw, 20), whole, 0.4, 160);
    }

    @Test void lanesAreSearchedWhereTheyWere() {
        for (int yaw : new int[]{0, 90}) for (int whole : new int[]{0, 2, 4}) {
            Legs l = Legs.lanes(START, yaw, 20, 2000);
            for (int i = 0; i < whole; i++) l.next();
            List<double[]> areas = l.searched(l.length() / 2);
            Vec2 here = l.point(l.length() / 4), ahead = l.point(l.length() * 0.75);
            assertTrue(inside(areas, here.x(), here.z()));
            assertEquals(false, inside(areas, ahead.x(), ahead.z()));
            assertEquals(whole > 0, inside(areas, l.origin().x() + 1, l.origin().z() + 1) && areas.size() == 2);
            assertEquals(whole / 2, l.lanesDone());
        }
    }

    /** The filled part of a box is as big as the share that is told in percent. */
    @Test void aBoxIsFilledAsFarAsItSays() {
        Legs l = Legs.box(Box.of(-40, 10, 160, 90), new Vec2(-5000, -5000), 13);
        double[] box = l.outline();
        double all = Math.abs((box[4] - box[0]) * (box[5] - box[1]));
        assertEquals(201 * 16 * 81 * 16, all);
        long lanes = l.lanes();
        do {
            double sum = 0;
            for (double[] p : l.searched(l.length())) sum += Math.abs((p[4] - p[0]) * (p[5] - p[1]));
            assertEquals(l.share(l.length()), sum / all, 0.03);
            assertTrue(l.lanesDone() < lanes);
        } while (l.next());
        assertEquals(lanes, l.lane());
        assertEquals(1, l.share(l.length()), 1e-9);
        l.leaveBox();
        assertTrue(l.besideBox() && l.next());
        assertEquals(0, l.lanes());
    }
}
