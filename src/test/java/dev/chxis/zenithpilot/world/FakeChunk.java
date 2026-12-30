package dev.chxis.zenithpilot.world;

import org.geysermc.mcprotocollib.protocol.data.game.chunk.BitStorage;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.DataPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.PalettedWorldState;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.MapPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.Palette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.ListPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.PaletteType;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.SingletonPalette;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/** Chunks with their lists in the order the server would have them. */
public final class FakeChunk {
    static final int AIR = 0, STONE = 1, GRASS = 2, WATER = 3, FLOWING = 4, DEEPSLATE = 5, NETHERRACK = 6, GOLD_ORE = 7, BEDROCK = 8, END_STONE = 9;
    static final int PLAINS = 40, FOREST = 21, WASTES = 34, END = 55, HIGHLANDS = 17;
    static final AgeRules.Biomes BIOMES = new AgeRules.Biomes(PLAINS, WASTES, END);

    public interface Blocks { int at(int x, int y, int z); }

    private FakeChunk() { }

    static BlockFacts facts() {
        BlockFacts f = new BlockFacts(64);
        f.set(STONE, "stone", 11, false, false);
        f.set(GRASS, "grass_block", 1, false, false);
        f.set(WATER, "water", 12, true, false);
        f.set(FLOWING, "water", 12, true, true);
        f.set(DEEPSLATE, "deepslate", 59, false, false);
        f.set(NETHERRACK, "netherrack", 35, false, false);
        f.set(GOLD_ORE, "nether_gold_ore", 35, false, false);
        f.set(BEDROCK, "bedrock", 11, false, false);
        f.set(END_STONE, "end_stone", 2, false, false);
        for (int i = 20; i < 64; i++) f.set(i, "wool", 8, false, false);
        return f;
    }

    /** @param fresh whether the server just made it, and so has air and plains first in its lists */
    public static ChunkSection[] make(int sections, boolean fresh, int biome, Blocks blocks) {
        ChunkSection[] all = new ChunkSection[sections];
        for (int i = 0; i < sections; i++) {
            int bottom = i * 16, count = 0;
            int[] states = new int[4096];
            for (int j = 0; j < 4096; j++) {
                states[j] = blocks.at(j & 15, bottom + (j >> 8), j >> 4 & 15);
                if (states[j] != AIR) count++;
            }
            int[] biomes = new int[64];
            Arrays.fill(biomes, biome);
            all[i] = new ChunkSection(count, data(PaletteType.BLOCK_STATE, states, fresh ? AIR : -1), data(PaletteType.BIOME, biomes, fresh ? PLAINS : -1));
        }
        return all;
    }

    private static DataPalette data(PaletteType type, int[] values, int first) {
        Set<Integer> list = new LinkedHashSet<>();
        if (first >= 0) list.add(first);
        for (int v : values) list.add(v);
        PalettedWorldState world = new PalettedWorldState(24, 30_000, 0, 65, 0);
        if (list.size() == 1) return new DataPalette(new SingletonPalette(values[0]), null, type, world);
        int bits = Math.max(type.getMinBitsPerEntry(), 32 - Integer.numberOfLeadingZeros(list.size() - 1));
        Palette palette = type == PaletteType.BIOME ? new ListPalette(bits) : new MapPalette(bits);
        for (int state : list) palette.stateToId(state);
        BitStorage storage = new BitStorage(bits, values.length);
        for (int i = 0; i < values.length; i++) storage.set(i, palette.stateToId(values[i]));
        return new DataPalette(palette, storage, type, world);
    }
}
