package dev.chxis.zenithpilot.search;

import dev.chxis.zenithpilot.core.Leads.Kind;
import dev.chxis.zenithpilot.core.Leads.Lead;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuggestionsTest {
    /** Far from 0, 0 and from the highways, in chunks. */
    private static final int X = 30_000, Z = 11_000;
    @TempDir Path folder;
    private final Paper paper = new Paper();

    private Suggestions suggestions() throws IOException {
        Suggestions all = new Suggestions(folder, paper);
        assertFalse(all.ready());
        all.look(0);
        assertTrue(all.ready());
        return all;
    }

    private List<Lead> leads() throws IOException { return suggestions().best("minecraft:overworld", Double.NaN, Double.NaN, 100); }

    private static double[] at(double... points) {
        double[] all = new double[points.length];
        for (int i = 0; i < points.length; i++) all[i] = points[i] + (i % 2 == 0 ? X : Z);
        return all;
    }

    private static void near(Lead lead, double x, double z, double chunks) {
        double far = Math.hypot(lead.x() / 16.0 - X - x, lead.z() / 16.0 - Z - z);
        assertTrue(far <= chunks, far + " chunks away: " + lead.why());
    }

    @Test void aStraightTrailGoesOnIntoTheUnseen() throws IOException {
        paper.flight(10, at(0, 0, 200, 0)).trail(2.5, at(20, 0, 500, 0));
        List<Lead> all = leads();
        assertEquals(1, all.size(), all.toString());
        Lead lead = all.getFirst();
        near(lead, 210, 0, 3);
        assertEquals(Kind.TRAIL, lead.kind());
        assertEquals(-90, lead.yaw(), 3);
        assertTrue(lead.good());
        assertTrue(Double.isNaN(lead.away()));
        assertTrue(lead.why().contains("goes out east"), lead.why());
    }

    @Test void nothingBesideATrailThatWasFollowed() throws IOException {
        // It turns a few times, and at times we flew so far beside it that it lies on the edge of what we saw.
        paper.flight(9, at(0, 0, 150, 7, 300, -7, 450, 7, 450, 200, 300, 260, 300, 400)).trail(2.5, at(5, 0, 450, 0, 450, 200, 300, 262, 300, 395));
        assertEquals(List.of(), leads());
    }

    @Test void aTrailThatOnlyCrossesIsOneSuggestion() throws IOException {
        paper.flight(10, at(0, -300, 0, 300)).trail(2.5, at(5, -290, 0, 0, 0, 290)).trail(2.5, at(-400, -250, 400, 150));
        List<Lead> all = leads();
        assertEquals(1, all.size(), all.toString());
        near(all.getFirst(), 0, -50, 14);
        assertTrue(all.getFirst().why().contains("the other way too"), all.getFirst().why());
    }

    @Test void acrossLanesOnlyTheOutermostEndsCount() throws IOException {
        for (int lane = 0; lane < 5; lane++) paper.flight(10, at(lane * 60, -400, lane * 60, 400));
        paper.trail(2.5, at(-600, -500, 700, 525));
        List<Lead> all = leads();
        assertEquals(2, all.size(), all.toString());
        for (Lead lead : all) {
            near(lead, 120, 62, 180);
            assertTrue(Math.abs(lead.x() / 16.0 - X - 120) > 120, "In between: " + lead);
        }
    }

    @Test void aZigzagIsLessCertain() throws IOException {
        double[] legs = at(80, 0, 0, 0, 0, 40, 80, 40, 80, 80, 0, 80, 0, 120, 80, 120, 80, 160, 0, 160, 0, 200, 40, 200);
        double[] on = legs.clone();
        on[on.length - 2] += 200;
        paper.flight(9, legs).trail(2.5, on);
        // Its beginning is hidden, so only the other end is open.
        for (int x = -12; x < 12; x++) for (int z = -12; z < 12; z++) paper.set(X + 80 + x, Z + z, Squares.NEW);
        List<Lead> all = leads();
        assertEquals(1, all.size(), all.toString());
        near(all.getFirst(), 49, 200, 4);
        assertFalse(all.getFirst().good());
        assertTrue(all.getFirst().why().contains("zigzags"), all.getFirst().why());
    }

    @Test void aWidePatchButNoCrossing() throws IOException {
        paper.flight(10, at(0, -200, 0, 200)).flight(10, at(-200, 0, 200, 0)).trail(2.5, at(0, -190, 0, 190)).trail(2.5, at(-190, 0, 190, 0));
        assertEquals(List.of(), leads());
        paper.flight(22, at(1000, 0, 1040, 0)).flight(10, at(1000, 0, 1000, 200)).trail(18, at(1010, -10, 1060, -10));
        List<Lead> all = leads();
        assertEquals(1, all.size(), all.toString());
        assertEquals(Kind.PATCH, all.getFirst().kind());
        near(all.getFirst(), 1028, -8, 12);
    }

    @Test void aTurnJustOutsideOfWhatWeSaw() throws IOException {
        // We cut the corner, and followed it on both sides.
        paper.flight(9, at(0, 0, 100, 0, 140, 40, 140, 150)).trail(2.5, at(5, 0, 140, 0, 140, 145));
        assertEquals(List.of(), leads());
    }

    @Test void aSearchOfSomeoneElseCountsLess() throws IOException {
        paper.flight(10, at(0, -100, 0, 700));
        for (int i = 0; i < 12; i++) paper.trail(2.5, at(-300, i * 40, 300, i * 40));
        List<Lead> all = leads();
        assertEquals(1, all.size(), all.toString());
        assertFalse(all.getFirst().good());
        assertTrue(all.getFirst().why().contains("someone's search"), all.getFirst().why());
    }

    @Test void highwaysAndTheMiddleCountLess() {
        Spot far = new Spot(30_000, 11_000, 1, 0, 5, 200, 256, 1, 0, 0, 0.2, false);
        Spot highway = new Spot(30_000, 3, 1, 0, 5, 200, 256, 1, 0, 0, 0.2, false);
        Spot middle = new Spot(300, 110, 1, 0, 5, 200, 256, 1, 0, 0, 0.2, false);
        Spot inwards = new Spot(30_000, 11_000, -1, 0, 5, 200, 256, 1, 0, 0, 0.2, false);
        int best = Score.of(far, false, false, 1);
        assertTrue(best >= Score.GOOD);
        assertTrue(Score.of(highway, false, false, 1) < Score.GOOD);
        assertTrue(Score.of(middle, false, false, 1) < Score.of(inwards, false, false, 1));
        assertTrue(Score.of(inwards, false, false, 1) < best);
        // Leaving the highway is as good as any.
        assertTrue(Score.of(new Spot(30_000, 12, 0, 1, 5, 200, 256, 1, 0, 0, 0.2, false), false, false, 1) >= Score.GOOD);
    }

    @Test void nearerIsBetterAndWhereItIsDoesntCount() throws IOException {
        paper.flight(10, at(0, 0, 200, 0)).trail(2.5, at(20, 0, 500, 0));
        paper.flight(10, at(0, 3000, 200, 3000)).trail(2.5, at(20, 3000, 500, 3000));
        Suggestions all = suggestions();
        double x = (X + 200) * 16;
        List<Lead> best = all.best("overworld", x, (Z + 2900) * 16, 100);
        assertEquals(2, best.size());
        near(best.getFirst(), 210, 3000, 3);
        assertEquals(1600, best.getFirst().away(), 200);
        near(all.best("overworld", x, Z * 16, 100).getFirst(), 210, 3000, 3);
        assertEquals(1, all.best("overworld", x, Z * 16, 100).size());
        assertEquals(1, all.best("overworld", Double.NaN, Double.NaN, 1).size());
        assertEquals(List.of(), all.best("the_nether", x, Z * 16, 100));
    }

    @Test void hiddenOnesStayHidden() throws IOException {
        paper.flight(10, at(0, 0, 200, 0)).trail(2.5, at(20, 0, 500, 0));
        Suggestions all = suggestions();
        assertFalse(all.hide("something").ok());
        assertTrue(all.hide(all.best("overworld", Double.NaN, Double.NaN, 9).getFirst().id()).ok());
        assertEquals(List.of(), all.best("overworld", Double.NaN, Double.NaN, 9));
        // After a restart, and when a little more of the same trail was seen.
        paper.flight(10, at(200, 0, 230, 0)).trail(2.5, at(20, 0, 500, 0));
        assertEquals(List.of(), leads());
        Suggestions again = suggestions();
        assertEquals(1, again.hidden());
        assertTrue(again.showHidden().ok());
        assertEquals(1, leads().size());
        Files.writeString(folder.resolve("hidden-suggestions.json"), "[{");
        assertEquals(1, leads().size());
    }

    @Test void onlyWhatChangedIsReadAgain() throws IOException {
        for (int i = 0; i < 12; i++) paper.flight(10, at(0, i * 2000, 700, i * 2000)).trail(2.5, at(20, i * 2000, 900, i * 2000));
        Suggestions all = suggestions();
        int first = paper.read.getAndSet(0);
        all.look(0);
        assertEquals(0, paper.read.get());
        paper.flight(10, at(700, 0, 720, 0)).trail(2.5, at(20, 0, 900, 0));
        all.look(0);
        assertTrue(paper.read.get() > 0 && paper.read.get() < first / 2, paper.read.get() + " of " + first);
        near(all.best("overworld", (X + 700) * 16, (Z + 100) * 16, 9).getFirst(), 730, 0, 3);
    }
}
