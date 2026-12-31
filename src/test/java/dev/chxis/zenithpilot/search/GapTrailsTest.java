package dev.chxis.zenithpilot.search;

import dev.chxis.zenithpilot.core.LikelyTrails.Kind;
import dev.chxis.zenithpilot.core.LikelyTrails.Piece;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** All in chunks from a made-up place, with lanes 80 apart that run north and south unless said otherwise. */
class GapTrailsTest {
    private static final int X = 30_000, Z = 11_000, LANE = 80;
    private final Paper paper = new Paper();
    private final GapTrails trails = new GapTrails(paper);

    private static double[] at(double... points) {
        double[] all = new double[points.length];
        for (int i = 0; i < points.length; i++) all[i] = points[i] + (i % 2 == 0 ? X : Z);
        return all;
    }

    private void lanes(int count) { for (int i = 0; i < count; i++) paper.flight(10, at(i * LANE, -400, i * LANE, 400)); }

    private List<Piece> look() throws IOException {
        trails.look(0);
        assertTrue(trails.ready());
        return trails.in("minecraft:overworld", -1e9, -1e9, 1e9, 1e9, 0, 1000);
    }

    private static long count(List<Piece> all, Kind kind) { return all.stream().filter(p -> p.kind() == kind).count(); }

    /** How far a line is from the trail at x, in chunks. */
    private static double off(Piece p, double x, double z) {
        double x1 = p.x1() / 16.0 - X, z1 = p.z1() / 16.0 - Z, x2 = p.x2() / 16.0 - X, z2 = p.z2() / 16.0 - Z;
        return Math.abs(z1 + (x - x1) / (x2 - x1) * (z2 - z1) - z);
    }

    @Test void joinsATrailThatCrossesLanes() throws IOException {
        lanes(5);
        paper.trail(2.5, at(-300, -250, 700, 250));
        List<Piece> all = look();
        assertEquals(4, count(all, Kind.LIKELY), all.toString());
        // And goes a bit further on both sides, where nobody was yet.
        assertEquals(2, count(all, Kind.GOES_ON), all.toString());
        assertEquals(6, all.size());
        for (Piece p : all) for (int end : new int[]{p.x1(), p.x2()}) assertTrue(off(p, end / 16.0 - X, (end / 16.0 - X) / 2 - 100) < 5, p.toString());
        assertEquals(Kind.LIKELY, all.getFirst().kind());
    }

    @Test void twoCrossingTrailsStayApart() throws IOException {
        lanes(5);
        paper.trail(2.5, at(-300, -250, 700, 250)).trail(2.5, at(-300, 200, 700, -200));
        List<Piece> all = look();
        assertEquals(8, count(all, Kind.LIKELY), all.toString());
        for (Piece p : all) {
            double x = (p.x1() + p.x2()) / 32.0 - X;
            assertTrue(Math.min(off(p, x, x / 2 - 100), off(p, x, 80 - x * 0.4)) < 5, p.toString());
        }
    }

    @Test void oldLandFrom112IsNeverJoined() throws IOException {
        lanes(4);
        paper.trail(2.5, at(-300, -250, 700, 250));
        // The same, but the second lane shows a trail from 1.12.
        for (int z = -400; z <= 400; z++) for (int x = 65; x <= 95; x++) if (paper.at(x + X, z + Z) == Squares.OLD) paper.set(x + X, z + Z, Squares.OLD_1_12);
        List<Piece> all = look();
        assertEquals(1, count(all, Kind.LIKELY) + count(all, Kind.MAYBE), all.toString());
        assertTrue(all.stream().allMatch(p -> Math.min(p.x1(), p.x2()) / 16.0 - X > 150), all.toString());
    }

    @Test void nothingAcrossALaneThatDoesNotShowIt() throws IOException {
        lanes(2);
        // Only the second lane saw it, so it ended or turned before the first.
        paper.trail(2.5, at(50, 0, 300, 0));
        List<Piece> all = look();
        assertEquals(0, count(all, Kind.LIKELY) + count(all, Kind.MAYBE), all.toString());
    }

    @Test void marksThatDoNotFitAreNotJoined() throws IOException {
        lanes(2);
        paper.trail(2.5, at(-30, -230, 30, -170)).trail(2.5, at(50, 230, 110, 170));
        assertEquals(List.of(), look());
    }

    @Test void aWidePlaceIsNoTrail() throws IOException {
        lanes(3);
        paper.trail(30, at(-100, 0, 300, 0));
        assertEquals(List.of(), look());
    }

    @Test void saysWhenTwoWaysFit() throws IOException {
        paper.flight(3, at(0, -400, 0, 400)).flight(3, at(LANE, -400, LANE, 400));
        // One goes in, and two come out as far to each side.
        paper.trail(2.5, at(-20, 0, 20, 0)).trail(2.5, at(60, -12, 100, -12)).trail(2.5, at(60, 12, 100, 12));
        List<Piece> all = look();
        assertEquals(0, count(all, Kind.LIKELY), all.toString());
        assertEquals(2, count(all, Kind.EITHER), all.toString());
    }

    @Test void onlyLooksAgainWhereSomethingChanged() throws IOException {
        lanes(3);
        paper.trail(2.5, at(-300, -250, 700, 250));
        paper.flight(10, at(5000, -400, 5000, 400));
        List<Piece> before = look();
        int read = paper.read.get();
        assertEquals(before, look());
        assertEquals(read, paper.read.get());
        // The spiral goes on, and the line that only went further is now a real one.
        paper.flight(10, at(3 * LANE, -400, 3 * LANE, 400)).trail(2.5, at(-300, -250, 700, 250));
        List<Piece> after = look();
        assertTrue(paper.read.get() - read < 60, paper.read.get() - read + " squares read");
        assertEquals(count(before, Kind.LIKELY) + 1, count(after, Kind.LIKELY), after.toString());
        assertEquals(2, count(after, Kind.GOES_ON), after.toString());
        // As if it had looked at everything at once.
        GapTrails anew = new GapTrails(paper);
        anew.look(0);
        assertEquals(java.util.Set.copyOf(after), java.util.Set.copyOf(anew.in("overworld", -1e9, -1e9, 1e9, 1e9, 0, 1000)));
    }

    @Test void onlyWhatIsInTheBox() throws IOException {
        lanes(5);
        paper.trail(2.5, at(-300, -250, 700, 250));
        look();
        double x = (X + 120) * 16, z = (Z - 40) * 16;
        assertEquals(1, trails.in("overworld", x - 100, z - 100, x + 100, z + 100, 0, 1000).size());
        assertEquals(0, trails.in("overworld", x - 100, z - 100, x + 100, z + 100, 5000, 1000).size());
        assertEquals(3, trails.in("overworld", -1e9, -1e9, 1e9, 1e9, 0, 3).size());
        assertEquals(List.of(), trails.in("the_nether", -1e9, -1e9, 1e9, 1e9, 0, 1000));
        assertFalse(new GapTrails(paper).ready());
    }

    /** Straight trails and winding ones all over a big field of lanes. What is likely has to be right nearly always. */
    @Test void likelyMeansLikely() throws IOException {
        lanes(20);
        Random random = new Random(7);
        List<double[]> real = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            double[] line = new double[2 * 12];
            double z = random.nextInt(-350, 350), slope = random.nextDouble(-0.6, 0.6);
            for (int n = 0; n < 12; n++) {
                line[n * 2] = -100 + n * 160;
                line[n * 2 + 1] = z += slope * 160 + (i % 2 == 0 ? 0 : random.nextInt(-60, 60));
            }
            real.add(line);
            paper.trail(2.5, at(line));
        }
        int good = 0, all = 0;
        for (Piece p : look()) {
            if (p.kind() != Kind.LIKELY) continue;
            double x = (p.x1() + p.x2()) / 32.0 - X, z = (p.z1() + p.z2()) / 32.0 - Z, best = 1e9;
            for (double[] line : real) for (int n = 2; n < line.length; n += 2) {
                double t = (x - line[n - 2]) / 160;
                if (t >= 0 && t <= 1) best = Math.min(best, Math.abs(line[n - 1] + t * (line[n + 1] - line[n - 1]) - z));
            }
            all++;
            if (best < 6.25 * 1.5) good++;
        }
        assertTrue(all > 60, all + " likely ones");
        assertTrue(good >= all * 0.9, good + " of " + all);
    }
}
