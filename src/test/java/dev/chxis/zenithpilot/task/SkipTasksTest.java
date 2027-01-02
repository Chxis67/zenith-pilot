package dev.chxis.zenithpilot.task;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Leaving out searched land, as it is ordered, told, kept and gone on with. */
class SkipTasksTest {
    private static final double HERE = Double.NaN;
    @TempDir Path folder;
    private final Disk disk = new Disk((text, e) -> fail(text, e));
    private final Sim sim = new Sim(-400, -400, 90);
    private final SkipTest.Ground ground = new SkipTest.Ground();
    private int months = -1;
    private volatile boolean unread;
    private volatile java.util.concurrent.CountDownLatch asking = new java.util.concurrent.CountDownLatch(1);
    private final WorldMap map = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) { return Age.NEW; }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
        @Override public Seen seen(String dimension, int asked) {
            months = asked;
            return unread ? (x, z) -> {
                asking.countDown();
                return null;
            } : ground;
        }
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
            for (int i = 0; i < 4; i++) {
                sim.fly(5);
                ground.from(sim.x, sim.z);
            }
            t.tick();
        }
    }

    @AfterEach void written() { disk.awaitDone(); }

    private static Job.Lines lines(FlightTasks t) { return t.job().lines(); }

    /** The first 100 of 200 chunks are known. */
    private void half() { ground.patch(-20, -20, 99, 120); }

    @Test void newOnesLeaveItOutAndSaySo() throws IOException {
        half();
        FlightTasks t = tasks();
        assertTrue(t.skips());
        var usual = t.box(0, 0, 3199, 1599, 25);
        assertTrue(usual.ok() && lines(t).skips() && usual.text().matches(".*leaves out land that is already searched, about \\d+%.*"), usual.text());
        assertEquals(12, months);
        var all = t.box(0, 0, 3199, 1599, 25, true);
        assertTrue(all.ok() && !lines(t).skips() && !all.text().contains("leaves out"), all.text());

        t.skip(false);
        t.searchedFor(6);
        t.save();
        t = tasks();
        assertFalse(t.skips());
        assertEquals(6, t.searchedFor());
        t.spiral(HERE, HERE, 25);
        assertFalse(lines(t).skips());
        t.lanes(HERE, HERE, 25, 100, 0, false);
        assertTrue(lines(t).skips());
        assertEquals(6, months);
        assertFalse(t.searchedFor(-1).ok() || t.searchedFor(121).ok());
        assertTrue(t.searchedFor(0).ok());
    }

    @Test void aBoxThatIsAllKnownIsNotFlown() throws IOException {
        ground.patch(-20, -20, 220, 120);
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 25, true);
        fly(t, 60);
        String was = t.describe();
        var no = t.box(0, 0, 3199, 1599, 25);
        assertTrue(!no.ok() && no.text().contains("already searched"), no.text());
        assertTrue(t.describe().startsWith(was.substring(0, 12)), t.describe());
        assertEquals(1, t.estimate(0, 0, 3199, 1599, 25, null).left(), 1e-9);
        assertEquals(0, t.estimate(0, 0, 3199, 1599, 25, true).left(), 1e-9);
        assertTrue(t.box(0, 0, 3199, 1599, 25, true).ok());
    }

    /** What it says it takes is what it takes, and it is the same after a restart. */
    @Test void theTimeIsForWhatIsLeft() throws IOException {
        half();
        FlightTasks t = tasks();
        double all = t.estimate(0, 0, 3199, 1599, 25, true).seconds().orElseThrow(), told = t.estimate(0, 0, 3199, 1599, 25, null).seconds().orElseThrow();
        assertTrue(told < all * 0.75, told + " of " + all);
        t.box(0, 0, 3199, 1599, 25);
        while (t.job().arriving()) fly(t, 1);
        int seconds = 0;
        double share = 0;
        for (; t.job().kind() == Job.Kind.BOX; seconds++) {
            if (seconds % 40 == 20) {
                double left = lines(t).box().seconds();
                t.save();
                t = tasks();
                fly(t, 1);
                assertEquals(left, lines(t).box().seconds(), 25);
            }
            double now = lines(t).box().share();
            if (!Double.isNaN(now)) {
                assertTrue(now >= share - 0.05 && now <= 1, now + " after " + share);
                share = now;
            }
            fly(t, 1);
            assertTrue(seconds < 2000);
        }
        assertEquals(told, seconds, told * 0.15 + 15);
        assertTrue(share > 0.9, "it ended at " + share);
        for (int x = 0; x < 200; x++) for (int z = 0; z < 100; z++) assertTrue(ground.has(x, z), x + " " + z);
    }

    @Test void anOldTaskAndOldKeptOnesStayAsTheyWere() throws IOException {
        half();
        FlightTasks t = tasks();
        t.spiral(HERE, HERE, 25, true);
        fly(t, 200);
        t.box(0, 0, 3199, 1599, 25, true);
        fly(t, 60);
        t.save();
        disk.awaitDone();
        for (String name : List.of("task.json", "kept-patterns.json")) {
            Path file = folder.resolve(name);
            JsonElement json = JsonParser.parseString(Files.readString(file));
            strip(json);
            Files.writeString(file, json.toString());
        }
        t = tasks();
        fly(t, 30);
        assertFalse(lines(t).skips());
        t.goOnWith(t.kept().getFirst().at());
        fly(t, 30);
        assertTrue(t.job().kind() == Job.Kind.SPIRAL && !lines(t).skips());
        assertTrue(t.skips(), "only new ones");
    }

    /** A start waits for the map, and logging out when something is wrong can't wait for that. */
    @Test void logsOutWhileAStartWaitsForTheMap() throws Exception {
        List<java.util.function.Function<FlightTasks, Tasks.Answer>> starts = List.of(t -> t.spiral(HERE, HERE, 25), t -> t.spiral(900, 900, 25), t -> t.lanes(HERE, HERE, 25, 100, 0), t -> t.box(0, 0, 3199, 1599, 25),
            t -> t.flyTo(5000, 5000, After.SPIRAL), t -> t.travel(5000, 5000, new Tasks.There(After.LANES), false), t -> t.goThroughNether(60_000, 0, After.SPIRAL));
        for (var start : starts) {
            FlightTasks t = tasks();
            sim.online = unread = true;
            asking = new java.util.concurrent.CountDownLatch(1);
            var answer = java.util.concurrent.CompletableFuture.supplyAsync(() -> start.apply(t));
            assertTrue(asking.await(5, java.util.concurrent.TimeUnit.SECONDS), "start " + starts.indexOf(start) + (answer.isDone() ? answer.get().text() : ""));
            long begin = System.nanoTime();
            t.logOut();
            long took = (System.nanoTime() - begin) / 1_000_000;
            assertFalse(answer.isDone(), "it still waits for the map");
            assertTrue(took < 500, "start " + starts.indexOf(start) + ": " + took + " ms");
            unread = false;
            answer.get(5, java.util.concurrent.TimeUnit.SECONDS);
            t.flyTo(0, 0, After.CIRCLE);
            sim.trip = null;
        }
    }

    /** What versions before this one didn't write. */
    private static void strip(JsonElement e) {
        if (e.isJsonArray()) e.getAsJsonArray().forEach(SkipTasksTest::strip);
        if (!e.isJsonObject()) return;
        JsonObject o = e.getAsJsonObject();
        for (String name : List.of("skip", "turned", "count", "sum", "rest", "more", "plain", "whole", "later", "searchAll", "searchedMonths")) o.remove(name);
        for (Map.Entry<String, JsonElement> one : o.entrySet()) strip(one.getValue());
    }

    @Test void aKeptOneKeepsItsChoice() throws IOException {
        half();
        FlightTasks t = tasks();
        t.box(0, 0, 3199, 1599, 25);
        fly(t, 200);
        t.lanes(HERE, HERE, 25, 100, 0, true);
        fly(t, 200);
        t.skip(false);
        t = tasks();
        t.goOnWith(t.kept().getFirst().at());
        assertTrue(t.job().kind() == Job.Kind.BOX && lines(t).skips());
        fly(t, 30);
        t.goOnWith(t.kept().getFirst().at());
        assertTrue(t.job().kind() == Job.Kind.LANES && !lines(t).skips());
    }

    @Test void canBeChangedUnderway() throws IOException {
        half();
        FlightTasks t = tasks();
        assertFalse(t.skipNow(true).ok());
        t.box(0, 0, 3199, 1599, 25, true);
        fly(t, 60);
        assertTrue(t.skipNow(true).ok() && lines(t).skips());
        fly(t, 60);
        t = tasks();
        assertTrue(lines(t).skips());
        assertTrue(t.skipNow(false).ok() && !lines(t).skips());
        fly(t, 60);
        t.flyTo(0, 0, After.CIRCLE);
        assertFalse(t.skipNow(true).ok());
    }

    /** A whole side of it is known, and it goes on with the next piece without circling. */
    @Test void aSpiralGoesOnBehindKnownLand() throws IOException {
        ground.patch(20, -400, 400, 400);
        sim.x = sim.z = 0;
        FlightTasks t = tasks();
        var on = t.spiral(HERE, HERE, 25, null);
        assertTrue(on.ok(), on.text());
        double turned = 0, yaw = sim.yaw;
        for (int s = 0; s < 1500; s++) {
            fly(t, 1);
            turned += Math.abs(Math.IEEEremainder(sim.yaw - yaw, 360));
            yaw = sim.yaw;
        }
        assertTrue(lines(t).lane() > 15, t.describe());
        assertTrue(turned < lines(t).lane() * 90 + 720, turned + " degrees, " + t.describe());
        double[] plan = t.plan(100);
        for (double p : plan) assertTrue(Double.isFinite(p));
    }
}
