package dev.chxis.zenithpilot.fly;

import com.google.gson.Gson;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.task.FlightTasks;
import dev.chxis.zenithpilot.task.Link;
import dev.chxis.zenithpilot.trip.Trip;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.IntPredicate;

import static org.junit.jupiter.api.Assertions.*;

/** Out because of something, back by itself, and out again for the same, with the real timer in between. It has to end. */
class ComesBackTest {
    @TempDir Path folder;
    private SkyClient s;
    private FlightTasks tasks;
    private Disk disk;

    @BeforeEach void begin() throws Exception {
        s = new SkyClient(folder);
        s.world(false, 250, 8, 50);
        s.c.fly.beginTrip(20 * 8, 0);
        s.c.settle();
        s.c.saved().leg = Trip.Leg.FLY;
        s.world(true, 100, 8, 50);
        tasks();
        s.c.fly.onDanger(() -> tasks.logOut());
        // No waiting, or the test would take half an hour.
        s.c.fly.onStranger(minutes -> {
            assertTrue(minutes > 0);
            tasks.logOutFor(0);
        });
    }

    @AfterEach void end() {
        disk.awaitDone();
        s.c.end();
    }

    private void tasks() throws Exception {
        if (disk != null) disk.awaitDone();
        disk = new Disk((text, e) -> fail(text, e));
        Link link = new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return true; }
        };
        WorldMap map = new WorldMap() {
            @Override public Age age(String dimension, int x, int z) { return Age.NEW; }
            @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
        };
        tasks = new FlightTasks(folder, s.c.fly, map, link, (ping, tone, title, text, dim, x, z) -> { }, n -> { }, disk);
        tasks.begin();
    }

    /** Only what is on the disk is left of the trip and of the time it comes back at. */
    private void restart() throws Exception {
        tasks();
        s.c.settle();
        ((Disk) FakeClient.get(s.c.fly.tripWork(), "disk")).awaitDone();
        String stored = Files.readString((Path) FakeClient.get(s.c.fly.tripWork(), "file"));
        FakeClient.set(s.c.fly.tripWork(), "trip", new Trip(new Gson().fromJson(stored, Trip.Saved.class), this::save));
        FakeClient.set(s.c.fly.tripWork(), "returns", false);
    }

    private void save() {
        try {
            var m = TripWork.class.getDeclaredMethod("save");
            m.setAccessible(true);
            m.invoke(s.c.fly.tripWork());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** @return how often it came back by itself before it stayed out, which it does for good */
    private int plays(boolean restarts, IntPredicate leaves) throws Exception {
        for (int back = 0; back < 30; back++) {
            s.c.fly.out("something is there", leaves.test(back) ? 5 : 0);
            s.c.settle();
            assertTrue(tasks.isLoggedOut());
            if (restarts) restart();
            Thread.sleep(3);
            tasks.tick();
            s.c.settle();
            if (tasks.isLoggedOut()) {
                for (int i = 0; i < 5; i++) tasks.tick();
                assertTrue(tasks.isLoggedOut());
                return back;
            }
            s.c.joinAgain();
            s.c.settle();
        }
        return fail("it comes back for ever");
    }

    private boolean foot() { return s.c.fly.tripWork().leaves(true); }
    private boolean flight() { return s.c.fly.tripWork().leavesFlight(); }

    private void ends(int times, IntPredicate leaves) throws Exception {
        assertEquals(times, plays(false, leaves));
        // Somebody starts it, and only that gives it every try again.
        for (boolean restarts : new boolean[] {true, false}) {
            tasks.start();
            s.c.settle();
            s.c.joinAgain();
            s.c.settle();
            assertEquals(0, s.c.saved().outs + s.c.saved().mobs + s.c.saved().flightOuts + s.c.saved().left.size());
            assertEquals(times, plays(restarts, leaves), "restarts " + restarts);
        }
    }

    @Test void fromTheGround() throws Exception { ends(3, back -> foot()); }
    @Test void fromTheAir() throws Exception { ends(3, back -> flight()); }

    /** Each of the two alone could still go on then. */
    @Test void fromBothInTurn() throws Exception { ends(6, back -> back % 2 == 0 ? foot() : flight()); }

    /** The count of each place begins anew at the other one. */
    @Test void fromTwoPlaces() throws Exception {
        ends(6, back -> {
            s.c.saved().outAt = new Trip.Spot(back % 2 == 0 ? 1000 : -1000, 0);
            return foot();
        });
    }

    /** A start in the middle of it sets everything to zero, too. */
    @Test void aStartBeginsAnew() throws Exception {
        assertTrue(flight() && foot() && flight());
        tasks.start();
        s.c.settle();
        assertEquals(0, s.c.saved().outs + s.c.saved().mobs + s.c.saved().flightOuts + s.c.saved().left.size());
        assertEquals(3, plays(true, back -> flight()));
    }

    /** That is stored as a stop, and a stop is what somebody starts again. */
    @Test void withNoWayOut() throws Exception {
        ends(3, back -> {
            s.c.saved().stopped = Trip.NO_WAY_OUT;
            boolean again = flight();
            if (again) ((Trip) FakeClient.get(s.c.fly.tripWork(), "trip")).later();
            return again;
        });
    }
}
