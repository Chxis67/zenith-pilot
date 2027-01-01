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
        s.c.fly.beginTrip(40_000, 0);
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
            assertTrue(s.server.airClicks() <= 11, "one below itself, three beside that, and those of the frame with nothing beside them: " + s.server.airClicks());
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

    /** For longer than Zenith's AntiAFK waits, which pushes to all four sides. */
    private void staysUp(String when, int ticks) { staysUp(when, ticks, true); }
    private void staysUp(String when, int ticks, boolean antiAfk) {
        s.antiAfk = antiAfk;
        double y = s.floor;
        for (int i = 0; i < ticks; i++) {
            s.step();
            // It may jump while it builds, also from its step.
            assertTrue(!s.server.gliding() && s.server.y() >= y && s.server.y() < y + 2.6, () -> when + ": " + told());
        }
        assertTrue(s.server.onGround(), () -> when + ": " + told());
        assertEquals("", s.server.wrong(), when);
        s.antiAfk = false;
    }

    @Test void antiAfkDoesNotWalkItOffThePlatform() {
        for (int nether = 0; nether < 2; nether++) for (int wait : new int[]{1, 60, 200}) {
            if (s != null) s.c.end();
            if (nether == 0) first(7 + wait, 50);
            else second(100, 7 + wait);
            reaches(3000, this::onBlock);
            s.floor = s.server.y();
            until(wait, () -> false);
            if (nether == 0) { // in the nether it doesn't pause
                s.c.fly.pause(true);
                s.c.settle();
                staysUp("paused", 1000);
                s.c.joinAgain();
                staysUp("after a login", 1000);
            }
            reaches(20, com.zenith.Globals.BOT::isOnGround); // in the air of the nether it would log out, and go on after a login
            s.c.fly.stopTrip();
            s.c.settle();
            staysUp("after the end of the trip", 1000);
            s.c.joinAgain();
            staysUp("after the end and a login", 1000);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (x != 0 || z != 0)
                CACHE.getChunkCache().getCache().remove(com.zenith.cache.data.chunk.Chunk.chunkPosToLong(((int) Math.floor(s.server.x()) >> 4) + x, ((int) Math.floor(s.server.z()) >> 4) + z));
            staysUp("while the world around loads", 1000);
        }
    }

    @Test void antiAfkDoesNotWalkItOutOfThePortal() {
        double[][] at = new double[2][];
        for (int afk = 0; afk < 2; afk++) {
            if (s != null) s.c.end();
            first(8, 50);
            s.antiAfk = afk == 1;
            reaches(1500, s::inPortal);
            s.floor = s.server.y();
            staysUp("in the portal", 500, afk == 1);
            // When nothing happens for long it steps out and in again by itself.
            reaches(200, s::inPortal);
            // Then it steps out on its own, and stays beside it.
            s.c.fly.stopTrip();
            s.c.settle();
            staysUp("beside the portal without a trip", 1000, afk == 1);
            at[afk] = new double[]{s.server.x(), s.server.z()};
        }
        assertArrayEquals(at[0], at[1], 0.01, "where it stands is up to the pilot alone");
    }

    @Test void onTheGroundAntiAfkMayWalk() {
        s = new SkyClient(folder);
        s.c.at(8.5, FakeClient.FLOOR, 8.5);
        s.c.call("first");
        assertSame(FakeClient.get(com.zenith.Globals.INPUTS, "DEFAULT_MOVEMENT_INPUT_REQUEST"), FakeClient.get(com.zenith.Globals.INPUTS, "currentMovementInputRequest"));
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
        for (int seed = 4; seed < 12; seed++) {
            if (s != null) s.c.end();
            first(seed, 50);
            reaches(600, this::onBlock);
            until(60, () -> false);
            boolean x = seed % 2 == 0;
            s.server.put(s.server.x() + (x ? 6 : -2.5), s.server.y() + 0.5, s.server.z() + (x ? 6 : 0));
            reaches(40, s.server::gliding);
            reaches(1500, s::inPortal);
            assertEquals("", s.server.wrong(), this::told);
            assertTrue(s.lowest > 100, this::told);
            assertEquals(0, s.server.unseen(), "seed " + seed + ": it goes on clicking in the way that worked, or an anti-cheat counts it");
        }
    }

    @Test void looksForAPlaceOnTheGroundWhenNothingHoldsInTheAir() {
        first(5, 50);
        s.server.refuse(1000);
        reaches(2500, () -> !s.c.fly.ground().sky().wanted());
        assertEquals(10, s.server.airClicks(), "five for each way of clicking, and no more of the same");
        assertTrue(s.lowest > SkyClient.FLOOR + 20, this::told);
        assertEquals("", s.server.wrong(), this::told);
        assertEquals(SkyServer.OBSIDIAN, s.server.obsidian());
        assertTrue(s.c.warning().contains("the server took none of") && s.c.warning().contains("pilot airplace off"), s.c.warning());
        FakeClient.set(s.c.fly, "warning", "");
        until(600, () -> s.c.warning().contains("in the air, because"));
        assertFalse(s.c.warning().contains("in the air, because"), "once for each trip");
        // Neither at the second portal, where lava is below. Only the next trip tries again.
        s.c.fly.ground().sky().again();
        assertFalse(s.c.fly.ground().sky().wanted());
        s.c.fly.ground().sky().begin();
        s.c.fly.ground().sky().again();
        assertTrue(s.c.fly.ground().sky().wanted());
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
            assertTrue(s.lowest > 70, this::told);
            assertEquals("", s.server.wrong(), this::told);
            assertEquals(SkyServer.OBSIDIAN - 10, s.server.obsidian(), this::told);
        }
    }

    @Test void takesTheGroundNearTheGoalWhereTheRoofIsLow() {
        for (int seed = 0; seed < 4; seed++) {
            if (s != null) s.c.end();
            first(seed, 50);
            s.c.config.highwayBlocks = s.c.config.spawnBlocks = 0;
            s.c.saved().leg = Trip.Leg.FLY;
            s.c.saved().x = 160;
            s.land = 50;
            s.roof = 72;
            s.world(true, 60, seed, 50);
            // The limit for circling is 1200, and then it would go far away from here.
            reaches(1300, s::inPortal);
            assertTrue(s.server.y() < s.land + 2, this::told);
            // It looks for open space beside it first. 1,500 blocks in the overworld are fine.
            assertTrue(Math.hypot(s.server.x() - 20, s.server.z()) < 187, this::told);
        }
    }

    @Test void doesNotBuildWhereAGhastSeesIt() {
        second(100, 8);
        s.c.monster(EntityType.GHAST, 30, 100, 8);
        reaches(3000, () -> s.server.airClicks() > 0);
        double away = Math.hypot(Math.hypot(s.server.x() - 30, s.server.z() - 8), s.server.y() - 100);
        assertTrue(away > 60, away + " blocks from it " + told());
    }

    private int flights;
    private Object flight;

    /** It moves a bit all the time, and the flight has to keep what it knows. */
    private boolean withWither(double x, double y, BooleanSupplier what) {
        var w = CACHE.getEntityCache().get(77);
        w.setX(x + 6 * Math.sin(s.ticks / 40.0)).setY(y).setZ(6 * Math.cos(s.ticks / 40.0));
        Object now = FakeClient.get(FakeClient.get(s.c.fly, "wings"), "flight");
        if (now != null && now != flight) flights++;
        flight = now;
        return what.getAsBoolean();
    }

    @Test void fliesPastAWitherLikeWithoutOne() {
        first(8, 50);
        s.c.config.highwayBlocks = s.c.config.spawnBlocks = 0;
        s.c.saved().leg = Trip.Leg.FLY;
        s.c.saved().x = 40_000;
        s.world(true, 100, 8, 50);
        s.c.monster(EntityType.WITHER, 40, 60, 0);
        reaches(400, () -> withWither(40, 60, () -> s.server.x() > 90));
        assertTrue(flights <= 2, flights + " times it forgot the way: " + told());
        assertEquals("", s.server.wrong(), this::told);
    }

    /** It tries one place after the other. The land here ends before there is one, so it leaves in the end, but never near the wither. */
    @Test void neverBuildsNearAWitherAndDoesNotCircleForever() {
        second(100, 103); // it runs low 40 blocks from it there
        s.c.monster(EntityType.WITHER, 60, 100, 0);
        int[] clicks = {0};
        until(20_000, () -> {
            if (s.server.airClicks() > clicks[0]) assertTrue(Math.hypot(s.server.x() - 60, s.server.z()) > 90, this::told);
            clicks[0] = s.server.airClicks();
            return withWither(60, 100, s::inPortal);
        });
        // Where the land here ends it can wait for minutes each time, as on a slow server. That is no circling.
        assertTrue(s.inPortal() || !s.c.outs.isEmpty() || s.c.doing().contains("until the land ahead loads"), this::told);
        // Where it gives up, too, as whoever logs in there later comes back to it. The land ends somewhere, so it can't always get
        // 110 away. A wither sees 40 blocks far and shoots 30.
        assertTrue(Math.hypot(s.server.x() - 60, s.server.z()) > 60, () -> Math.hypot(s.server.x() - 60, s.server.z()) + " from it: " + told());
        // Each place that it gives up is one. Forgetting it in every tick would be hundreds.
        assertTrue(flights <= s.ticks / 50, flights + " times it forgot the way: " + told());
    }

    @Test void looksSomewhereElseWhenAWitherIsRightAtTheGoal() {
        second(100, 8);
        s.c.monster(EntityType.WITHER, 20, 100, 0);
        reaches(2000, () -> withWither(20, 100, () -> s.c.saved().goal != null && s.c.saved().goal.away(20, 0) > 100));
        assertEquals(0, s.server.airClicks(), this::told);
        assertTrue(flights <= 12, flights + " times it forgot the way: " + told());
    }

    /** Each login there begins a new flight, and that one knows nothing of the others. */
    @Test void doesNotComeBackForEverToTheAirAtTheGoal() {
        second(100, 8);
        s.c.config.netherTotems = 0;
        s.c.config.logOutOnTotem = false;
        var outs = new java.util.ArrayList<Integer>();
        for (int i = 0; i < 7 && !outs.contains(0); i++) {
            for (int j = 0; j < 400 && s.c.outs.isEmpty(); j++) {
                // On its way to a place that it has found, or down to it.
                if (s.server.gliding() && Math.hypot(s.server.x() - 20, s.server.z()) < 100) {
                    s.c.health = Math.max(2, s.c.health - 6);
                    for (int slot = 9; slot <= 45; slot++) if (Bag.totem(Bag.item(slot)) || slot == 21 || slot == 22 || slot == 42) s.c.put(slot, "netherrack", 0);
                }
                s.step();
            }
            assertEquals(1, s.c.outs.size(), this::told);
            outs.addAll(s.c.outs);
            s.c.outs.clear();
            s.c.health = 20;
            s.c.joinAgain();
        }
        assertEquals(java.util.List.of(2, 2, 2, 0), outs, () -> s.c.warning() + told());
    }

    /** Whoever joins there has to know, and what the message tells them to do has to work. */
    @Test void tellsThatItIsInTheAirAndFliesOnWhenItIsStarted() {
        for (int ms : new int[]{50, 100}) for (boolean lava : new boolean[]{false, true}) {
            if (s != null) s.c.end();
            first(8, ms);
            s.c.config.highwayBlocks = s.c.config.spawnBlocks = 0;
            s.c.saved().leg = Trip.Leg.FLY;
            s.c.saved().x = 160;
            s.world(true, 100, 8, ms);
            if (lava) for (int x = -100; x <= 100; x++) for (int z = -60; z <= 60; z++) s.c.block(x, s.land, z, "lava");
            for (int i = 0; i < 60; i++) s.step();
            assertTrue(s.server.gliding(), this::told);
            s.c.saved().flightOuts = 3;
            s.c.saved().flightTo = new Trip.Spot(20, 0);
            s.c.config.logOutOnTotem = false;
            s.c.config.netherTotems = 0;
            for (int i = 0; i < 100 && s.c.outs.isEmpty(); i++) {
                s.c.health = Math.max(2, s.c.health - 6);
                for (int slot = 9; slot <= 45; slot++) if (Bag.totem(Bag.item(slot)) || slot == 21 || slot == 22 || slot == 42) s.c.put(slot, "netherrack", 0);
                s.step();
            }
            assertEquals(java.util.List.of(0), s.c.outs, this::told);
            String said = s.c.warning();
            assertTrue(said.contains("IN THE AIR OF THE NETHER") && said.contains("falls at once") && said.contains("pilot start") && said.contains(" 0 totems, ") && said.contains("without a totem is a risk"), said);
            assertEquals(lava, said.contains("OVER LAVA"), said);
            // The health it left with, and the same speed as before: none.
            s.c.outs.clear();
            s.world(true, s.server.y(), 8, ms);
            if (lava) for (int x = -100; x <= 100; x++) for (int z = -60; z <= 60; z++) s.c.block(x, s.land, z, "lava");
            s.c.health = 8;
            s.c.fly.startAgain();
            s.c.settle();
            s.c.joinAgain();
            for (int i = 0; i < 300; i++) {
                s.step();
                assertTrue(s.server.y() > 60, this::told);
            }
            assertEquals(java.util.List.of(), s.c.outs, () -> s.c.warning() + told());
            assertTrue(s.server.gliding() || onBlock(), this::told);
        }
    }
}
