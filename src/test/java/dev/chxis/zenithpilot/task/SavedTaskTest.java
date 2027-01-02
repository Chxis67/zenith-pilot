package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Heading;
import dev.chxis.stashfinder.flight.OldFlight;
import dev.chxis.stashfinder.flight.Pattern;
import dev.chxis.zenithpilot.core.Tasks.After;
import dev.chxis.zenithpilot.core.WorldMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** What is written down is one moment, also when something changes while it is written. */
class SavedTaskTest {
    private static final int MILLIS = 2000;
    @TempDir Path folder;
    private final List<Throwable> problems = new CopyOnWriteArrayList<>();
    private final Disk disk = new Disk((text, e) -> problems.add(e));
    private final Sim sim = new Sim(1000, 2000, 90);

    @AfterEach void written() {
        disk.awaitDone();
        assertEquals(List.of(), problems);
    }

    private FlightTasks tasks() throws IOException {
        WorldMap map = new WorldMap() {
            @Override public Age age(String dimension, int x, int z) { return Age.NEW; }
            @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
        };
        Link link = new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return true; }
        };
        FlightTasks t = new FlightTasks(folder, sim, map, link, (ping, tone, title, text, dim, x, z) -> { }, f -> { }, disk);
        t.begin();
        return t;
    }

    private SavedTask file() throws IOException { return SavedTask.GSON.fromJson(Files.readString(folder.resolve("task.json")), SavedTask.class); }

    /** Changes the task on one thread while what would be written is asked for again and again. */
    private void always(FlightTasks t, Runnable change, Predicate<SavedTask> fits) throws Exception {
        change.run();
        CompletableFuture<Void> over = new CompletableFuture<>();
        Thread other = Thread.ofPlatform().start(() -> {
            while (!over.isDone()) {
                change.run();
                disk.awaitDone();
            }
        });
        int wrong = 0, all = 0;
        for (long end = System.currentTimeMillis() + MILLIS; System.currentTimeMillis() < end; all++) if (!fits.test(SavedTask.GSON.fromJson(t.json(), SavedTask.class))) wrong++;
        over.complete(null);
        other.join();
        assertEquals(0, wrong, "of " + all);
    }

    @Test void thePlaceAndItsDimensionBelongTogether() throws Exception {
        FlightTasks t = tasks();
        always(t, () -> {
            sim.dimension = "overworld";
            t.flyTo(50_000, 0, After.CIRCLE);
            sim.dimension = "the_end";
            t.flyTo(-50_000, 0, After.CIRCLE);
        }, s -> s.target.x() > 0 == s.dimension.equals("minecraft:overworld"));
    }

    @Test void loggedOutForAWhileIsNeverForGood() throws Exception {
        FlightTasks t = tasks();
        t.flyTo(50_000, 0, After.CIRCLE);
        always(t, () -> {
            t.logOutFor(5);
            t.connected();
        }, s -> s.loggedOut == s.backAt > 0);
    }

    @Test void aPausedOneIsNotWrittenAsGoingOnInTheMiddleOfAnOrder() throws Exception {
        FlightTasks t = tasks();
        t.lanes(Double.NaN, Double.NaN, 9, 100, 0);
        t.pause();
        disk.awaitDone();
        Sim before = new Sim(0, 0, 10);
        OldFlight old = new OldFlight(new Pattern(Pattern.Kind.SPIRAL, new Vec2(0, 0), 9, 10_000, Heading.values()[0], true), null, new Vec2(0, 0), () -> before.yaw);
        before.follow(old);
        before.fly(20);
        old.save(folder.resolve("import-pattern.json"));
        boolean[] asked = {false};
        sim.onFollow = () -> {
            CompletableFuture<Void> written = new CompletableFuture<>();
            t.save();
            disk.run(() -> written.complete(null));
            try {
                written.get(300, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                // It waits until the order is carried out.
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            try {
                asked[0] = file().paused;
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        };
        var answer = t.importPattern();
        assertTrue(answer.ok(), answer.text());
        assertTrue(asked[0], "a restart here would fly off");
    }
}
