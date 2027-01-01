package dev.chxis.zenithpilot.world;

import com.zenith.mc.biome.Biome;
import com.zenith.mc.biome.BiomeRegistry;
import com.zenith.mc.dimension.DimensionData;
import com.zenith.mc.dimension.DimensionRegistry;
import com.zenith.network.client.ClientSession;
import com.zenith.network.codec.PacketHandlerCodec;
import com.zenith.network.codec.PacketHandlerStateCodec;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.xaero.Surface;
import dev.chxis.zenithpilot.xaero.SurfaceReader;
import dev.chxis.zenithpilot.xaero.XaeroBlocks;
import org.geysermc.mcprotocollib.protocol.data.ProtocolState;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerSpawnInfo;
import org.geysermc.mcprotocollib.protocol.data.game.level.block.BlockChangeEntry;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundRespawnPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundBlockUpdatePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelChunkWithLightPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSectionBlocksUpdatePacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import static com.zenith.Globals.CACHE;

/** Looks at each chunk before ZenithProxy does anything with it, while its lists still have the server's order. */
public final class ChunkListener {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final int PRIORITY = 1000;
    /** How long after a chunk came flowing water still tells something about it, and how many chunks to watch. */
    private static final long FLOWS = 15_000;
    private static final int WATCHED = 600;

    private record At(int x, int z) { }

    private final SavedWorldMap map;
    private final BlockFacts facts;
    /** Chunks whose age isn't known yet, and when they came. All of this is only used on the connection's thread. */
    private final Map<At, Long> watched = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<At, Long> eldest) { return size() > WATCHED; }
    };
    /** Null when nothing is kept for the owner's Xaero map. */
    private final XaeroBlocks xaero;
    private DimensionData dimension;
    private long seed;
    private boolean complained;

    public ChunkListener(SavedWorldMap map, BlockFacts facts, XaeroBlocks xaero) {
        this.map = map;
        this.facts = facts;
        this.xaero = xaero;
    }

    /** To register in PacketCodecRegistries.CLIENT_REGISTRY. */
    public PacketHandlerCodec codec() {
        return PacketHandlerCodec.clientBuilder()
            .setId("zenith-pilot-map")
            .setPriority(PRIORITY)
            .state(ProtocolState.GAME, PacketHandlerStateCodec.clientBuilder()
                .inbound(ClientboundLoginPacket.class, (packet, session) -> after(packet, () -> {
                    world(packet.getCommonPlayerSpawnInfo());
                    map.joined();
                }))
                .inbound(ClientboundRespawnPacket.class, (packet, session) -> after(packet, () -> world(packet.getCommonPlayerSpawnInfo())))
                .inbound(ClientboundLevelChunkWithLightPacket.class, (packet, session) -> after(packet, () -> chunk(packet)))
                .inbound(ClientboundBlockUpdatePacket.class, (packet, session) -> after(packet, () -> changed(packet.getEntry())))
                .inbound(ClientboundSectionBlocksUpdatePacket.class, (packet, session) -> after(packet, () -> {
                    for (BlockChangeEntry entry : packet.getEntries()) changed(entry);
                }))
                .build())
            .build();
    }

    /** Whatever goes wrong here, the packet has to go on. */
    private <P> P after(P packet, Runnable look) {
        try {
            look.run();
        } catch (RuntimeException e) {
            if (!complained) LOG.error("The map can't read a packet. This is only said once.", e);
            complained = true;
        }
        return packet;
    }

    private void world(PlayerSpawnInfo into) {
        dimension = DimensionRegistry.REGISTRY.get(into.getDimension());
        seed = into.getHashedSeed();
        watched.clear();
    }

    private void chunk(ClientboundLevelChunkWithLightPacket packet) {
        // Null when the plugin was loaded after joining.
        DimensionData in = dimension != null ? dimension : CACHE.getChunkCache().getCurrentDimension();
        String name = in == null ? null : SavedWorldMap.dimension(in.name());
        if (name == null) return;
        var sections = packet.getSections();
        long now = System.currentTimeMillis();
        Age age = AgeRules.age(sections, in.minSection(), name, packet.getX(), packet.getZ(), facts, biomes());
        boolean nether = name.equals("the_nether");
        map.arrived(new SavedWorldMap.Look(name, packet.getX(), packet.getZ(), TopDown.draw(sections, nether, facts), age, now, surface(packet, in, nether),
            Portals.in(sections, in.sectionCount(), facts)));
        At at = new At(packet.getX(), packet.getZ());
        watched.remove(at);
        if (age == Age.UNKNOWN && !AgeRules.hasFlown(sections, facts)) watched.put(at, now);
    }

    private Surface surface(ClientboundLevelChunkWithLightPacket packet, DimensionData in, boolean nether) {
        if (xaero == null) return null;
        try {
            return SurfaceReader.read(packet.getSections(), packet.getLightData(), in.minSection(), packet.getX(), packet.getZ(), nether,
                dimension != null ? seed : CACHE.getChunkCache().getHashedSeed(), xaero, id -> name(BiomeRegistry.REGISTRY.get(id)));
        } catch (RuntimeException e) {
            // The bot's own map goes on without it.
            if (!complained) LOG.error("A chunk can't be read for the Xaero map. This is only said once.", e);
            complained = true;
            return null;
        }
    }

    private static String name(Biome biome) { return biome == null ? "the_void" : biome.name(); }

    private void changed(BlockChangeEntry entry) {
        if (facts.is(entry.getBlock(), BlockFacts.PORTAL)) lit(entry);
        if (watched.isEmpty() || !facts.is(entry.getBlock(), BlockFacts.FLOWING)) return;
        At at = new At(entry.getX() >> 4, entry.getZ() >> 4);
        Long came = watched.remove(at);
        long now = System.currentTimeMillis();
        DimensionData in = dimension != null ? dimension : CACHE.getChunkCache().getCurrentDimension();
        if (came != null && now - came < FLOWS && in != null) map.flowed(SavedWorldMap.dimension(in.name()), at.x(), at.z(), now);
    }

    private void lit(BlockChangeEntry entry) {
        DimensionData in = dimension != null ? dimension : CACHE.getChunkCache().getCurrentDimension();
        if (in != null) map.lit(SavedWorldMap.dimension(in.name()), entry.getX() >> 4, entry.getZ() >> 4, System.currentTimeMillis());
    }

    private static AgeRules.Biomes biomes() {
        return new AgeRules.Biomes(id(BiomeRegistry.PLAINS), id(BiomeRegistry.NETHER_WASTES), id(BiomeRegistry.THE_END));
    }

    private static int id(Supplier<Biome> biome) {
        Biome found = biome.get();
        return found == null ? -1 : found.id();
    }
}
