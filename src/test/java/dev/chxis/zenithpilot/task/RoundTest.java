package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.Tasks.After;
import dev.chxis.zenithpilot.core.WorldMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RoundTest {
    private static final double HERE = Double.NaN;
    @TempDir Path folder;
    private final List<String> problems = new ArrayList<>(), news = new ArrayList<>(), around = new ArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(text));
    private Sim sim = new Sim(1000, 2000, 90);
    private boolean on = true, stranger, trail;

    private final SkipTest.Ground known = new SkipTest.Ground();
    private final WorldMap map = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) { return trail && z >= 121 && z < 129 && x > -900 ? Age.OLD : Age.NEW; }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
        @Override public Seen seen(String dimension, int months) { return known; }
    };

    @AfterEach void written() { disk.awaitDone(); }

    private FlightTasks tasks() throws IOException {
        disk.awaitDone();
        Link link = new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return Math.max(Math.abs(x - (int) Math.floor(sim.x / 16)), Math.abs(z - (int) Math.floor(sim.z / 16))) <= sim.view; }
            @Override public boolean strangerNear() { return stranger; }
        };
        FlightTasks t = new FlightTasks(folder, sim, map, link, (ping, tone, title, text, dim, x, z) -> news.add(title), f -> { }, disk);
        t.rounds(() -> on, is -> on = is, (f, whole) -> around.add(f.title() + " " + whole));
        t.begin();
        return t;
    }

    private void fly(FlightTasks t, int seconds) {
        for (int s = 0; s < seconds; s++) {
            sim.fly(20);
            t.tick();
        }
    }

    /** As it is reported: a while after it was passed. */
    private Find find(double x, double z) { return new Find(5, "minecraft:overworld", (int) x, 60, (int) z, "Stash", "why", false); }

    private void sawAllOf(Find f, int far) {
        for (int dx = -far; dx <= far; dx++) for (int dz = -far; dz <= far; dz++) assertTrue(sim.saw((f.x() >> 4) + dx, (f.z() >> 4) + dz), dx + " " + dz);
    }

    /** @return how long it took, in seconds */
    private int roundBegunAndDone(FlightTasks t) {
        int n = 0;
        while (t.round() == null && n++ < 5) fly(t, 1);
        assertNotNull(t.round());
        for (n = 0; t.round() != null; n++) {
            assertTrue(n < 300, t.describe());
            fly(t, 1);
        }
        // What came last is looked at a bit later.
        fly(t, 9);
        return n;
    }

    @Test void aSpiralHasNoHoleAfterwards() throws IOException {
        for (int view : new int[]{4, 6, 9}) for (double[] beside : new double[][]{{300, 60}, {250, -70}, {500, 0}, {60, 90}}) {
            folder = Files.createTempDirectory(folder, "one");
            sim = new Sim(1000, 2000, 90);
            sim.view = view;
            around.clear();
            FlightTasks t = tasks();
            int gap = 2 * view - 2;
            t.spiral(HERE, HERE, gap);
            fly(t, 400);
            double r = Math.toRadians(sim.yaw);
            Find f = find(sim.x + Math.sin(r) * beside[0] + Math.cos(r) * beside[1], sim.z - Math.cos(r) * beside[0] + Math.sin(r) * beside[1]);
            String before = t.describe();
            t.found(f);
            int took = roundBegunAndDone(t);
            assertTrue(took < 150, took + " s");
            // A find reaches ten chunks at most. With a very short view the corners can stay unseen.
            sawAllOf(f, view < 6 ? 6 : 10);
            // Close to it, so all the same one.
            t.found(f);
            t.found(find(f.x() + 200, f.z()));
            fly(t, 2);
            assertNull(t.round());
            fly(t, 900);
            assertTrue(t.describe().startsWith("Spiral") && before.startsWith("Spiral"), t.describe());
            assertEquals(List.of(), around.stream().filter(a -> !a.equals("Stash true")).toList());
            int out = (int) Math.hypot(sim.x - 1000, sim.z - 2000) / 16 / 2;
            for (int x = -out / 2; x <= out / 2; x++) for (int z = -out / 2; z <= out / 2; z++) assertTrue(sim.saw(62 + x, 125 + z), view + ": " + x + " " + z);
        }
    }

    /** Around finds while it searches a box, also one that leaves out land, and nothing of the box is missed. */
    @Test void aBoxHasNoHoleAfterwards() throws IOException {
        for (boolean all : new boolean[]{true, false}) for (int[] patch : new int[][]{{40, 0, 79, 49}, {0, 20, 69, 49}, {50, 15, 79, 30}}) {
            folder = Files.createTempDirectory(folder, "box");
            sim = new Sim(-300, -300, 90);
            around.clear();
            known.squares.clear();
            known.patch(patch[0], patch[1], patch[2], patch[3]);
            FlightTasks t = tasks();
            assertTrue(t.box(0, 0, 119 * 16 + 15, 49 * 16 + 15, 10, all).ok());
            int seconds = 0;
            for (; t.describe().contains("Box") && !news.contains("Box done") && seconds < 3000 && !over(t); seconds++) {
                fly(t, 1);
                int cx = (int) Math.floor(sim.x / 16), cz = (int) Math.floor(sim.z / 16);
                known.patch(cx - sim.view, cz - sim.view, cx + sim.view, cz + sim.view);
                if (seconds % 97 == 60 && t.round() == null) {
                    double r = Math.toRadians(sim.yaw);
                    t.found(find(sim.x + Math.sin(r) * 250 + Math.cos(r) * 60, sim.z - Math.cos(r) * 250 + Math.sin(r) * 60));
                }
            }
            String what = all + " " + java.util.Arrays.toString(patch) + " " + seconds + " s, " + around.size() + " rounds, " + t.describe();
            assertTrue(seconds < 3000 && around.size() >= 2, what);
            for (int x = 0; x < 120; x++) for (int z = 0; z < 50; z++) {
                boolean before = !all && x >= patch[0] && x <= patch[2] && z >= patch[1] && z <= patch[3];
                assertTrue(before || sim.saw(x, z), what + ": " + x + " " + z);
            }
            news.clear();
        }
    }

    /** It goes on with lanes beside the box when that is done. */
    private static boolean over(FlightTasks t) { return t.describe().contains("beside") || t.describe().startsWith("Lane"); }

    @Test void straightOnComesBackToItsLine() throws IOException {
        FlightTasks t = tasks();
        t.flyTo(0, 2000, After.STRAIGHT);
        fly(t, 100);
        double z = sim.z, x = sim.x;
        t.found(find(x + 300, z + 90));
        fly(t, 1);
        assertEquals("Flying once around the stash at X " + (int) (x + 300) + ", Z " + Math.round(Math.floor(z + 90)), t.round());
        assertTrue(t.plan(50).length > 20);
        roundBegunAndDone(t);
        assertEquals(List.of("Stash true"), around);
        assertEquals(z, sim.z, 15);
        assertTrue(sim.x < x && sim.x > x - 900, x + " " + sim.x);
        fly(t, 60);
        assertEquals(z, sim.z, 15);
        // Without any task it is the same.
        t = new FlightTasks(Files.createDirectories(folder.resolve("none")), sim, map, new ZenithLinkless(), (ping, tone, title, text, dim, a, b) -> { }, f -> { }, disk);
        t.rounds(() -> true, is -> { }, (f, whole) -> { });
        sim.course = null;
        z = sim.z;
        fly(t, 2);
        t.found(find(sim.x + 200, sim.z - 50));
        roundBegunAndDone(t);
        assertNull(sim.course);
        assertEquals(z, sim.z, 20);
        // Through a portal, or dead: the round is over.
        t.found(find(sim.x + 1000, sim.z));
        fly(t, 2);
        assertNotNull(sim.course);
        sim.dimension = "the_nether";
        fly(t, 1);
        assertNull(t.round());
        assertNull(sim.course);
    }

    private static final class ZenithLinkless implements Link {
        @Override public void logOut() { }
        @Override public void logIn() { }
        @Override public boolean chunkLoaded(int x, int z) { return false; }
    }

    @Test void theTrailGoesOn() throws IOException {
        trail = true;
        FlightTasks t = tasks();
        t.trail();
        fly(t, 250);
        double x = sim.x;
        t.found(find(x + 350, 1900));
        roundBegunAndDone(t);
        fly(t, 30);
        assertTrue(t.describe().contains("on it"), t.describe());
        assertEquals(2000, sim.z, 100);
        assertTrue(sim.x < x - 800, x + " " + sim.x);
        assertFalse(news.contains("Lost the trail, searching for it"), news.toString());
        assertFalse(news.contains("Trail ended"), news.toString());
    }

    @Test void aKickInTheMiddleChangesNothing() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 10);
        fly(t, 400);
        double x = sim.x, z = sim.z;
        Find f = find(x + 100, z + 200);
        t.found(f);
        fly(t, 14);
        assertNotNull(t.round());
        // Back in the queue, then somewhere close by with Zenith started again.
        sim.queue = true;
        sim.dimension = "the_end";
        for (int i = 0; i < 50; i++) t.tick();
        assertNotNull(t.round());
        t.save();
        Sim before = sim;
        sim = new Sim(sim.x, sim.z, 0);
        sim.remember(before);
        t = tasks();
        assertNotNull(t.round(), t.describe());
        assertTrue(t.describe().contains(", then: Spiral"), t.describe());
        roundBegunAndDone(t);
        assertEquals(List.of("Stash true"), around);
        sawAllOf(f, 10);
        // Not again after the next start either.
        t = tasks();
        t.found(f);
        fly(t, 3);
        assertNull(t.round());
        fly(t, 60);
        assertTrue(t.describe().startsWith("Spiral"), t.describe());
    }

    @Test void onlyWhenItIsSafe() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 10);
        fly(t, 100);
        List<Runnable> not = List.of(() -> stranger = true, () -> sim.player = true, () -> sim.trip = "to the first portal", () -> on = false, () -> sim.rockets = 20);
        List<Runnable> again = List.of(() -> stranger = false, () -> sim.player = false, () -> sim.trip = null, () -> on = true, () -> sim.rockets = 128);
        for (int i = 0; i < not.size(); i++) {
            not.get(i).run();
            t.found(find(sim.x, sim.z + 100));
            for (int s = 0; s < 25; s++) {
                t.tick();
                assertNull(t.round(), i + "");
            }
            again.get(i).run();
            t.tick();
            assertNull(t.round(), i + "");
        }
        t.found(new Find(5, "minecraft:the_nether", (int) sim.x, 60, (int) sim.z, "Stash", "", false));
        t.found(find(sim.x + 3000, sim.z));
        fly(t, 2);
        assertNull(t.round());

        // In the middle of one it goes back at once.
        t.found(find(sim.x, sim.z + 100));
        fly(t, 3);
        assertNotNull(t.round());
        stranger = true;
        fly(t, 10);
        assertNull(t.round());
        stranger = false;
        assertTrue(t.describe().startsWith("Spiral") || t.describe().startsWith("Flying back"), t.describe());
        assertEquals(List.of(), around);
    }

    @Test void newOrdersEndIt() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 10);
        fly(t, 300);
        t.found(find(sim.x, sim.z + 100));
        fly(t, 20);
        assertNotNull(t.round());
        t.flyTo(5000, 5000, After.CIRCLE);
        assertNull(t.round());
        assertEquals(1, t.kept().size());
        fly(t, 300);
        assertEquals("Circling at X 5000, Z 5000", t.describe());
        // Paused, it waits with it.
        t.found(find(sim.x, sim.z + 100));
        fly(t, 2);
        t.pause();
        fly(t, 50);
        assertNotNull(t.round());
        t.resume();
        roundBegunAndDone(t);
        assertTrue(t.circleFinds(false).ok());
        assertFalse(t.circlesFinds());
    }

    @Test void neverForEver() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 10);
        int rounds = 0;
        for (int i = 0; i < 20; i++) {
            fly(t, 30);
            // Always another one that is a bit further away.
            t.found(find(sim.x + 400 * i, sim.z - 400));
            fly(t, 2);
            if (t.round() == null) continue;
            rounds++;
            for (int s = 0; t.round() != null; s++) {
                t.found(find(sim.x, sim.z));
                assertTrue(s < 300);
                fly(t, 1);
            }
        }
        assertTrue(rounds <= 6 && around.size() <= 6, rounds + " " + around);
    }

    @Test void aDamagedFileStopsNothing() throws IOException {
        for (String bad : List.of("{\"places\":", "{}", "[]", "{\"version\":1,\"places\":[null,{}]}")) {
            Files.writeString(folder.resolve("rounds.json"), bad);
            tasks();
        }
        assertEquals(3, problems.size(), problems.toString());
        Files.writeString(folder.resolve("task.json"), "{\"version\":1,\"pace\":30,\"dimension\":\"minecraft:overworld\",\"target\":{\"x\":5,\"z\":6},\"circle\":true,\"round\":{\"radius\":5}}");
        FlightTasks t = tasks();
        assertNull(t.round());
        assertEquals("Flying to X 5, Z 6, then circling there", t.describe());
    }
}
