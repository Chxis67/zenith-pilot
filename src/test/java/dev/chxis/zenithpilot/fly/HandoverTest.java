package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.Chunk;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.task.FlightTasks;
import dev.chxis.zenithpilot.task.Link;
import dev.chxis.zenithpilot.trip.Trip;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ByteEntityMetadata;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClickPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;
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
        assertNull(c.fly.refuseTrip(40_000, 0));
        c.fly.beginTrip(40_000, 0);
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

    /** Zenith cuts off decimals: at -0.5 it looks at the chunk after ours, and moves nothing while that one is missing. */
    @Test void waitsForTheChunkZenithLooksAt() {
        c.wearElytra(400);
        for (int x = -3; x <= 3; x++) CACHE.getChunkCache().getCache().remove(Chunk.chunkPosToLong(x, 0));
        c.at(8.5, 300, -8.5);
        c.glide(true);
        c.tick(3);
        assertNotEquals(0, FakeClient.get(c.fly, "ticks"));
        assertFalse((boolean) FakeClient.get(c.fly, "chunkMissing"));
        c.at(8.5, 300, -0.5);
        c.tick(3);
        assertTrue((boolean) FakeClient.get(c.fly, "chunkMissing"));
    }

    /** In the air over the overworld, with so many rockets. */
    private boolean climbs(double y, int rockets) {
        for (int i = 36; i < 45; i++) c.put(i, "firework_rocket", 0); // it may have fetched some
        for (int i = 13; i < 20; i++) c.put(i, "firework_rocket", Math.clamp(rockets - 64L * (i - 13), 0, 64));
        c.call("stop");
        c.at(8.5, y, 8.5);
        c.glide(true);
        c.tick(2);
        return ((Glider) FakeClient.get(c.fly, "glider")).rocketClimbing();
    }

    @Test void climbsWithRocketsOnlyWhenThereArePlenty() {
        c.wearElytra(400);
        assertTrue(climbs(200, 300));
        assertFalse(climbs(200, 116), "16 to keep and 100 on top");
        assertTrue(climbs(200, 117));
        c.at(8.5, 380, 8.5);
        c.tick(1);
        assertFalse(((Glider) FakeClient.get(c.fly, "glider")).rocketClimbing(), "high enough");
        assertFalse(climbs(360, 300), "not worth it");
        c.config.climbRocketsTo = 0;
        assertFalse(climbs(200, 300));
        c.config.climbRocketsTo = 380;
        c.config.ground = false;
        assertTrue(climbs(200, 17), "the way it was without work on the ground");
        assertTrue(climbs(400, 300), "all the way there");
    }

    @Test void theTripComesBeforeAQuickClimb() {
        trip();
        c.wearElytra(400);
        // 40,000 blocks take 384.
        assertFalse(climbs(200, 448));
        assertEquals(384, c.fly.tripWork().rockets());
        c.leg(Trip.Leg.OUT);
        assertEquals(0, c.fly.tripWork().rockets(), "through, so nothing is left to do with them");
    }

    private boolean flies() { return (boolean) FakeClient.get(c.fly, "flying"); }

    @Test void aHopIsNoFlight() {
        c.wearElytra(400);
        c.at(8.5, FakeClient.FLOOR + 1.2, 8.5);
        c.tick(5);
        assertFalse(flies(), "AntiAFK walks about");
        c.at(8.5, FakeClient.FLOOR + 30, 8.5);
        c.tick(1);
        assertTrue(flies(), "it fell off an edge");
        c.at(8.5, FakeClient.FLOOR + 1.2, 8.5);
        c.tick(1);
        assertTrue(flies(), "and goes on until it stands");
        c.joinAgain();
        c.at(8.5, FakeClient.FLOOR + 1.2, 8.5);
        c.tick(1);
        assertTrue(flies(), "a login in the air");
    }

    @Test void aHopOverLavaIsOne() {
        c.wearElytra(400);
        for (int x = 6; x <= 11; x++) for (int z = 6; z <= 11; z++) c.block(x, FakeClient.FLOOR - 1, z, "lava");
        c.at(8.5, FakeClient.FLOOR + 1.2, 8.5);
        c.tick(1);
        assertTrue(flies());
    }

    /** Each start is moved back, and then Zenith says "on the ground" on every other tick only. */
    @Test void movedBackOnTheGroundIsLanded() {
        c.wearElytra(400);
        c.at(8.5, 300, 8.5);
        c.tick(1);
        assertTrue(flies());
        c.at(8.5, FakeClient.FLOOR, 8.5);
        for (int i = 0; i < 6; i++) {
            FakeClient.set(BOT, "onGround", i % 2 == 0);
            c.tick(1);
        }
        assertFalse(flies());
    }

    private void movedBack(int times) {
        for (int i = 0; i < times; i++) {
            FakeClient.set(c.fly, "movedBack", (int) FakeClient.get(c.fly, "movedBack") + 1);
            c.tick(2);
        }
    }

    @Test void leavesWhenItIsMovedBackAgainAndAgain() {
        c.wearElytra(400);
        c.at(8.5, 400, 8.5);
        c.glide(true);
        movedBack(Nowhere.MOST - 1);
        assertTrue(c.outs.isEmpty());
        movedBack(1);
        assertEquals(List.of(2), c.outs, "comes back first");
        c.joinAgain();
        c.at(12, 400, 8.5);
        movedBack(Nowhere.MOST);
        assertEquals(List.of(2, 0), c.outs, "and stays out when that was no use");
    }

    @Test void theQueueMayMoveItBack() {
        c.wearElytra(400);
        c.at(8.5, 400, 8.5);
        c.glide(true);
        c.queue(true);
        movedBack(3 * Nowhere.MOST);
        assertTrue(c.outs.isEmpty());
        c.queue(false);
        movedBack(Nowhere.MOST - 1);
        assertTrue(c.outs.isEmpty(), "what came in the queue doesn't count after it");
        movedBack(1);
        assertEquals(List.of(2), c.outs);
    }

    @Test void whatHangsInOnePlaceStandsThere() {
        c.wearElytra(400);
        c.at(8.5, 400, 8.5);
        c.glide(true);
        c.tick(1190);
        assertTrue(flies());
        c.tick(50);
        assertFalse(flies());
        assertTrue(c.outs.isEmpty());
        c.at(8.5, 398, 8.5);
        c.tick(2);
        assertTrue(flies(), "it falls again");
    }

    private void waits(int ticks) {
        c.tick(ticks);
        assertTrue(c.outs.isEmpty(), c.doing());
        assertTrue(c.doing().toLowerCase().contains("wait"), c.doing());
    }

    /** 10 and 30 seconds. */
    @Test void waitingForLandIsNoReasonToLeave() {
        c.wearElytra(400);
        c.at(8.5, 400, 8.5);
        c.glide(true);
        c.tick(5);
        assertTrue(flies());
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (x != 0 || z != 0) CACHE.getChunkCache().getCache().remove(Chunk.chunkPosToLong(x, z));
        c.at(15.9, 400, 8.5);
        waits(200);
        waits(600);
        CACHE.getChunkCache().getCache().clear();
        waits(600); // not even its own chunk
    }

    @Test void waitingForLandInTheNetherIsNone() {
        across();
        c.leg(Trip.Leg.FLY);
        c.wearElytra(400);
        c.at(15.9, 90, 8.5);
        c.glide(true);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (x != 0 || z != 0) CACHE.getChunkCache().getCache().remove(Chunk.chunkPosToLong(x, z));
        waits(200);
        waits(600);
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
        c.fly.beginTrip(40_000, 0);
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

    @Test void getsOutOfThePortalBeforeItTakesOff() {
        trip();
        c.portal();
        c.tick(5);
        c.fly.takeOff();
        c.settle();
        c.tick(5);
        assertNull(c.fly.trip());
        assertTrue(c.fly.ground().busy(), c.doing());
        assertEquals("Stepping out of the portal", c.doing());
        c.at(8.5, FakeClient.FLOOR, 7.5);
        c.tick(30);
        assertFalse(c.fly.ground().busy());
        assertEquals("Getting ready to take off", c.doing());
    }

    @Test void isLookedAfterWhenThePortalWasFaster() {
        trip();
        c.portal();
        c.tick(5);
        c.fly.takeOff();
        c.settle();
        c.tick(5);
        c.world(true);
        c.portal();
        c.joinAgain();
        c.tick(60);
        assertTrue(c.fly.ground().onFoot(), c.doing());
        assertEquals("On the ground. It takes off when you start or resume it", c.doing());
        assertEquals(List.of(), c.outs);
    }

    @Test void theEndOfATripIsNotInThePortal() {
        trip();
        c.portal();
        c.tick(5);
        c.fly.stopTrip();
        c.settle();
        c.tick(5);
        assertEquals("Stepping out of the portal", c.doing());
        c.at(8.5, FakeClient.FLOOR, 7.5);
        c.tick(30);
        assertTrue(c.fly.ground().onFoot());
        assertEquals("The trip is ended", c.doing());
    }

    /** Someone played on it and left there. */
    @Test void isLookedAfterInTheNetherWithoutATrip() {
        c.world(true);
        c.joinAgain();
        c.tick(60);
        assertTrue(c.fly.ground().onFoot(), c.doing());
        assertEquals(List.of(), c.outs);
        c.fly.takeOff();
        c.settle();
        c.tick(60);
        assertTrue(c.fly.ground().onFoot(), "it can't take off there, and then stands again");
    }

    /** It went through while someone ended the trip, and doesn't get ready for ever in there. */
    @Test void saysThatItOnlyFliesThereOnATrip() {
        c.world(true);
        c.portal();
        c.joinAgain();
        c.tick(60);
        c.fly.takeOff();
        c.settle();
        c.tick(60);
        assertTrue(c.fly.refused().contains("only flies there on a trip"), c.doing());
        assertTrue(c.fly.ground().onFoot(), c.doing());
        assertEquals(List.of(), c.outs);
    }

    @Test void leavesTheAirOfTheNetherWithoutATrip() {
        c.world(true);
        c.at(8.5, FakeClient.FLOOR + 3, 8.5);
        c.joinAgain();
        c.tick(20);
        assertEquals(List.of(), c.outs, "that is only a jump");
        c.at(8.5, FakeClient.FLOOR + 30, 8.5);
        c.tick(20);
        assertEquals(List.of(0), c.outs);
    }

    /** The jump that got it out of the lava is no fall, also when the next step begins in the middle of it. */
    @Test void staysInTheWorldInAJumpOverLava() {
        across();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = FakeClient.FLOOR - 7; y <= FakeClient.FLOOR; y++) c.block(8 + dx, y, 8 + dz, "lava");
        for (int inside = 0; inside < 3; inside++) c.block(8, FakeClient.FLOOR + 1 + inside, 8, "air");
        for (int i = 0; i < 12; i++) {
            c.at(8.5, FakeClient.FLOOR + 1.3, 8.5);
            c.fly.ground().stepOut(new dev.chxis.zenithpilot.ground.Cell(8, FakeClient.FLOOR + 1, 9));
            c.tick(1);
            assertEquals(List.of(), c.outs, "tick " + i);
        }
    }

    @Test void doesNotStandThereWhenItCannotTakeOffAfterTheTrip() {
        trip();
        c.put(20, "obsidian", 5); // not enough to get out again, so it goes on through the overworld
        c.joinAgain();
        for (int x = -40; x <= 40; x++) for (int z = -40; z <= 40; z++) c.block(x, FakeClient.FLOOR + 3, z, "stone");
        c.tick(100);
        assertNotNull(c.fly.trip(), "it isn't over before it flies");
        assertTrue(c.doing().contains("Digging up"), c.doing());
        // Nothing breaks here, so it leaves in the end.
        for (int i = 0; i < 20_000 && c.outs.isEmpty(); i++) c.tick(1);
        assertEquals(1, c.outs.size(), c.doing());
    }

    @Test void goesOnDiggingAfterALogOut() {
        trip();
        c.leg(Trip.Leg.OUT);
        for (int x = -40; x <= 40; x++) for (int z = -40; z <= 40; z++) c.block(x, FakeClient.FLOOR + 3, z, "stone");
        for (int i = 0; i < 3; i++) {
            c.joinAgain();
            c.tick(1);
            assertFalse(flies(), "it stands there");
            c.tick(150);
            assertTrue(c.doing().contains("Digging up"), c.doing());
        }
    }

    @Test void takesOffAfterTheTripAlsoWhenTheConnectionGoes() {
        trip();
        c.put(20, "obsidian", 5);
        c.joinAgain();
        c.tick(5);
        assertNotNull(c.fly.trip());
        c.joinAgain();
        c.tick(5);
        assertEquals("Nether trip, at its end. Getting ready to take off", c.doing());
    }

    /** The trip is over and it isn't in the air yet. Nothing else would look after it there. */
    @Test void isLookedAfterWhenTheProxyRestartsBeforeTheTakeOff() {
        trip();
        c.put(20, "obsidian", 5);
        c.joinAgain();
        c.tick(5);
        assertEquals("at its end", c.fly.trip());
        c.end();
        c = new FakeClient(folder);
        c.pack();
        c.tick(70);
        assertEquals("at its end", c.fly.trip(), c.doing());
        assertTrue(c.doing().endsWith("Getting ready to take off"), "it tries again: " + c.doing());
        c.glide(true);
        c.at(8.5, 500, 8.5);
        c.tick(50);
        assertNull(c.fly.trip());
        c.end();
        c = new FakeClient(folder);
        assertNull(c.fly.trip());
        assertFalse(c.fly.ground().busy(), "it is in the air");
    }

    private FlightTasks tasks() throws IOException {
        return new FlightTasks(folder, c.fly, null, new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return true; }
        }, (ping, tone, title, text, dim, x, z) -> { }, f -> { }, new Disk((text, e) -> { throw new AssertionError(text, e); }));
    }

    @Test void aPauseHoldsTheTripInTheAir() throws IOException {
        trip();
        c.at(8.5, 500, 8.5);
        c.glide(true);
        c.tick(40);
        assertFalse(c.doing().endsWith("Circling"), c.doing());
        assertTrue(tasks().pause().ok());
        c.tick(5);
        assertTrue(c.doing().endsWith("Circling"), c.doing());
        assertFalse(c.fly.ground().busy(), "nothing lands it");
        assertEquals("to the first portal", c.fly.trip());
        tasks().resume();
        c.settle();
        c.tick(5);
        assertTrue(c.fly.ground().busy());
    }

    @Test void aPauseHoldsTheTripOnTheGround() throws IOException {
        trip();
        c.portal();
        c.tick(60);
        assertTrue(tasks().pause().ok());
        c.tick(5);
        assertEquals("Nether trip, to the first portal. Stepping out of the portal to wait", c.doing());
        c.at(8.5, FakeClient.FLOOR, 7.5);
        c.tick(30);
        assertEquals("Nether trip, to the first portal. Paused, waiting on the ground", c.doing());
        tasks().resume();
        c.settle();
        c.tick(5);
        assertNotEquals("Nether trip, to the first portal. Paused, waiting on the ground", c.doing());
        assertEquals("to the first portal", c.fly.trip());
    }

    @Test void noPauseAfterTheFirstPortal() throws IOException {
        across();
        assertFalse(tasks().pause().ok());
        assertFalse(c.fly.paused());
        c.leg(Trip.Leg.LAST);
        c.world(false);
        c.portal();
        c.tick(5);
        assertEquals("coming out", c.fly.trip());
        assertFalse(tasks().pause().ok());
    }

    /** On the way down to the second portal a fire is no reason to leave. That heals, and leaving there means coming back into the air. */
    @Test void aFireDoesNotEndTheLanding() {
        across();
        c.saved().x = c.saved().z = 64;
        c.leg(Trip.Leg.LAST);
        c.at(8.5, 100, 8.5);
        c.glide(true);
        CACHE.getPlayerCache().getThePlayer().getMetadata().put(0, new ByteEntityMetadata(0, MetadataTypes.BYTE, (byte) 0x81));
        c.health = 7;
        c.tick(80);
        assertEquals("to the second portal", c.fly.trip(), c.doing());
        assertEquals(List.of(), c.outs, c.doing());
    }

    /** From up there no place could be walked to, and it said that a flat floor had none. */
    @Test void comesDownBeforeItChoosesAPlace() {
        assertTrue(c.fly.ground().portal(false).ok());
        c.settle();
        c.tick(3);
        for (int i = 0; i < 70; i++) {
            c.at(8.5, FakeClient.FLOOR + 1.3, 8.5);
            c.tick(1);
        }
        c.at(8.5, FakeClient.FLOOR, 8.5);
        c.tick(5);
        assertTrue(c.doing().contains("Building a portal"), c.doing());
    }

    @Test void stopsInTheQueue() {
        across();
        c.online = false;
        c.queue(true);
        assertTrue(c.fly.stopTrip().ok());
        c.settle();
        assertEquals(List.of(0), c.outs, "no tick comes there, and the next login would go on with the trip");
        assertNotNull(c.fly.trip(), "it would fall without");
    }

    @Test void endsInTheQueueBeforeTheFirstPortal() {
        trip();
        c.online = false;
        c.queue(true);
        assertTrue(c.fly.stopTrip().ok());
        c.settle();
        assertNull(c.fly.trip());
        assertEquals(List.of(), c.outs);
    }

    @Test void doesNotComeBackForEverToTheSameMonster() {
        across();
        for (int i = 0; i < 10; i++) {
            c.monster(10.5, FakeClient.FLOOR, 10.5); // too close for doing something else
            c.tick(60);
            c.joinAgain();
        }
        assertEquals(List.of(5, 5), c.outs, "after two it goes on: " + c.doing());
    }

    /** AntiAFK may have been walking until then, and the server refuses clicks with a key down. */
    @Test void standsStillBeforeItPutsTheElytraOn() {
        for (int before = 0; before < 25; before++) {
            c.put(6, "netherite_chestplate", 1);
            c.tick(before);
            c.sent.clear();
            c.fly.takeOff();
            c.settle();
            int t = 0;
            while (c.sent.stream().noneMatch(ServerboundContainerClickPacket.class::isInstance) && t++ < 100) c.tick(1);
            assertTrue(t > 2 && t < 100, before + " ticks before, put on after " + t);
            c.end();
            start();
        }
    }

    @Test void countsAgainBeforeItGoesIn() {
        trip();
        c.portal();
        c.at(8.5, FakeClient.FLOOR, 9.5);
        c.put(13, "firework_rocket", 5);
        for (int i = 14; i < 20; i++) c.put(i, "firework_rocket", 0);
        c.tick(200);
        // Five are too few for a take-off as well.
        assertEquals(List.of(0), c.outs, c.doing());
        assertTrue(c.fly.state().warning().contains("rockets"), c.fly.state().warning());
    }

    @Test void goesInWithWhatIsLeftAfterTheFirstPortal() {
        c.put(20, "obsidian", 32);
        trip();
        c.put(20, "obsidian", 21);
        c.put(30, "netherrack", 60);
        c.portal();
        c.at(8.5, FakeClient.FLOOR, 9.5);
        c.tick(80);
        assertEquals("to the first portal", c.fly.trip(), c.fly.state().warning());
        assertEquals(List.of(), c.outs);
    }

    @Test void eatsTheApplesInTheRightOrder() {
        var meal = new Meal();
        c.put(22, "golden_carrot", 0);
        c.put(36, "enchanted_golden_apple", 5);
        c.put(37, "golden_apple", 5);
        assertTrue(hungry(meal));
        assertEquals(37, Bag.held(), "the enchanted ones are for emergencies");
        c.put(37, "golden_apple", 0);
        meal = new Meal();
        assertTrue(hungry(meal));
        assertEquals(36, Bag.held(), "better than nothing");
    }

    private static boolean hungry(Meal meal) {
        CACHE.getPlayerCache().getThePlayer().setFood(5);
        return meal.tick(true, 14);
    }
}
