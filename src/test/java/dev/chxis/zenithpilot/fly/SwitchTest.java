package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.Chunk;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerState;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundPlayerCommandPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.function.BooleanSupplier;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** Turning the saving of the elytra and the portals in the air off and on, at any moment. */
class SwitchTest {
    /** Ticks from a glide without an elytra to the server's word about that. */
    private static final int WORD = 4;

    @TempDir Path folder;
    private FakeClient c;
    private Steady steady;
    private int without, ticks;
    private boolean still;
    /** What the server has. It sees the clicks in the order they come. */
    private boolean elytraOn, glides;

    @BeforeEach void start() {
        c = new FakeClient(folder);
        c.pack();
        c.put(29, "netherite_chestplate", 0);
        c.put(37, "netherite_chestplate", 1);
        c.tick(60);
        steady = (Steady) FakeClient.get(c.fly, "steady");
    }

    @AfterEach void end() { c.end(); }

    /** High up in a glide. The server ends it when the elytra is off at the end of a tick, and says so some ticks later. */
    private void up() {
        c.wearElytra(400);
        c.at(8.5, 480.5, 8.5);
        c.glide(true);
        elytraOn = glides = true;
        without = 0;
        FakeClient.set(c.fly, "warning", "");
    }

    private void step() {
        int from = c.sent.size();
        var v = BOT.getVelocity();
        double vx = v.getX(), vy = v.getY(), vz = v.getZ();
        // Round in a circle, or it looks as if it hangs on something.
        if (!still) c.at(8.5 + 6 * Math.sin(++ticks / 10.0), 480.5, 8.5 + 6 * Math.cos(ticks / 10.0));
        v.set(vx, vy, vz);
        c.tick(1);
        for (var p : c.sent.subList(from, c.sent.size())) {
            if (p instanceof ServerboundUseItemPacket) elytraOn = !elytraOn;
            if (p instanceof ServerboundPlayerCommandPacket s && s.getState() == PlayerState.START_ELYTRA_FLYING) {
                assertTrue(elytraOn, "the server starts no glide with the chestplate on");
                glides = true;
                without = 0;
            }
        }
        c.call("moved");
        glides &= elytraOn;
        if (!glides && ++without == WORD) {
            byte none = 0;
            CACHE.getPlayerCache().getThePlayer().getMetadata().put(0, new org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ByteEntityMetadata(0,
                org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes.BYTE, none));
        }
    }

    private int until(int most, BooleanSupplier what) {
        for (int i = 0; i < most; i++) {
            if (what.getAsBoolean()) return i;
            step();
        }
        assertTrue(what.getAsBoolean(), () -> c.doing() + ", chestplate " + steady.plate() + ", glide " + Steady.gliding() + " " + glides + ", rest " + ((SaverWatch) FakeClient.get(c.fly, "watch")).rest() + ", outs " + c.outs + ", " + c.fly.state());
        return most;
    }

    private boolean plateWorn() { return Bag.chestplate(Bag.worn()); }

    @Test void endsWithTheElytraOnInAnyTickOfARound() {
        for (int into = 0; into < 24; into++) {
            c.config.saveElytra = true;
            up();
            until(200, this::plateWorn);
            for (int i = 0; i < into; i++) step();
            assertTrue(steady.plate(), "round " + into);
            c.fly.saveElytra(false);
            assertFalse(c.fly.savesElytra());
            until(12, () -> !steady.plate());
            assertTrue(elytraOn && glides && Steady.gliding(), "off after " + into);
            int starts = steady.rounds();
            for (int i = 0; i < 300; i++) {
                step();
                assertTrue(Bag.elytra(Bag.worn()) && elytraOn && glides && Steady.gliding(), "off after " + into + ", tick " + i);
            }
            assertEquals(starts, steady.rounds(), "nothing has to be started any more");
            assertEquals("", c.warning(), "off after " + into + ", " + c.doing());
            c.call("stop");
        }
    }

    @Test void onAgainItWaitsAsAlways() {
        up();
        until(200, this::plateWorn);
        c.fly.saveElytra(false);
        until(12, () -> !steady.plate());
        for (int i = 0; i < 100; i++) step();
        // A rest goes on.
        ((SaverWatch) FakeClient.get(c.fly, "watch")).failed("a test");
        c.fly.saveElytra(true);
        assertTrue(until(200, this::plateWorn) >= SaverWatch.FIRST_REST - 1);
        int starts = steady.rounds();
        for (int i = 0; i < 100; i++) step();
        assertTrue(steady.rounds() > starts + 5 && steady.plate());
    }

    /** It stands still in the air there, and wouldn't get to the usual way out. */
    @Test void putsTheElytraOnWhileItWaitsForLand() {
        up();
        until(200, this::plateWorn);
        var all = CACHE.getChunkCache().getCache();
        for (int z = -3; z <= 3; z++) for (int x = 1; x <= 3; x++) all.remove(Chunk.chunkPosToLong(x, z));
        still = true;
        c.at(15.5, 480.5, 8.5);
        BOT.getVelocity().set(1.5, 0, 0);
        c.call("look");
        until(20, () -> (int) FakeClient.get(c.fly, "missingTicks") > 1);
        assertTrue(steady.plate());
        c.fly.saveElytra(false);
        until(10, () -> !steady.plate()); // it would do that by itself, but later
        assertTrue(elytraOn && glides && Bag.elytra(Bag.worn()));
        for (int i = 0; i < 100; i++) {
            step();
            assertTrue(elytraOn && !steady.plate());
        }
    }

    @Test void isChangedBetweenTwoTicks() {
        c.atOnce = false;
        assertTrue(c.fly.saveElytra(false).ok());
        assertTrue(c.fly.airPortals(false).ok());
        assertTrue(c.config.saveElytra && c.config.skyPortal, "a tick may be in the middle of it");
        while (!c.waiting.isEmpty()) c.waiting.remove().run();
        assertFalse(c.config.saveElytra || c.config.skyPortal);
    }

    @Test void portalsDoNotChangeDuringATrip() {
        assertNull(c.fly.refuseTrip(40_000, 0));
        c.fly.beginTrip(40_000, 0);
        c.settle();
        var a = c.fly.airPortals(false);
        assertFalse(a.ok());
        assertTrue(a.text().contains("It is on a trip"), a.text());
        assertTrue(c.fly.airPortals());
        assertTrue(c.fly.airPortals(true).ok(), "it is on already");
        c.fly.takeOff();
        assertTrue(c.fly.airPortals(false).ok());
        assertFalse(c.fly.airPortals());
    }

    @Test void rememberedLandDoesNotChangeDuringATrip() {
        assertFalse(c.fly.remembersNether(), "off at first");
        assertTrue(c.fly.rememberNether(true).ok());
        assertTrue(c.fly.remembersNether());
        c.fly.beginTrip(40_000, 0);
        c.settle();
        assertFalse(c.fly.rememberNether(false).ok());
        assertTrue(c.fly.remembersNether());
        c.fly.takeOff();
        assertTrue(c.fly.rememberNether(false).ok());
        assertFalse(c.fly.remembersNether());
    }

    @Test void portalsDoNotChangeWhileItStandsOnItsOrder() {
        assertTrue(c.fly.land().ok());
        assertTrue(c.fly.airPortals(false).text().contains("standing where it landed"));
        assertTrue(c.fly.airPortals());
        c.fly.takeOff();
        assertTrue(c.fly.airPortals(false).ok());
    }

    @Test void aTripThatBeginsFirstWins() {
        c.atOnce = false;
        c.fly.beginTrip(40_000, 0);
        assertTrue(c.fly.airPortals(false).ok());
        while (!c.waiting.isEmpty()) c.waiting.remove().run();
        assertTrue(c.fly.airPortals());
        assertTrue(c.warning().contains("still turned on"), c.warning());
    }

    @Test void tellsOnceThatTheSavingHasStopped() {
        up();
        var watch = (SaverWatch) FakeClient.get(c.fly, "watch");
        for (int i = 0; i < SaverWatch.ENDS; i++) {
            assertEquals("", c.warning());
            until(200 + SaverWatch.LONGEST_REST, this::plateWorn);
            watch.failed("A test");
            until(20, () -> !steady.plate());
        }
        assertTrue(c.warning().contains("has stopped working. A test.") && c.warning().contains("pilot swap off"), c.warning());
        FakeClient.set(c.fly, "warning", "");
        for (int i = 0; i < 3; i++) {
            until(200 + SaverWatch.LONGEST_REST, this::plateWorn);
            watch.failed("A test");
            until(20, () -> !steady.plate());
        }
        assertEquals("", c.warning());
    }
}
