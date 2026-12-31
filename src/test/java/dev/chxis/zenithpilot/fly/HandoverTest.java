package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Who has the account when orders, players, portals and connections come in between. */
class HandoverTest {
    @TempDir Path folder;
    private FakeClient c;

    @BeforeEach void start() {
        c = new FakeClient(folder);
        c.pack();
        c.tick(60);
    }

    @AfterEach void end() { c.end(); }

    /** On the ground, on the way to the first portal. */
    private void trip() {
        assertNull(c.fly.refuseTrip(100_000, 0));
        c.fly.beginTrip(100_000, 0);
        c.settle();
        c.tick(5);
        assertEquals("to the first portal", c.fly.trip());
    }

    /** Standing in the nether, with a trip. */
    private void across() {
        trip();
        c.world(true);
        c.portal();
        c.tick(60);
        assertTrue(c.fly.inTheNether(), c.doing());
    }

    @Test void ordersWaitForTheBotsThread() {
        trip();
        c.atOnce = false;
        c.fly.takeOff();
        assertEquals("to the first portal", c.fly.trip(), "a tick may be in the middle of it");
        c.waiting.remove().run();
        assertNull(c.fly.trip());
        // The task and the trip are two orders, one right after the other.
        c.fly.takeOff();
        c.fly.beginTrip(100_000, 0);
        c.settle();
        while (!c.waiting.isEmpty()) c.waiting.remove().run();
        assertNotNull(c.fly.trip());
    }

    @Test void anOrderThatComesTooLateDoesNothing() {
        trip();
        c.atOnce = false;
        c.fly.takeOff();
        c.world(true);
        c.portal();
        c.tick(5);
        while (!c.waiting.isEmpty()) c.waiting.remove().run();
        assertTrue(c.fly.inTheNether(), "it went through in between");
    }
}
