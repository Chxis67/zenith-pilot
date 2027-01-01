package dev.chxis.zenithpilot.task;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Job;
import dev.chxis.zenithpilot.core.Tasks;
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

/** A pattern that something else replaced stays as it was, until someone asks for it. */
class KeptPatternsTest {
    private static final double HERE = Double.NaN;
    @TempDir Path folder;
    private final List<String> problems = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(text));
    private final Sim sim = new Sim(1000, 2000, 90);
    private final WorldMap map = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) { return Age.NEW; }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
    };

    private FlightTasks tasks() throws IOException {
        disk.awaitDone();
        Link link = new Link() {
            @Override public void logOut() { sim.online = false; }
            @Override public void logIn() { sim.online = true; }
            @Override public boolean chunkLoaded(int x, int z) { return true; }
        };
        FlightTasks t = new FlightTasks(folder, sim, map, link, (ping, tone, title, text, dim, x, z) -> { }, f -> { }, disk);
        t.begin();
        return t;
    }

    private void fly(FlightTasks t, int seconds) {
        for (int s = 0; s < seconds; s++) {
            sim.fly(20);
            t.tick();
        }
    }

    @AfterEach void written() { disk.awaitDone(); }

    private Path file() { return folder.resolve("kept-patterns.json"); }
    private JsonObject task() throws IOException {
        disk.awaitDone();
        return JsonParser.parseString(Files.readString(folder.resolve("task.json"))).getAsJsonObject();
    }
    private static Tasks.Answer again(FlightTasks t, int number) { return t.goOnWith(t.kept().get(number - 1).at()); }

    private static List<Item> kit() {
        var l = new ArrayList<Item>();
        for (int i = 9; i < 29; i++) l.add(new Item(i, "elytra", 1, 432, 432));
        for (String name : List.of("firework_rocket", "obsidian", "cobblestone", "totem_of_undying", "golden_apple", "enchanted_golden_apple", "cooked_beef")) l.add(new Item(30, name, 400, 0, 0));
        l.addAll(List.of(new Item(6, "netherite_chestplate", 1, 9, 9), new Item(7, "flint_and_steel", 1, 64, 64), new Item(8, "netherite_pickaxe", 1, 2000, 2031)));
        return l;
    }

    @Test void aSpiralSurvivesANetherTrip() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 700);
        t.save();
        JsonObject before = task();
        String was = t.describe();
        Vec2 left = sim.at();

        var order = t.goThroughNether(60_000, 0, After.CIRCLE);
        assertTrue(order.ok() && order.text().contains("What it flew before is kept"), order.text());
        sim.trip = null;
        sim.x = 30_000;
        t = tasks();
        fly(t, 30);
        assertTrue(t.describe().startsWith("Flying to"), "it never goes back by itself: " + t.describe());
        assertEquals(1, t.kept().size());
        assertEquals(was, t.kept().getFirst().text());
        assertEquals("minecraft:overworld", t.kept().getFirst().dimension());
        assertTrue(new Vec2(t.kept().getFirst().x(), t.kept().getFirst().z()).distance(left) < 2);

        var back = again(t, 1);
        assertTrue(back.ok() && back.text().startsWith("Going on with this: Spiral") && !back.text().contains("kept too"), back.text());
        for (String same : List.of("legs", "spot", "since", "dimension")) assertEquals(before.get(same), task().get(same), same);
        assertTrue(t.kept().isEmpty(), "the circle before isn't a pattern");
        fly(t, 1);
        assertTrue(t.describe().startsWith("Flying back to"), t.describe());
        fly(t, 1300);
        assertTrue(t.describe().startsWith("Spiral, lane "), t.describe());
        // No hole where it was left, and further out than before.
        for (int cx = -12; cx <= 12; cx++) for (int cz = -12; cz <= 12; cz++) assertTrue(sim.saw(62 + cx, 125 + cz), cx + " " + cz);
        assertTrue(t.job().lines().lane() > 9);
    }

    @Test void theTwoSwap() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 400);
        t.lanes(HERE, HERE, 11, 100, 0);
        fly(t, 300);
        assertTrue(t.keepsThis());
        String lanes = t.describe();
        var a = again(t, 1);
        assertTrue(a.text().contains("What it flew until now is kept too."), a.text());
        assertEquals(1, t.kept().size());
        assertEquals(lanes, t.kept().getFirst().text());
        // Still on the way back, so its place is the one from before.
        fly(t, 3);
        again(t, 1);
        assertTrue(t.describe().startsWith("Lanes"));
        t = tasks();
        assertTrue(t.kept().getFirst().text().startsWith("Spiral, lane "), t.kept().toString());
        assertEquals(Job.Kind.LANES, t.job().kind());
    }

    @Test void whatIsNotWorthKeeping() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 40);
        assertFalse(t.keepsThis());
        assertFalse(t.flyTo(9000, 2000, After.SPIRAL).text().contains("kept"));
        fly(t, 100);
        t.box(sim.x, sim.z, sim.x + 1500, sim.z + 700, 11);
        fly(t, 20);
        t.spiral(HERE, HERE, 9);
        assertEquals(List.of(), t.kept(), "one that had hardly begun, one that never did, and a box of 20 seconds");

        // A small box until it is done and a little more.
        t.box(sim.x, sim.z, sim.x + 1200, sim.z + 500, 11);
        while (t.job().kind() == Job.Kind.BOX) fly(t, 1);
        fly(t, 20);
        assertTrue(t.job().lines().after());
        t.flyTo(0, 0, After.CIRCLE);
        assertEquals(List.of(), t.kept());
    }

    @Test void anUnfinishedBoxAndOneWithAnotherGapAreKept() throws IOException {
        FlightTasks t = tasks();
        t.box(1000, 2000, 5000, 5000, 9);
        fly(t, 500);
        t.gap(11);
        fly(t, 200);
        String box = t.describe();
        t.trail(0, 0, 90);
        assertEquals(box, t.kept().getFirst().text());
        assertTrue(box.startsWith("Box ") && box.contains("gap 11"), box);
        again(t, 1);
        double share = t.job().lines().box().share();
        while (t.job().kind() == Job.Kind.BOX) fly(t, 1);
        assertTrue(share > 0.1);
        for (int x = 63; x < 312; x++) for (int z = 126; z < 312; z++) assertTrue(sim.saw(x, z), x + " " + z);
    }

    @Test void onlyTheLastFive() throws IOException {
        FlightTasks t = tasks();
        String last = "";
        for (int i = 0; i < 6; i++) {
            t.spiral(HERE, HERE, 10 + i);
            fly(t, 90);
        }
        last = t.flyTo(0, 0, After.CIRCLE).text();
        assertTrue(last.contains("The oldest one had to make room") && last.contains("gap 10"), last);
        List<Tasks.Kept> all = t.kept();
        assertEquals(5, all.size());
        for (int i = 0; i < 5; i++) assertTrue(all.get(i).text().contains("gap " + (15 - i)), all.toString());
        assertEquals(5, all.stream().mapToLong(Tasks.Kept::at).distinct().count());

        // Going on with the oldest of five pushes none out.
        again(t, 5);
        fly(t, 1);
        assertFalse(again(t, 4).text().contains("make room"));
        assertEquals(4, t.kept().size());
        disk.awaitDone();
        assertEquals(t.kept().stream().map(Tasks.Kept::at).toList(), tasks().kept().stream().map(Tasks.Kept::at).toList());
    }

    @Test void theSameOneIsKeptOnce() throws IOException {
        FlightTasks t = tasks();
        t.spiral(1000, 2000, 9);
        fly(t, 600);
        String far = t.describe();
        sim.yaw = 90;
        t.flyTo(1000, 2000, After.CIRCLE);
        fly(t, 200);
        // The same order once more begins again, and the further one is the one that stays.
        sim.yaw = 90;
        t.spiral(1000, 2000, 9);
        fly(t, 200);
        assertTrue(t.keepsThis());
        t.flyTo(0, 0, After.CIRCLE);
        assertEquals(List.of(far), t.kept().stream().map(Tasks.Kept::text).toList());
        // With another gap it is another pattern.
        sim.yaw = 90;
        t.spiral(1000, 2000, 14);
        fly(t, 300);
        t.flyTo(0, 0, After.CIRCLE);
        assertEquals(2, t.kept().size());
    }

    @Test void nothingIsLostBetweenTheTwoFiles() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 300);
        t.lanes(HERE, HERE, 11, 100, 0);
        fly(t, 300);
        t.save();
        disk.awaitDone();
        String task = Files.readString(folder.resolve("task.json"));
        var kept = new KeptPatterns(file(), disk, null);
        KeptPatterns.One spiral = kept.all().getFirst();
        SavedTask now = SavedTask.load(folder.resolve("task.json"));
        var lanes = new KeptPatterns.One(5, 0, now.dimension, now.legs, now.spot);
        kept.change(lanes, spiral);
        disk.awaitDone();
        // It stops right here: the lanes are still the task, and the spiral is still in the file.
        assertEquals(task, Files.readString(folder.resolve("task.json")));
        FlightTasks again = tasks();
        assertTrue(again.describe().contains("Lanes"));
        assertEquals(1, again.kept().size());
        assertTrue(again.kept().getFirst().text().startsWith("Spiral"));
    }

    @Test void olderVersionsAndOlderFiles() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 300);
        t.flyTo(0, 0, After.LANES);
        // Nothing new in the file that older versions read.
        assertEquals(java.util.Set.of("version", "dimension", "legs", "spot", "arriving", "done", "circle", "arrived", "yaw", "trail", "leaveZigzags", "since", "paused", "loggedOut", "warned",
                "netherFrom", "backAt", "side", "pace", "statusMinutes"), task().keySet());
        assertEquals(1, task().get("version").getAsInt());
        Files.delete(file());
        t = tasks();
        assertEquals(List.of(), t.kept());
        assertTrue(t.describe().contains("Lanes"), t.describe());
        assertEquals(List.of(), problems);
    }

    @Test void aDamagedFileStopsNothing() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 300);
        t.lanes(HERE, HERE, 11, 100, 0);
        fly(t, 300);
        t.flyTo(0, 0, After.CIRCLE);
        disk.awaitDone();
        String good = Files.readString(file());
        for (String bad : List.of("", "{", "[]", "{\"version\":1}", "{\"version\":2,\"patterns\":[]}", "{\"version\":1,\"patterns\":[7]}", good.substring(0, good.length() / 2), "\0\0\0")) {
            Files.writeString(file(), bad);
            FlightTasks again = tasks();
            assertEquals(List.of(), again.kept(), bad);
            assertTrue(again.describe().startsWith("Flying to"), bad);
            assertFalse(Files.exists(file()), "put aside: " + bad);
            assertFalse(problems.isEmpty(), bad);
            problems.clear();
        }
        // One bad one doesn't take the others with it.
        JsonObject half = JsonParser.parseString(good).getAsJsonObject();
        half.getAsJsonArray("patterns").get(0).getAsJsonObject().getAsJsonObject("legs").addProperty("gap", 0);
        Files.writeString(file(), half.toString());
        t = tasks();
        assertEquals(1, t.kept().size());
        assertTrue(t.kept().getFirst().text().startsWith("Spiral"));
        try (var files = Files.list(folder)) {
            assertTrue(files.filter(f -> f.getFileName().toString().startsWith("kept-patterns.json.damaged-")).count() >= 2);
        }
    }

    @Test void onlyInItsOwnDimension() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 300);
        sim.dimension = "the_nether";
        t.tick();
        t.spiral(HERE, HERE, 9);
        fly(t, 100);
        var no = again(t, 1);
        assertFalse(no.ok());
        assertTrue(no.text().startsWith("That one is in the overworld, and the account is in the nether."), no.text());
        assertTrue(Double.isNaN(t.kept().getFirst().blocks()));
        sim.online = false;
        assertTrue(again(t, 1).text().contains("was last in the nether"));
        sim.online = true;
        assertEquals(1, t.kept().size());
        assertTrue(t.describe().startsWith("Spiral"));

        sim.dimension = "overworld";
        sim.trip = "to the first portal";
        assertTrue(again(t, 1).text().contains("pilot nether stop"));
        sim.trip = null;
        assertTrue(again(t, 1).ok());
        assertEquals("minecraft:the_nether", t.kept().getFirst().dimension());
        assertFalse(t.goOnWith(77).ok());
    }

    @Test void saysThatTheNetherIsQuicker() throws IOException {
        FlightTasks t = tasks();
        sim.items = kit();
        t.spiral(HERE, HERE, 9);
        fly(t, 300);
        t.flyTo(0, 0, After.CIRCLE);
        assertNull(t.kept().getFirst().nether());
        sim.x = 42_000;
        t.tick();
        assertTrue(t.kept().getFirst().nether().startsWith("Through the nether, usually about "), t.kept().toString());
        var a = again(t, 1);
        assertTrue(a.ok() && a.text().contains("It flies there over land. Through the nether, usually about ") && a.text().endsWith("For that: pilot continue nether"), a.text());
        assertNull(sim.trip, "only told");
        assertFalse(t.goOnThroughNether(0).ok(), "not on the way back yet");
        fly(t, 2);
        assertTrue(t.goOnThroughNether(0).ok());
        assertEquals("to the first portal", sim.trip);
        sim.trip = null;
        // Nothing to choose when it can't go that way.
        t.flyTo(90_000, 0, After.CIRCLE);
        sim.refuses = "Someone is playing on the account.";
        assertNull(t.kept().getFirst().nether());
        // And when the supplies are too few for the way over land it says that.
        sim.items = List.of(new Item(6, "elytra", 1, 20, 432));
        assertTrue(again(t, 1).text().contains("Careful: that probably won't last"));
    }

    @Test void aNetherTripCanEndInAKeptPattern() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 400);
        String spiral = t.describe();
        t.lanes(HERE, HERE, 11, 100, 0);
        fly(t, 300);
        sim.x += 40_000;
        fly(t, 3);
        long at = t.kept().getFirst().at();
        sim.refuses = "Something is missing: 30 x obsidian.";
        var no = t.goOnThroughNether(at);
        assertEquals("Something is missing: 30 x obsidian. Nothing was changed.", no.text());
        assertFalse(no.ok());
        assertEquals(Job.Kind.LANES, t.job().kind());
        assertFalse(t.goOnThroughNether(3).ok());
        sim.refuses = null;
        var a = t.goOnThroughNether(at);
        assertTrue(a.ok() && a.text().contains(spiral) && a.text().contains("kept too"), a.text());
        assertEquals("to the first portal", sim.trip);
        assertTrue(t.kept().getFirst().text().startsWith("Lanes"));
        // Down there nothing of it is flown, also not after a restart, and up again near the mark it goes on.
        sim.dimension = "the_nether";
        sim.x = 130;
        sim.z = 250;
        fly(t, 20);
        assertNull(sim.course);
        t = tasks();
        t.tick();
        assertNull(sim.course);
        fly(t, 20);
        assertTrue(t.describe().endsWith(spiral), t.describe());
        sim.dimension = "overworld";
        sim.trip = null;
        sim.x = 1700;
        sim.z = 1300;
        fly(t, 1500);
        assertTrue(t.describe().startsWith("Spiral"), t.describe());
        for (int cx = -12; cx <= 12; cx++) for (int cz = -12; cz <= 12; cz++) assertTrue(sim.saw(62 + cx, 125 + cz), cx + " " + cz);
    }

    @Test void commandsAndPausing() throws IOException {
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 9);
        fly(t, 300);
        t.flyTo(0, 0, After.CIRCLE);
        t.pause();
        again(t, 1);
        assertFalse(sim.paused, "like every other order");
        assertSame(sim.course.getClass(), PatternFlight.class);
    }
}
