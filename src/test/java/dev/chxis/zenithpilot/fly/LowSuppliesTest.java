package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.WorldTimeData;
import com.zenith.mc.block.BlockRegistry;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** Running low in the overworld: down first, and then out. Nothing moves here by itself. */
class LowSuppliesTest {
    private static final int UP = 300;
    @TempDir Path folder;
    private FakeClient c;

    @BeforeEach void start() {
        c = new FakeClient(folder);
        c.pack();
        time(1000);
        c.at(8.5, UP, 8.5);
        c.glide(true);
    }

    @AfterEach void end() { c.end(); }

    private static void time(long day) {
        var t = new WorldTimeData();
        t.setDayTime(day);
        t.setGameTime(day);
        CACHE.getChunkCache().setWorldTimeData(t);
    }

    private void rockets(int left) {
        for (int i = 9; i < 46; i++) if (Bag.rocket(Bag.item(i))) c.put(i, "firework_rocket", 0);
        c.put(13, "firework_rocket", left);
    }
    /** The only one. */
    private void elytra(int left) {
        for (int i = 9; i < 46; i++) if (Bag.elytra(Bag.item(i))) c.put(i, "elytra", 0);
        c.wearElytra(left);
    }
    /** It hangs in the air, and would be taken to stand there after a minute. */
    private void flies(int ticks) {
        for (int i = 0; i < ticks; i++) {
            c.at(8.5, UP + i % 2 * 0.3 + 0.1, 8.5);
            c.tick(1);
        }
    }
    private boolean lands() { return c.fly.ground().landsLow(); }
    private boolean descends() { return c.doing().startsWith("Landing"); }

    private void down() {
        c.at(8.5, FakeClient.FLOOR, 8.5);
        c.glide(false);
    }

    @Test void landsAndThenLogsOut() {
        flies(300);
        assertFalse(lands(), c.doing());
        rockets(12);
        flies(80);
        assertFalse(lands(), "an item may be on its way");
        flies(200);
        assertTrue(lands() && descends(), c.doing());
        assertEquals(List.of(), c.outs);
        assertEquals("", c.warning(), "one message, and that is at the end");
        down();
        c.tick(20);
        assertEquals(List.of(), c.outs, "it stands first: " + c.doing());
        c.tick(20);
        c.tick(60);
        assertEquals(List.of(0), c.outs, c.doing());
        assertTrue(c.warning().contains("only 12 rockets left, so it landed first. It stands on the ground") && c.warning().contains("stays out until you start it"), c.warning());
    }

    /** Started without anything new in the bag it stays there, and with that it flies on. */
    @Test void goesOnAfterARefill() {
        rockets(5);
        flies(300);
        down();
        c.tick(100);
        assertEquals(List.of(0), c.outs);
        c.fly.startAgain();
        c.joinAgain();
        c.tick(90);
        assertEquals(List.of(0), c.outs, "the bag may not be here yet");
        c.tick(60);
        assertEquals(List.of(0, 0), c.outs, c.doing());
        assertTrue(c.warning().contains("still running low, only 5 rockets left"), c.warning());
        rockets(64);
        c.fly.startAgain();
        c.joinAgain();
        c.tick(150);
        assertEquals(List.of(0, 0), c.outs, c.doing());
        assertFalse(c.fly.ground().busy());
        assertTrue(c.doing().contains("take off") || c.doing().contains("Taking off"), c.doing());
    }

    /** In the middle of all that, also when Zenith starts anew. */
    @Test void goesOnAfterAKick() {
        rockets(5);
        flies(300);
        assertTrue(descends(), c.doing());
        c.joinAgain();
        flies(100);
        assertTrue(lands() && descends(), c.doing());
        c.end();
        var again = new FlyModule(c.config, folder.resolve("records"));
        assertTrue(again.ground().landsLow(), "it is in the file");
        down();
        c.joinAgain();
        c.tick(20);
        assertEquals(List.of(), c.outs);
        c.tick(120);
        assertEquals(List.of(0), c.outs, c.doing());
    }

    @Test void landsWithTheLastElytra() {
        elytra(300);
        flies(300);
        assertTrue(lands(), c.doing());
        down();
        c.tick(150);
        assertTrue(c.warning().contains("only the last elytra left"), c.warning());
    }

    /** As it was before this: it flies on and looks, and leaves in the air when the last elytra is used up. */
    @Test void leavesInTheAirOverAnOcean() {
        c.world(false, 3, (x, y, z) -> y < FakeClient.FLOOR ? BlockRegistry.WATER.minStateId() : 0);
        rockets(5);
        flies(1000);
        assertTrue(lands() && !descends(), c.doing());
        assertEquals(List.of(), c.outs);
        elytra(10);
        flies(5);
        assertEquals(List.of(0), c.outs, c.doing() + " " + c.warning() + " " + c.fly.state());
        assertTrue(c.warning().contains("every elytra is used up"), c.warning());
    }

    @Test void waitsForTheDayAndForItsHealth() {
        time(15_000);
        rockets(5);
        flies(400);
        assertTrue(lands() && c.doing().contains("daylight") || lands() && !descends(), c.doing());
        c.health = 12;
        flies(2);
        time(1000);
        flies(200);
        assertFalse(descends(), c.doing());
        c.health = 20;
        flies(100);
        assertTrue(descends(), c.doing());
        assertEquals(List.of(), c.outs);
    }

    /** Every other reason to leave goes first, on the way down as well. */
    @Test void leavesForEverythingElse() {
        rockets(5);
        flies(300);
        assertTrue(descends(), c.doing());
        c.health = 6;
        flies(3);
        assertEquals(List.of(0), c.outs);
        assertTrue(c.warning().contains("health was 6"), c.warning());
    }

    @Test void leavesAtOnceForAStranger() {
        rockets(5);
        flies(300);
        assertTrue(descends(), c.doing());
        var other = new com.zenith.cache.data.entity.EntityPlayer(false);
        other.setEntityId(500).setEntityType(EntityType.PLAYER).setUuid(new java.util.UUID(5, 5)).setX(30).setY(UP).setZ(8);
        CACHE.getEntityCache().add(other);
        flies(2);
        assertEquals(List.of(c.config.strangerMinutes), c.outs, c.doing());
        assertTrue(lands(), "and it goes on with that when it comes back");
    }

    /** No place with a monster, and with rockets it turns away from one that comes. */
    @Test void notBesideAMonster() {
        for (int i = 0; i < 9; i++) c.monster(EntityType.ZOMBIE, 100 + i, i % 3 * 20 - 12, FakeClient.FLOOR, i / 3 * 20 - 12, false);
        rockets(12);
        flies(300);
        assertTrue(lands(), c.doing());
        var descent = FakeClient.get(c.fly.ground(), "descent");
        if (descent instanceof dev.chxis.zenithpilot.ground.Descent d) for (var e : CACHE.getEntityCache().getEntities().values())
            if (e.getEntityId() >= 100) assertTrue(Math.hypot(e.getX() - d.site().x(), e.getZ() - d.site().z()) >= 24, d.site().toString());
    }

    /** Each climb back up costs rockets, so it doesn't go on with that for ever. */
    @Test void givesUpAfterThreeLandings() {
        rockets(12);
        for (int i = 0; i < 3; i++) {
            FakeClient.set(c.fly, "launching", false);
            flies(300);
            assertTrue(descends(), i + " " + c.doing());
            assertEquals("", c.warning());
            for (int k = 0; k < 25; k++) c.monster(EntityType.ZOMBIE, 100 + k, k % 5 * 16 - 24, FakeClient.FLOOR, k / 5 * 16 - 24, false);
            c.at(8.5, FakeClient.FLOOR + 50, 8.5);
            c.tick(8);
            assertFalse(descends(), c.doing());
            for (int k = 0; k < 25; k++) CACHE.getEntityCache().getEntities().remove(100 + k);
        }
        assertTrue(c.warning().contains("only 12 rockets left") && c.warning().contains("third time"), c.warning());
        FakeClient.set(c.fly, "launching", false);
        flies(600);
        assertFalse(lands(), c.doing());
        assertEquals(List.of(), c.outs);
    }

    /** Without rockets it couldn't get away again, so it lands beside the monster, and leaves there. */
    @Test void landsAnywayWithoutRockets() {
        rockets(0);
        flies(300);
        assertTrue(descends(), c.doing());
        for (int k = 0; k < 25; k++) c.monster(EntityType.ZOMBIE, 100 + k, k % 5 * 16 - 24, FakeClient.FLOOR, k / 5 * 16 - 24, false);
        c.at(8.5, FakeClient.FLOOR + 50, 8.5);
        c.tick(20);
        assertTrue(descends(), c.doing());
        down();
        c.tick(150);
        assertEquals(List.of(0), c.outs.stream().distinct().toList(), c.doing() + c.warning());
    }

    @SuppressWarnings("unchecked")
    private static void someonePlays(boolean on) throws ReflectiveOperationException {
        var f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        var player = (com.zenith.network.server.ServerSession) ((sun.misc.Unsafe) f.get(null)).allocateInstance(com.zenith.network.server.ServerSession.class);
        player.setLoggedIn(true);
        ((java.util.concurrent.atomic.AtomicReference<Object>) FakeClient.get(com.zenith.Proxy.getInstance(), "currentPlayer")).set(on ? player : null);
    }

    /** It is theirs then, in the air and after they logged in to put something in the bag. */
    @Test void leavesItToWhoeverPlays() throws Exception {
        try {
            rockets(5);
            flies(90);
            someonePlays(true);
            flies(300);
            assertFalse(lands(), c.doing());
            someonePlays(false);
            flies(300);
            assertTrue(descends(), c.doing());
            someonePlays(true);
            c.call("look");
            assertFalse(c.fly.ground().busy());
            someonePlays(false);
            flies(300);
            down();
            c.tick(100);
            assertEquals(List.of(0), c.outs);
            c.fly.startAgain();
            someonePlays(true);
            c.call("look");
            rockets(64);
            someonePlays(false);
            c.joinAgain();
            c.tick(200);
            assertEquals(List.of(0), c.outs);
            assertTrue(c.doing().startsWith("On the ground. It takes off when you start"), c.doing());
        } finally {
            someonePlays(false);
        }
    }

    /** Somebody who wants it to fly on is right, until there was enough in between. */
    @Test void fliesOnWhenItIsTold() {
        rockets(5);
        flies(300);
        assertTrue(lands());
        c.fly.takeOff();
        c.settle();
        // It climbs away first, and nothing moves it up here.
        FakeClient.set(c.fly, "launching", false);
        flies(400);
        assertFalse(lands(), c.doing());
        rockets(64);
        flies(40);
        rockets(5);
        flies(200);
        assertTrue(lands(), c.doing());
    }

    /** Such as a spiral when the trail ends. Nobody told it to fly on then. */
    @Test void stillLandsWhenTheTaskGoesOnByItself() {
        rockets(5);
        flies(300);
        assertTrue(lands());
        c.fly.nextByItself();
        c.settle();
        assertTrue(lands(), c.doing());
    }

    /** With work on the ground off nothing is different. */
    @Test void onlyWithWorkOnTheGround() {
        c.config.ground = false;
        rockets(5);
        flies(600);
        assertFalse(lands());
        assertFalse(c.doing().contains("land"), c.doing());
        assertEquals(List.of(), c.outs);
    }

    /** The bag comes after the login. Without anything in it nothing is known. */
    @Test void waitsForTheBag() {
        for (int i = 6; i < 46; i++) c.put(i, "stone", 0);
        flies(300);
        assertFalse(lands());
    }

    @Test void notInTheNether() {
        c.world(true);
        c.at(8.5, 200, 8.5);
        rockets(5);
        c.glide(true);
        for (int i = 0; i < 300; i++) {
            c.at(8.5, 200.1 + i % 2 * 0.3, 8.5);
            c.tick(1);
        }
        assertFalse(lands());
    }
}
