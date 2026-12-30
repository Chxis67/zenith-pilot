package dev.chxis.zenithpilot.xaero;

import com.viaversion.nbt.mini.MNBT;
import com.zenith.mc.biome.BiomeRegistry;
import com.zenith.mc.dimension.DimensionRegistry;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.world.BlockFacts;
import dev.chxis.zenithpilot.world.ChunkListener;
import dev.chxis.zenithpilot.world.SavedWorldMap;
import io.netty.buffer.Unpooled;
import org.geysermc.mcprotocollib.protocol.data.ProtocolState;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.PalettedWorldState;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.GameMode;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerSpawnInfo;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockEntityInfo;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundRespawnPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelChunkWithLightPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** From the bytes of the server's packets to the files. */
class ArrivingTest {
    @TempDir Path folder;

    @Test void chunksFromTheServerAreKept() throws Exception {
        PilotState flying = new PilotState("Tester", true, false, 0, false, true, false, "minecraft:overworld", 100, 200, 100, 0, 30, 20, 20, 5, 400, 100, 1, "", null);
        SavedWorldMap map = new SavedWorldMap(folder, 100, () -> flying, () -> null, List::of);
        SurfaceLog log = new SurfaceLog(folder.resolve("xaero"), 100, MadeUp.BLOCKS);
        map.keepSurfaces(log);
        var codec = new ChunkListener(map, BlockFacts.ofGame(), MadeUp.BLOCKS).codec().getCodec(ProtocolState.GAME);
        long seed = 99887766;
        var world = DimensionRegistry.OVERWORLD.get();
        codec.handleInbound(new ClientboundRespawnPacket(new PlayerSpawnInfo(world.id(), net.kyori.adventure.key.Key.key("minecraft:overworld"), seed, GameMode.SURVIVAL, GameMode.SURVIVAL,
            false, false, null, 0, 63), false, false), null);

        MadeUp.Chunk c = MadeUp.land(-7, 11);
        Surface expected = c.read(false, seed);
        int[] numbers = Arrays.stream(MadeUp.BIOMES).mapToInt(b -> BiomeRegistry.REGISTRY.get(b).id()).toArray();
        for (int[] s : c.biomes) for (int i = 0; i < 64; i++) s[i] = numbers[s[i]];
        var sent = new ClientboundLevelChunkWithLightPacket(c.x, c.z, c.sections(), new MNBT(new byte[]{10, 0}), new BlockEntityInfo[0], c.lights());
        var bytes = Unpooled.buffer();
        sent.serialize(bytes);
        codec.handleInbound(new ClientboundLevelChunkWithLightPacket(bytes, new PalettedWorldState(24, 27_914, 0, 65, 0)), null);
        map.close();

        var all = SurfaceLogTest.after(log, new String[]{""}, 1 << 20);
        assertEquals(1, all.size());
        assertNotNull(all.getFirst().state);
        // Stone without any deepslate below.
        assertEquals(Age.OLD_1_12.ordinal(), all.getFirst().age);
        assertEquals("overworld", all.getFirst().dimension);
        SurfaceLogTest.same(expected, all.getFirst());
    }
}
