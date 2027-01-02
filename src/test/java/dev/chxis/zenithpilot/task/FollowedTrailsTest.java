package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.stashfinder.follow.TrailBrain.Phase;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.Followed;
import dev.chxis.zenithpilot.core.Followed.Begin;
import dev.chxis.zenithpilot.core.Followed.End;
import dev.chxis.zenithpilot.core.Tasks;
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

class FollowedTrailsTest {
    private static final String HERE = "minecraft:overworld";
    @TempDir Path folder;
    private final List<String> problems = new ArrayList<>();
    private final List<Find> notes = new ArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(text));
    private final Sim sim = new Sim(1000, 2000, 90);

    /** One trail to the west with an arm to the south, and both end. */
    private final WorldMap map = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) {
            return z >= 121 && z < 129 && x > -500 || x > -104 && x <= -96 && z >= 121 && z < 500 ? Age.OLD : Age.NEW;
        }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
    };

    /** The thread for files keeps this test alive, so what is big goes. */
    @AfterEach void written() {
        disk.awaitDone();
        path.clear();
    }

    private FlightTasks tasks() throws IOException {
        disk.awaitDone();
        Link link = new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return Math.max(Math.abs(x - (int) Math.floor(sim.x / 16)), Math.abs(z - (int) Math.floor(sim.z / 16))) <= sim.view; }
        };
        FlightTasks t = new FlightTasks(folder, sim, map, link, (ping, tone, title, text, dim, x, z) -> { }, notes::add, notes, disk);
        t.begin();
        return t;
    }

    private void fly(FlightTasks t, int seconds) {
        for (int s = 0; s < seconds; s++) {
            sim.fly(20);
            t.tick();
        }
    }

    private static String text(List<Followed> all) {
        return String.join(" ", all.stream().map(f -> f.begin() + "-" + f.end()).toList());
    }

    private static int x(Followed f, int point) { return f.points()[2 * (point < 0 ? f.points().length / 2 + point : point)]; }
    private static int z(Followed f, int point) { return f.points()[2 * (point < 0 ? f.points().length / 2 + point : point) + 1]; }

    @Test void keepsTheWholeTrailItsSplitAndBothEnds() throws IOException {
        FlightTasks t = tasks();
        t.trail();
        fly(t, 150);
        // A restart in the middle changes nothing.
        t.save();
        t = tasks();
        assertEquals("FOUND-null", text(t.followed()));
        for (int i = 0; i < 3000 && t.job().kind() == dev.chxis.zenithpilot.core.Job.Kind.TRAIL; i++) fly(t, 1);
        assertEquals("FOUND-ENDED SPLIT-ENDED", text(t.followed()));
        Followed trunk = t.followed().get(0), arm = t.followed().get(1);
        assertEquals(1000, x(trunk, 0), 200);
        assertEquals(2000, z(trunk, 0), 64);
        assertEquals(-8000, x(trunk, -1), 200);
        assertEquals(9000, trunk.blocks(), 500);
        assertTrue(trunk.points().length <= 20, "a straight trail needs few points, not " + trunk.points().length / 2);
        assertEquals(-1600, x(arm, 0), 300);
        assertEquals(-1600, x(arm, -1), 100);
        assertEquals(8000, z(arm, -1), 200);
        assertTrue(arm.from() > 0 && arm.to() >= arm.from());
        List<Followed> before = t.followed();
        List<Followed> after = tasks().followed();
        assertEquals(text(before), text(after));
        for (int i = 0; i < before.size(); i++) assertArrayEquals(before.get(i).points(), after.get(i).points());
        assertTrue(problems.isEmpty(), problems.toString());
    }

    @Test void aTrailThatItLeavesGoesOnWhereItWas() throws IOException {
        FlightTasks t = tasks();
        t.trail();
        fly(t, 40);
        t.flyTo(sim.x - 200, sim.z, Tasks.After.STRAIGHT);
        assertEquals("FOUND-LEFT", text(t.followed()));
        fly(t, 2);
        t.trail();
        assertEquals("FOUND-null", text(t.followed()));
        fly(t, 20);
        // Sent to it again from the list, it is a new line from there.
        t.flyTo(sim.x - 200, sim.z, Tasks.After.STRAIGHT);
        int left = t.splits().stream().filter(Tasks.Split::left).findFirst().orElseThrow().number();
        assertTrue(t.followSplit(left).ok());
        fly(t, 40);
        assertEquals("FOUND-LEFT WENT_ON-null", text(t.followed()));
    }

    @Test void saysWhereItLookedAndNothingWas() throws IOException {
        FlightTasks t = tasks();
        t.trail(1000, 5000, 0);
        for (int i = 0; i < 3000 && t.job().kind() == dev.chxis.zenithpilot.core.Job.Kind.TRAIL; i++) fly(t, 1);
        Followed first = t.followed().get(0);
        assertTrue(first.isNothing(), text(t.followed()));
        assertEquals(End.ENDED, first.end());
        assertArrayEquals(new int[]{1000, 5000}, first.points());
    }

    private final List<Vec2> path = new ArrayList<>();

    private FollowedTrails trails() {
        disk.awaitDone();
        return new FollowedTrails(folder, disk, notes, null, null, true);
    }

    private void walk(FollowedTrails t, Phase phase, double x, double z) {
        path.add(new Vec2(x, z));
        t.walk(new TrailFlight.Now(phase, new TrailBrain.Memory(path.getLast(), 0, 0, List.of(), List.copyOf(path)), false, false), HERE, 1000);
    }

    private static void happened(FollowedTrails t, Flight.Kind kind, double x, double z) { t.happened(new Flight.Event(kind, new Vec2(x, z), 0), HERE, 2000); }

    @Test void theSameTrailBehindAGapAndAnotherOne() {
        FollowedTrails t = trails();
        for (int x = 0; x <= 640; x += 64) walk(t, Phase.FOLLOWING, x, 0);
        walk(t, Phase.FOLLOWING, 1700, 0);
        assertEquals("FOUND-GAP AGAIN-null", text(t.all()));
        happened(t, Flight.Kind.TRAIL_ENDED, 1700, 0);
        walk(t, Phase.SPIRALLING, 1900, 0);
        assertEquals("FOUND-GAP AGAIN-GAP AGAIN-null", text(t.all()));
        assertEquals(640, t.all().get(2).blocks());
        happened(t, Flight.Kind.TRAIL_ENDED, 1900, 0);
        t.walk(new TrailFlight.Now(Phase.SWEEPING, new TrailBrain.Memory(path.getLast(), 0, 0, List.of(), List.copyOf(path)), false, false), HERE, 1000);
        walk(t, Phase.FOLLOWING, 1900, 3000);
        assertEquals("FOUND-GAP AGAIN-GAP AGAIN-ENDED FOUND-null", text(t.all()));
    }

    @Test void aLineStaysCloseToWhatItFlew() {
        FollowedTrails t = trails();
        for (int i = 0; i < 3000; i++) walk(t, Phase.FOLLOWING, i * 64, 900 * Math.sin(i / 25.0));
        int[] line = t.all().get(0).points();
        assertTrue(line.length / 2 < 900, line.length / 2 + " points");
        for (Vec2 p : path) {
            double best = t.all().get(0).far(p.x(), p.z());
            assertTrue(best <= 18, "flew " + best + " blocks beside the line");
        }
    }

    @Test void afterACrashNothingIsTwice() {
        FollowedTrails t = trails();
        for (int x = 0; x <= 640; x += 64) walk(t, Phase.FOLLOWING, x, 0);
        t.leave(new TrailFlight.Now(Phase.FOLLOWING, new TrailBrain.Memory(path.getLast(), 0, 0, List.of(), List.copyOf(path)), false, false), HERE, 1000);
        t.goOn();
        // The brain remembers less than the file, and flies the last part again.
        path.subList(6, path.size()).clear();
        t = trails();
        for (int x = 384; x <= 1280; x += 64) walk(t, Phase.FOLLOWING, x + 3, 0);
        assertEquals("FOUND-null", text(t.all()));
        assertEquals(1283, t.all().get(0).blocks(), 800);
        assertEquals(1283, x(t.all().get(0), -1));
    }

    @Test void oldestGetRougherAndThenGiveWay() {
        FollowedTrails t = trails();
        for (int k = 0; k < 60; k++) {
            for (int i = 0; i < 1200; i++) path.add(new Vec2(i * 64, k * 5000 + i % 2 * 50));
            walk(t, Phase.FOLLOWING, 1200 * 64, k * 5000);
            happened(t, Flight.Kind.BRANCH_TAKEN, 0, (k + 1) * 5000);
        }
        int points = t.all().stream().mapToInt(f -> f.points().length / 2).sum();
        assertTrue(points <= FollowedTrails.MOST_POINTS, points + " points");
        assertEquals(60, t.all().size());
        assertEquals(64, t.all().get(0).rough());
        assertEquals(16, t.all().getLast().rough());
        disk.awaitDone();
        assertTrue(folder.resolve("followed-trails.json").toFile().length() < 1_500_000);
    }

    @Test void theOldestGoWhenThereAreTooMany() throws IOException {
        StringBuilder all = new StringBuilder();
        for (int i = 1; i <= FollowedTrails.MOST; i++) all.append(i > 1 ? "," : "").append("{\"number\":").append(i).append(",\"dimension\":\"minecraft:overworld\",\"begin\":\"FOUND\",\"end\":\"ENDED\",\"points\":[1,2,3,4]}");
        Files.writeString(folder.resolve("followed-trails.json"), "{\"version\":1,\"trails\":[" + all + "]}");
        FollowedTrails t = trails();
        for (int k = 0; k < 4; k++) happened(t, Flight.Kind.BRANCH_TAKEN, k, 0);
        assertEquals(FollowedTrails.MOST, t.all().size());
        // The fourth one is still on its way.
        assertEquals(4, t.all().get(0).number());
        assertEquals(FollowedTrails.MOST + 3, t.all().getLast().number());
    }

    @Test void readsWhatOlderVersionsKept() throws IOException {
        List<Vec2> way = new ArrayList<>();
        for (int i = 0; i < 20; i++) way.add(new Vec2(5000 + i * 64, 6000));
        for (int i = 0; i < 20; i++) way.add(new Vec2(9000, 6000 + i * 64));
        Files.writeString(folder.resolve("trail-1700000000000.json"), SavedTask.GSON.toJson(new TrailBrain.Memory(way.getLast(), 0, 4000, List.of(), way)));
        Files.writeString(folder.resolve("trail-1700000000001.json"), "{\"lastTrail\":");
        notes.add(new Find(1690000000000L, HERE, 5000 + 19 * 64, 80, 6010, "Trail ended", "", false));
        for (int i = 0; i < 2; i++) {
            List<Followed> all = trails().all();
            assertEquals("FOUND-ENDED AGAIN-LEFT", text(all));
            assertEquals(1690000000000L, all.get(0).to());
            assertEquals(1700000000000L, all.get(1).to());
            assertArrayEquals(new int[]{9000, 6000, 9000, 6000 + 19 * 64}, all.get(1).points());
        }
        // The trail of the task itself, which goes on now.
        Files.delete(folder.resolve("followed-trails.json"));
        FollowedTrails t = new FollowedTrails(folder, disk, notes, new TrailBrain.Memory(way.getLast(), 0, 4000, List.of(), way.subList(20, 40)), HERE, true);
        assertEquals("FOUND-ENDED AGAIN-LEFT FOUND-null", text(t.all()));
        path.addAll(way.subList(20, 40));
        walk(t, Phase.FOLLOWING, 9000, 6000 + 20 * 64);
        assertEquals("FOUND-ENDED AGAIN-LEFT FOUND-null", text(t.all()));
        assertEquals(4064, t.all().getLast().blocks());
        assertTrue(Files.exists(folder.resolve("trail-1700000000000.json")));
    }

    @Test void aDamagedFileStopsNothing() throws IOException {
        Path file = folder.resolve("followed-trails.json");
        for (String bad : List.of("{\"trails\":", "{}", "[]", "{\"version\":9,\"trails\":[]}", "{\"version\":1,\"trails\":[null,{\"number\":3,\"points\":[1]}]}")) {
            Files.writeString(file, bad);
            assertTrue(trails().all().isEmpty(), bad);
            disk.awaitDone();
        }
        assertEquals(5, problems.size(), problems.toString());
        try (var in = Files.list(folder)) {
            assertEquals(5, in.filter(f -> f.toString().contains(".damaged-")).count());
        }
        Files.writeString(file, "{\"version\":1,\"last\":7,\"trails\":[{\"number\":3,\"dimension\":\"minecraft:overworld\",\"begin\":\"FOUND\",\"end\":\"LEFT\",\"points\":[1,2,3,4]},{\"number\":0}]}");
        assertEquals(Begin.FOUND, trails().all().get(0).begin());
    }
}
