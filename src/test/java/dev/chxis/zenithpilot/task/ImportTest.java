package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import dev.chxis.stashfinder.flight.Heading;
import dev.chxis.stashfinder.flight.OldFlight;
import dev.chxis.stashfinder.flight.Pattern;
import dev.chxis.zenithpilot.core.Tasks.Answer;
import dev.chxis.zenithpilot.core.WorldMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** Patterns that were begun with Chxis Tools and are flown on here. */
class ImportTest {
    private static final Vec2 START = new Vec2(1234.5, -987.25);

    @TempDir Path folder;
    private final List<Throwable> problems = new CopyOnWriteArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(e));
    private final WorldMap map = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) { return Age.UNKNOWN; }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
    };
    private Sim sim;

    @AfterEach void written() {
        disk.awaitDone();
        assertEquals(List.of(), problems);
    }

    private Path file() { return folder.resolve("import-pattern.json"); }

    private FlightTasks tasks() throws IOException {
        disk.awaitDone();
        Link link = new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return false; }
        };
        FlightTasks t = new FlightTasks(folder, sim, map, link, (ping, tone, title, text, d, x, z) -> { }, f -> { }, disk);
        t.begin();
        return t;
    }

    /** Flies the old way until part of a leg is done, saves, and moves the account away. */
    private OldFlight flyOld(Pattern p, Box box, Vec2 from, long legs, double part) throws IOException {
        sim = new Sim(from.x(), from.z(), 10);
        sim.view = (p.gapChunks() + 1) / 2;
        Sim before = sim;
        OldFlight old = new OldFlight(p, box, from, () -> before.yaw);
        sim.follow(old);
        for (long t = 0; old.leg() < legs || old.leg() == legs && old.progress() < part * p.length(legs); t++) {
            assertTrue(t < 3_000_000, "the old one never got there");
            sim.tick();
        }
        old.save(file());
        sim = new Sim(before.x - 700, before.z + 1900, 200);
        sim.view = before.view;
        sim.remember(before);
        return old;
    }

    private FlightTasks importIt(OldFlight old, int gap) throws IOException {
        byte[] was = Files.readAllBytes(file());
        FlightTasks t = tasks();
        Answer a = t.importPattern();
        assertTrue(a.ok(), a.text());
        assertTrue(a.text().contains("gap " + gap + ","), a.text());
        assertTrue(a.text().contains(Flight.text(old.spot())), a.text());
        assertArrayEquals(was, Files.readAllBytes(file()));
        return t;
    }

    /** Every line from here on is where the old one would be. */
    private static void sameLines(Pattern p, Box box, long leg, long last) {
        Legs l = Legs.of(p, box, leg);
        assertNotNull(l);
        assertEquals(leg, l.leg());
        for (long i = leg; i <= last; i++) {
            assertEquals(0, l.start().distance(p.corner(i)), 1e-6, "leg " + i);
            assertEquals(0, l.end().distance(p.corner(i + 1)), 1e-6, "leg " + i);
            assertEquals(i < last || box == null, l.next(), "leg " + i);
        }
    }

    /** Leg as the account flies it. */
    private long leg() {
        SavedTask s = new SavedTask();
        ((Flight) sim.course).store(s);
        return s.legs.leg();
    }

    private void flyTo(long leg) {
        for (long t = 0; leg() < leg; t += 20) {
            assertTrue(t < 3_000_000, "never got to leg " + leg);
            sim.fly(20);
        }
    }

    private void sawAll(Vec2 a, Vec2 b) { assertEquals(0, missing(a, b), "chunks missed"); }

    private int missing(Vec2 a, Vec2 b) {
        int missing = 0;
        for (int x = chunk(Math.min(a.x(), b.x())); x <= chunk(Math.max(a.x(), b.x())); x++) {
            for (int z = chunk(Math.min(a.z(), b.z())); z <= chunk(Math.max(a.z(), b.z())); z++) if (!sim.saw(x, z)) missing++;
        }
        return missing;
    }
    private static int chunk(double v) { return (int) Math.floor(v / 16); }

    @Test void spiralsGoOnOnTheSameLines() throws IOException {
        for (boolean right : new boolean[]{true, false}) for (Heading first : Heading.values()) for (int[] c : new int[][]{{79, 6}, {79, 13}, {11, 40}, {6, 121}}) {
            Pattern p = new Pattern(Pattern.Kind.SPIRAL, START, c[0], 10_000, first, right);
            OldFlight old = flyOld(p, null, START, c[1], 0.4);
            sameLines(p, null, old.leg(), old.leg() + 200);
            // With a gap of 6 the first turns are too tight to fly, so Chxis Tools itself misses a few chunks at the start.
            int before = missing(p.corner(c[1] - 4), p.corner(c[1] - 2));
            if (c[0] > 6) assertEquals(0, before);
            importIt(old, c[0]);
            sim.fly(20);
            assertTrue(sim.course.describe().startsWith("Flying back to " + Flight.text(old.spot())), sim.course.describe());
            flyTo(c[1] + 9);
            // The last whole round, from one corner to the opposite one.
            assertEquals(before, missing(p.corner(c[1] + 4), p.corner(c[1] + 6)), "chunks missed");
        }
    }

    @Test void lanesGoOnOnTheSameLines() throws IOException {
        for (boolean right : new boolean[]{true, false}) for (Heading first : Heading.values()) for (int[] c : new int[][]{{79, 4}, {79, 5}, {12, 30}}) {
            Pattern p = new Pattern(Pattern.Kind.BACK_AND_FORTH, START, c[0], 7001, first, right);
            OldFlight old = flyOld(p, null, START, c[1], 0.6);
            sameLines(p, null, old.leg(), old.leg() + 200);
            importIt(old, c[0]);
            flyTo(c[1] + 6);
            sawAll(p.start(), p.corner((c[1] + 6) / 2 * 2 - 1));
        }
    }

    @Test void boxesGoOnOnTheSameLinesUntilTheyAreDone() throws IOException {
        // The four corners give all directions and both turning sides.
        for (int[] size : new int[][]{{420, 300}, {150, 333}}) for (int dx : new int[]{-1, 1}) for (int dz : new int[]{-1, 1}) for (int gap : new int[]{79, 17}) {
            Box box = Box.of(-37, 21, -38 + size[0], 20 + size[1]);
            Vec2 from = new Vec2(1500 + dx * 9000, 2500 + dz * 9000);
            Pattern p = OldFlight.pattern(box, from, gap);
            long legs = OldFlight.legs(box, gap);
            for (long part : new long[]{0, legs / 2, legs - 1}) {
                OldFlight old = flyOld(p, box, from, part, 0.5);
                sameLines(p, box, old.leg(), legs - 1);
                importIt(old, gap);
                PatternFlight f = (PatternFlight) sim.course;
                for (int t = 0; !f.isDone(); t++) {
                    assertTrue(t < 1_000_000, "never done");
                    sim.tick();
                }
                sawAll(new Vec2(box.left() * 16, box.top() * 16), new Vec2(box.right() * 16, box.bottom() * 16));
            }
        }
    }

    @Test void aSearchedBoxGoesOnBesideItself() throws IOException {
        Box box = Box.of(0, 0, 200, 100);
        Pattern p = OldFlight.pattern(box, new Vec2(0, 0), 15);
        long legs = OldFlight.legs(box, 15);
        OldFlight old = flyOld(p, box, new Vec2(0, 0), legs + 1, 0.3);
        FlightTasks t = importIt(old, 15);
        assertTrue(t.describe().startsWith("Lanes, lane "), t.describe());
        Legs l = Legs.of(p, box, old.leg());
        for (long i = old.leg(); i < legs + 20; i++, l.next()) assertEquals(0, l.end().distance(p.corner(i + 1)), 1e-6);
    }

    @Test void aGapChangeAfterwardsLeavesNoHole() throws IOException {
        Box box = Box.of(0, 0, 300, 200);
        OldFlight old = flyOld(OldFlight.pattern(box, new Vec2(0, 0), 29), box, new Vec2(0, 0), 4, 0.5);
        FlightTasks t = importIt(old, 29);
        sim.fly(3000);
        t.gap(13);
        PatternFlight f = (PatternFlight) sim.course;
        for (int i = 0; !f.isDone(); i++) {
            assertTrue(i < 1_000_000, "never done");
            sim.tick();
        }
        sawAll(new Vec2(0, 0), new Vec2(4800, 3200));
    }

    @Test void theOldTaskIsKeptAndPauseStays() throws IOException {
        OldFlight old = flyOld(new Pattern(Pattern.Kind.SPIRAL, START, 20, 1, Heading.EAST, false), null, START, 5, 0.5);
        FlightTasks t = tasks();
        t.lanes(500, 600, 8, 100, 0);
        t.pause();
        String lanes = t.describe();
        Answer a = t.importPattern();
        assertTrue(a.ok() && a.text().contains("task-before-import-") && a.text().contains("paused"), a.text());
        assertTrue(sim.paused);
        // Also after a restart in between.
        t = tasks();
        assertTrue(t.describe().contains("Spiral, lane 6, gap 20"), t.describe());
        t.resume();
        sim.fly(20);
        assertTrue(t.describe().startsWith("Flying back to " + Flight.text(old.spot())), t.describe());

        disk.awaitDone();
        try (var files = Files.list(folder)) {
            Path kept = files.filter(f -> f.getFileName().toString().startsWith("task-before-import-")).findFirst().orElseThrow();
            Files.copy(kept, folder.resolve("task.json"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        assertEquals(lanes, tasks().describe());
    }

    @Test void saysWhatCannotBeCarriedOver() throws IOException {
        sim = new Sim(0, 0, 0);
        FlightTasks t = tasks();
        t.spiral(Double.NaN, Double.NaN, 9);
        String before = t.describe();
        refused(t, "There is no import-pattern.json");
        OldFlight.saveUnmeasured(Box.of(1, 2, 30, 40), file());
        refused(t, "pilot box 16 32 495 655");
        for (String bad : List.of("", "[]", "{\"version\":1", "{\"version\":1}")) {
            Files.writeString(file(), bad);
            refused(t, "damaged");
            assertEquals(bad, Files.readString(file()));
        }
        String good = "{\"version\":1,\"pattern\":{\"kind\":\"SPIRAL\",\"start\":{\"x\":0,\"z\":0},\"gapChunks\":10,\"laneLength\":1,\"first\":\"NORTH\",\"right\":true},\"leg\":0,\"spot\":{\"x\":0,\"z\":-20}}";
        Files.writeString(file(), good.replace("\"version\":1", "\"version\":2"));
        refused(t, "version 2");
        Files.writeString(file(), good.replace("SPIRAL", "ZIGZAG"));
        refused(t, "make no sense");
        Files.writeString(file(), good.replace("-20", "-9000"));
        refused(t, "isn't on lane 1");
        Files.writeString(file(), good.replace("\"leg\":0", "\"leg\":9000000000000"));
        refused(t, "can't be made the same");
        assertEquals(before, t.describe());
        Files.writeString(file(), good);
        assertTrue(t.importPattern().ok());
    }

    private static void refused(FlightTasks t, String why) {
        Answer a = t.importPattern();
        assertFalse(a.ok());
        assertTrue(a.text().contains(why), a.text());
    }
}
