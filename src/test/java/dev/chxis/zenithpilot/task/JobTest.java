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
            assertEquals(l.share(l.length()), sum / all, 1e-6);
            assertTrue(l.lanesDone() < lanes);
        } while (l.next());
        assertEquals(lanes, l.lane());
        assertEquals(1, l.share(l.length()), 1e-9);
        l.leaveBox();
        assertTrue(l.besideBox() && l.next());
        assertEquals(0, l.lanes());
    }

    private static Legs at(Legs l, int leg) {
        for (int i = 0; i < leg; i++) assertTrue(l.next());
        return l;
    }

    /** With gap 10 the sides are 1, 1, 2, 2, 3, 3, 4, 4 and so on times 160 blocks. */
    @Test void roundsOfASpiralByHand() {
        double g = 160;
        for (int side = 0; side < 4; side++) {
            assertEquals(6 * g, at(Legs.spiral(START, 90, 10), side).round(), 1e-6, "first round, side " + side);
            assertEquals(14 * g, at(Legs.spiral(START, 90, 10), side).nextRound(), 1e-6);
            // Round 3: 5, 5, 6 and 6.
            assertEquals(22 * g, at(Legs.spiral(START, 0, 10), 8 + side).round(), 1e-6, "third round, side " + side);
            assertEquals(30 * g, at(Legs.spiral(START, 0, 10), 8 + side).nextRound(), 1e-6);
        }
        // In the middle of the second side of round 3: half of 5, and then 6 and 6.
        Legs l = at(Legs.spiral(START, 0, 10), 9);
        assertEquals(2.5 * g, l.left(2.5 * g), 1e-6);
        assertEquals(14.5 * g, l.roundLeft(2.5 * g), 1e-6);
        assertEquals((1 + 1 + 2 + 2 + 3 + 3 + 4 + 4 + 5) * g, l.flown(), 1e-6);
        // Not past the line yet.
        assertEquals(5 * g, l.left(-100), 1e-6);
    }

    /** Six rounds reach 960 blocks out, and with half a gap of 80 that is 1040. The last side of round 6 is only seen with the next one. */
    @Test void howLongUntilASpiralIsFurtherOut() {
        double g = 160, all = 0;
        for (int i = 0; i <= 24; i++) all += (i / 2 + 1) * g;
        double[] further = Legs.spiral(START, 0, 10).further();
        assertEquals(1000, further[0]);
        assertEquals(all - g, further[1], 1e-6, "without the side it is on");
        assertEquals(1000, at(Legs.spiral(START, 0, 10), 24).further()[0]);
        assertEquals(0, at(Legs.spiral(START, 0, 10), 24).further()[1], 1e-6);
        assertEquals(2000, at(Legs.spiral(START, 0, 10), 25).further()[0]);
        assertEquals(5000, at(Legs.spiral(START, 0, 10), 60).further()[0]);
    }

    @Test void lanesByHand() {
        // 2000 long, and 160 to the next one.
        Legs l = Legs.lanes(START, 0, 10, 2000);
        assertEquals(2160, l.laneAndTurn(), 1e-6);
        assertEquals(1500, l.left(500), 1e-6);
        l.next();
        assertTrue(l.turning());
        assertEquals(2160, l.laneAndTurn(), 1e-6);
        assertEquals(2000, l.flown(), 1e-6);
        l.next();
        assertEquals(2160, l.flown(), 1e-6);
        assertEquals(false, l.turning());
    }

    /** 100 by 30 chunks with gap 10: lanes start 80 - 64 blocks from the edge, and there are three. */
    @Test void theLastLaneOfABoxByHand() {
        Legs l = Legs.box(Box.of(0, 0, 99, 29), new Vec2(-100, -100), 10);
        double lane = 1600 - 2 * 16;
        assertEquals(3, l.lanes());
        assertEquals(lane + 160, l.laneAndTurn(), 1e-6);
        at(l, 4);
        assertEquals(3, l.lane());
        assertEquals(lane, l.laneAndTurn(), 1e-6, "there is no turn after the last");
        assertEquals(2 * (lane + 160), l.flown(), 1e-6);
        assertEquals(0, l.after());
        assertEquals(100 * 30, l.chunks(l.length()), 1e-6);
        assertEquals(100 * 20 + 50 * 10, l.chunks(l.length() / 2), 1e-6);
    }

    /** Then the sides before are no longer known, so nothing is told. */
    @Test void aChangedGapLeavesOutWhatWasFlown() {
        Legs l = at(Legs.spiral(START, 0, 10), 5);
        l.setGap(20, 10);
        at(l, 2);
        assertTrue(Double.isNaN(l.flown()));
        double sum = 0;
        Legs c = Legs.spiral(START, 0, 10);
        at(c, 8);
        for (int i = 0; i < 4; i++) {
            sum += c.length();
            c.next();
        }
        assertEquals(sum, at(Legs.spiral(START, 0, 10), 8).round(), 1e-6);
    }
}
