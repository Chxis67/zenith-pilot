package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.Chunk;
import dev.chxis.zenithpilot.nether.LandMemory;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClickPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerRotPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** What the nether flight sends while it stands still in the air. */
class NetherWingsTest {
    @TempDir Path folder;
    private FakeClient c;
    private NetherWings wings;

    @BeforeEach void start() {
        c = new FakeClient(folder);
        c.pack();
        c.world(true);
        c.at(8.5, FakeClient.FLOOR + 16.3, 8.5);
        wings = new NetherWings(c.fly);
    }

    /** The land around it is gone. */
    private void edge() {
        CACHE.getChunkCache().getCache().remove(Chunk.chunkPosToLong(0, 0));
        wings.left(0, 0);
    }

    @AfterEach void end() { c.end(); }

    /** The tick in which something like that is sent first, or -1. */
    private int first(Class<? extends Packet> what, int ticks) {
        c.sent.clear();
        for (int t = 0; t < ticks; t++) {
            wings.tick(1000, 1000, 50);
            if (c.sent.stream().anyMatch(what::isInstance)) return t;
        }
        return -1;
    }

    /** Would the glide end with the swap, that look would start the server's count for floating. */
    @Test void changesTheElytraOnlyAfterTheLook() {
        c.glide(true);
        first(ServerboundContainerClickPacket.class, 20); // it has flown before, and knew where to
        edge();
        c.wearElytra(20);
        int look = -1, swap = -1;
        c.sent.clear();
        for (int t = 0; t < 60; t++) {
            wings.tick(1000, 1000, 50);
            if (look < 0 && c.sent.stream().anyMatch(ServerboundMovePlayerRotPacket.class::isInstance)) look = t;
            if (swap < 0 && c.sent.stream().anyMatch(ServerboundContainerClickPacket.class::isInstance)) swap = t;
        }
        assertTrue(look >= 0 && swap > look, "look " + look + ", swap " + swap);
        assertEquals(-1, first(ServerboundMovePlayerRotPacket.class, 100), "no look after that");
    }

    /** The same direction twice in a row is something the game never sends. */
    @Test void looksALittleAsideEachTime() {
        c.glide(true);
        for (int i = 0; i < 3; i++) {
            c.fly.wing(20 + i, 5, false, false);
            c.sent.clear();
            for (int t = 0; t < 40; t++) c.fly.freeze();
            var looks = c.sent.stream().filter(ServerboundMovePlayerRotPacket.class::isInstance).map(ServerboundMovePlayerRotPacket.class::cast).toList();
            assertEquals(1, looks.size());
            assertNotEquals(com.zenith.Globals.BOT.getYaw(), looks.getFirst().getYaw());
        }
    }

    @Test void changesOneThatIsUsedUpAtOnce() {
        edge();
        c.wearElytra(1);
        assertTrue(first(ServerboundContainerClickPacket.class, 60) >= 0);
    }

    /** Only the nether, and also after a new trip began. */
    @Test void writesDownTheLandItSees() {
        var memory = new LandMemory(folder.resolve("nether-land"), 1, () -> 0);
        wings.remember(memory);
        c.world(false);
        wings.tick(1000, 1000, 50);
        memory.close();
        assertFalse(java.nio.file.Files.exists(folder.resolve("nether-land")));
        c.world(true);
        wings.begin();
        wings.tick(1000, 1000, 50);
        memory.close();
        assertTrue(java.nio.file.Files.exists(folder.resolve("nether-land").resolve("0_0.land")));
    }

    /** After a login in the air it doesn't know whether it glides. */
    @Test void sendsNoLookWithoutAGlide() {
        edge();
        assertEquals(-1, first(ServerboundMovePlayerRotPacket.class, 200));
    }
}
