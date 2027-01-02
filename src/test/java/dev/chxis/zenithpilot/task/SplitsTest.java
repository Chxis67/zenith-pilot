package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.Tasks.Split;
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

class SplitsTest {
    @TempDir Path folder;
    private final List<String> news = new ArrayList<>(), problems = new ArrayList<>();
    private final List<Find> notes = new ArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(text));
    private Sim sim = new Sim(1000, 2000, 90);
    /** Chunks that the second trail lies further south. */
    private int apart = 4000;

    /** One trail to the west with an arm to the south, and another trail without one far away or close by. All of them end. */
    private final WorldMap map = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) {
            boolean trunk = z >= 121 && z < 129 && x > -500, arm = x > -104 && x <= -96 && z >= 121 && z < 500;
            boolean second = z >= apart && z < apart + 8 && x < 100 && x > -150;
            return trunk || arm || second ? Age.OLD : Age.NEW;
        }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
    };

    @AfterEach void written() { disk.awaitDone(); }

    private FlightTasks tasks() throws IOException {
        disk.awaitDone();
        Link link = new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return Math.max(Math.abs(x - (int) Math.floor(sim.x / 16)), Math.abs(z - (int) Math.floor(sim.z / 16))) <= sim.view; }
        };
        FlightTasks t = new FlightTasks(folder, sim, map, link, (ping, tone, title, text, dim, x, z) -> news.add(title + ": " + text), notes::add, notes, disk);
        t.begin();
        return t;
    }

    private void fly(FlightTasks t, int seconds) {
        for (int s = 0; s < seconds; s++) {
            sim.fly(20);
            t.tick();
        }
    }

    private FlightTasks pastTheSplit() throws IOException {
        FlightTasks t = tasks();
        t.trail();
        for (int i = 0; i < 300 && t.splits().isEmpty(); i++) fly(t, 1);
        assertEquals(1, t.splits().size(), news.toString());
        fly(t, 10);
        return t;
    }

    @Test void aSplitStaysUntilItIsFollowed() throws IOException {
        FlightTasks t = pastTheSplit();
        Split split = t.splits().get(0);
        assertTrue(split.own() && !split.left() && !split.going());
        assertEquals(System.currentTimeMillis(), split.seen(), 60_000);
        assertEquals(-100 * 16, split.x(), 300);

        // Sent to a trail far away. The split and the trail it was on are both kept, also over a restart.
        assertTrue(t.trail(0, (apart + 4) * 16, 90).ok());
        for (int i = 0; i < 2; i++) {
            List<Split> all = t.splits();
            assertEquals(List.of(false, true), all.stream().map(Split::left).sorted().toList());
            assertTrue(all.stream().noneMatch(s -> s.own() || s.going()), all.toString());
            assertEquals(split.seen(), all.stream().filter(s -> s.number() == split.number()).findFirst().orElseThrow().seen());
            t = tasks();
        }
        // Too far away to go back by itself when that one ends.
        fly(t, 6000);
        assertTrue(news.stream().anyMatch(n -> n.startsWith("No more trail to follow: Going on with a spiral")), news.toString());
        assertEquals(2, t.splits().size());

        assertTrue(t.followSplit(split.number()).ok());
        assertTrue(t.splits().stream().filter(Split::going).allMatch(s -> s.number() == split.number()));
        assertFalse(t.followSplit(split.number()).ok());
        // Other orders meanwhile don't lose it, and neither does a restart.
        t.flyTo(0, 0, dev.chxis.zenithpilot.core.Tasks.After.CIRCLE);
        assertTrue(t.splits().stream().noneMatch(Split::going));
        assertEquals(2, t.splits().size());
        assertTrue(t.followSplit(split.number()).ok());
        t.save();
        t = tasks();
        assertTrue(t.splits().stream().anyMatch(s -> s.going() && s.number() == split.number()));
        fly(t, 2600);
        assertTrue(t.splits().stream().noneMatch(s -> s.number() == split.number()), t.splits() + " " + t.describe());
        // It came from the south here, so it took the trail itself first and saved the arm again.
        fly(t, 600);
        assertTrue(sim.saw(-100, 400), "it went along the arm");
        assertTrue(problems.isEmpty(), problems.toString());
    }

    @Test void goesOnByItselfWithOneThatIsClose() throws IOException {
        apart = 700;
        FlightTasks t = pastTheSplit();
        t.trail(0, (apart + 4) * 16, 90);
        fly(t, 6000);
        assertTrue(news.stream().anyMatch(n -> n.startsWith("No more trail to follow: Going on with split ")), news.toString());
        assertTrue(sim.byItself > 0); // or it would end a landing because it runs low
    }

    @Test void theTrailItFollowsIsKeptWhenASplitIsOrdered() throws IOException {
        FlightTasks t = pastTheSplit();
        double x = sim.x;
        int split = t.splits().get(0).number();
        assertTrue(t.followSplit(split).ok());
        Split left = t.splits().stream().filter(Split::left).findFirst().orElseThrow();
        assertEquals(x, left.x(), 200);
        assertEquals(90, left.yaw(), 30);
        fly(t, 120);
        assertEquals(List.of(left.number()), t.splits().stream().map(Split::number).toList(), t.describe());
        assertTrue(t.followSplit(left.number()).ok());
        fly(t, 260);
        assertTrue(sim.x < x - 1000, t.describe());
        assertTrue(t.splits().stream().allMatch(s -> s.number() != left.number()), t.splits().toString());
    }

    @Test void refusesWhatItCantFollow() throws IOException {
        FlightTasks t = pastTheSplit();
        int split = t.splits().get(0).number();
        assertFalse(t.followSplit(split + 50).ok());
        sim.dimension = "the_nether";
        assertTrue(t.followSplit(split).text().contains("overworld"));
        assertTrue(Double.isNaN(t.splits().get(0).blocks()));
        sim.dimension = "overworld";
        sim.trip = "to the first portal";
        assertFalse(t.followSplit(split).ok());
    }

    @Test void readsTheFilesOfOlderVersionsOnce() throws IOException {
        var old = new TrailBrain.Memory(new Vec2(5000, 6000), 90, 4000, List.of(new TrailBrain.Branch(new Vec2(7000.5, 6000), 0), new TrailBrain.Branch(new Vec2(9000, 6000), 720), new TrailBrain.Branch(new Vec2(11000, 6000), 2160 - 90)), List.of());
        Files.writeString(folder.resolve("trail-1700000000000.json"), SavedTask.GSON.toJson(old));
        Files.writeString(folder.resolve("trail-1700000000001.json"), "{\"lastTrail\":");
        Files.writeString(folder.resolve("trail-1700000000002.json"), "{\"branches\":[null]}");
        notes.add(new Find(1690000000000L, "minecraft:the_end", 7000, 80, 6000, "Side trail", "", false));
        FlightTasks t = tasks();
        assertEquals(2, problems.size());
        assertEquals(List.of(7000.5, 11000.0, 5000.0), t.splits().stream().sorted(java.util.Comparator.comparing(Split::number)).map(Split::x).toList());
        for (Split s : t.splits()) assertEquals("minecraft:the_end", s.dimension());
        assertEquals(List.of(1690000000000L, 0L, 1700000000000L), t.splits().stream().sorted(java.util.Comparator.comparing(Split::number)).map(Split::seen).toList());
        assertEquals(3, tasks().splits().size());
        assertEquals(2, problems.size());
        assertTrue(Files.exists(folder.resolve("trail-1700000000001.json")));
    }

    @Test void aDamagedListStopsNothing() throws IOException {
        for (String bad : List.of("{\"splits\":", "{}", "[]", "{\"version\":9,\"splits\":[]}", "{\"version\":1,\"splits\":[null,{\"number\":3,\"at\":{\"x\":1}}]}")) {
            Files.writeString(folder.resolve("splits.json"), bad);
            assertTrue(tasks().splits().isEmpty(), bad);
        }
        disk.awaitDone();
        assertEquals(5, problems.size(), problems.toString());
        Files.writeString(folder.resolve("splits.json"), "{\"version\":1,\"last\":7,\"splits\":[{\"number\":3,\"dimension\":\"minecraft:overworld\",\"at\":{\"x\":1,\"z\":2},\"yaw\":4,\"seen\":5,\"own\":true},{\"number\":0}]}");
        assertEquals(3, tasks().splits().get(0).number());
        assertFalse(tasks().splits().get(0).own());
    }
}
