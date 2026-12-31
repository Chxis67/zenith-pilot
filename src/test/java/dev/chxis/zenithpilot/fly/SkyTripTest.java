package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.WorldTimeData;
import dev.chxis.zenithpilot.ground.SkyServer;
import dev.chxis.zenithpilot.trip.Trip;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** The portal in the air as part of a trip, with the real orders, trip and ground work. */
class SkyTripTest {
    private static final long DUSK = 13_500;

    @TempDir Path folder;
    private SkyClient s;
    private final StringBuilder steps = new StringBuilder();
    private String was = "";

    @AfterEach void end() { if (s != null) s.c.end(); }

    /** In a glide over flat land in the overworld, on the way to the first portal. */
    private void first(long seed, int ms) {
        s = new SkyClient(folder);
        s.world(false, 300, seed, ms);
        s.c.fly.beginTrip(100_000, 0);
        s.c.settle();
    }

    /** In the nether, close to where the second one goes. */
    private void second(double y, long seed) {
        first(seed, 50);
        s.c.config.highwayBlocks = s.c.config.spawnBlocks = 0;
        s.c.saved().leg = Trip.Leg.FLY;
        s.c.saved().x = 160;
        s.world(true, y, seed, 50);
    }

    /** @return whether that came true in time */
    private boolean until(int most, BooleanSupplier what) {
        for (int i = 0; i < most && s.c.outs.isEmpty(); i++) {
            if (what.getAsBoolean()) return true;
            s.step();
            String now = s.c.doing().replaceAll("\\d+", "#");
            if (!now.equals(was)) steps.append(String.format("%n%5d Y %.1f X %.1f %s", s.ticks, s.server.y(), s.server.x(), was = now));
        }
        return what.getAsBoolean();
    }

    private String told() { return s.c.doing() + " after " + s.ticks + " ticks at Y " + s.server.y() + ", outs " + s.c.outs + ", " + s.server.wrong() + steps; }
    private void reaches(int most, BooleanSupplier what) { assertTrue(until(most, what), this::told); }

    private void time(long day) {
        var t = new WorldTimeData();
        t.setDayTime(day);
        t.setGameTime(day);
        CACHE.getChunkCache().setWorldTimeData(t);
    }

    private boolean onBlock() { return s.server.onGround() && s.server.y() > SkyClient.FLOOR + 1; }

    @Test void buildsTheFirstPortalInTheAir() {
        for (int i = 0; i < 24; i++) {
            if (s != null) s.c.end();
            first(i, new int[]{0, 50, 120}[i % 3]);
            reaches(1200, s::inPortal);
            assertTrue(s.lowest > 250, "it stayed up there: " + s.lowest);
            assertEquals("", s.server.wrong(), this::told);
            assertEquals(SkyServer.OBSIDIAN - 10, s.server.obsidian());
            assertFalse(s.plate, "the elytra stays on while nothing is below");
            assertEquals(1, s.server.airClicks(), "one block in the air is enough");
            assertEquals(0, s.server.unseen(), "it looks at what it clicks, or an anti-cheat counts it");
        }
    }

    @Test void standsOnThePlatformLikeOnTheGround() {
        first(2, 50);
        reaches(600, this::onBlock);
        s.c.fly.pause(true);
        s.c.settle();
        for (int i = 0; i < 300; i++) {
            s.step();
            if (i > 60) assertEquals(0, ((Steady) FakeClient.get(s.c.fly, "steady")).floating(), this::told);
        }
        assertTrue(onBlock(), this::told);
        assertEquals("", s.server.wrong());
    }

    @Test void theNightDoesNotMakeItLeaveThePlatform() {
        first(3, 50);
        reaches(600, this::onBlock);
        time(DUSK);
        reaches(900, s::inPortal);
        assertEquals(List.of(), s.c.outs);
    }

    @Test void theNightStillDoesWhereThereArePhantoms() {
        first(3, 50);
        s.c.config.skyByDay = true;
        time(6000);
        reaches(600, this::onBlock);
        time(DUSK);
        assertFalse(until(900, s::inPortal), this::told);
        assertNotEquals(List.of(), s.c.outs, this::told);
    }

    @Test void opensTheElytraWhenItIsPushedOff() {
        first(4, 50);
        reaches(600, this::onBlock);
        until(60, () -> false);
        s.server.put(s.server.x() + 6, s.server.y() + 0.5, s.server.z() + 6);
        reaches(40, s.server::gliding);
        reaches(1500, s::inPortal);
        assertEquals("", s.server.wrong(), this::told);
        assertTrue(s.lowest > 100, this::told);
    }

    @Test void looksForAPlaceOnTheGroundWhenNothingHoldsInTheAir() {
        first(5, 50);
        s.server.refuse(1000);
        reaches(2500, () -> !s.c.fly.ground().sky().wanted());
        assertTrue(s.server.airClicks() >= 3, this::told);
        assertTrue(s.lowest > SkyClient.FLOOR + 20, this::told);
        assertEquals("", s.server.wrong(), this::told);
        assertEquals(SkyServer.OBSIDIAN, s.server.obsidian());
    }

    @Test void doesNothingOfThatWithTheSettingOff() {
        first(6, 50);
        s.c.config.skyPortal = false;
        until(400, () -> false);
        assertEquals(0, s.server.airClicks());
    }

    @Test void buildsTheSecondPortalInTheAirOfTheNether() {
        // The way down is picked at random, so once would not say much.
        for (int seed = 0; seed < 8; seed++) {
            if (s != null) s.c.end();
            second(100, seed);
            reaches(3000, s::inPortal);
            assertTrue(s.lowest > 80, this::told);
            assertEquals("", s.server.wrong(), this::told);
            assertEquals(SkyServer.OBSIDIAN - 10, s.server.obsidian());
        }
    }

    @Test void doesNotBuildWhereAGhastSeesIt() {
        second(100, 8);
        s.c.monster(EntityType.GHAST, 30, 100, 8);
        reaches(3000, () -> s.server.airClicks() > 0);
        double away = Math.hypot(Math.hypot(s.server.x() - 30, s.server.z() - 8), s.server.y() - 100);
        assertTrue(away > 60, away + " blocks from it " + told());
    }
}
