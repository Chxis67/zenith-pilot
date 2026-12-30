package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.DataPalette;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.palette.Palette;

/**
 * Tells from an arriving chunk whether the server just made it.
 *
 * <p>A chunk being made starts as all air in the biome plains, and each new block or biome goes at the end of its list
 * (palette). So air and plains stay first in the list even when they aren't used. A chunk read from disk has a list made
 * when it was saved, in the order the blocks come, with nothing unused in it.
 */
final class AgeRules {
    /** With more blocks than this the list was made again while the chunk was being made, so its order says nothing. */
    private static final int LONGEST = 16;
    /** Stone between height 5 and 7 that has to be there before the lack of deepslate means something. */
    private static final int STONE = 64;
    /** Chunks from the middle of the End to where its biomes begin, and a bit more. */
    private static final int MAIN_ISLAND = 70;

    /** The numbers of the biomes it looks for. The server may choose them, so they are not fixed. */
    record Biomes(int plains, int netherWastes, int theEnd) { }

    private AgeRules() { }

    static Age age(ChunkSection[] sections, int minSection, String dimension, int x, int z, BlockFacts facts, Biomes biomes) {
        if (isFrom112(sections, minSection, dimension, x, z, facts, biomes)) return Age.OLD_1_12;
        int made = 0, read = 0;
        for (ChunkSection section : sections) {
            int sign = blocks(section);
            if (sign > 0) made++;
            if (sign < 0) read++;
        }
        // Blocks go first: neighbours make a chunk's biomes long before its blocks.
        if (made != read) return made > read ? Age.NEW : Age.OLD;
        made = read = 0;
        for (ChunkSection section : sections) {
            int sign = biomes(section.getBiomeData(), biomes.plains());
            if (sign > 0) made++;
            if (sign < 0) read++;
        }
        return made == read ? Age.UNKNOWN : made > read ? Age.NEW : Age.OLD;
    }

    /** 1 for just made, -1 for read from disk, 0 when it can't tell. */
    private static int blocks(ChunkSection section) {
        Palette list = section.getChunkData().getPalette();
        int size = list.size();
        if (size == 0 || size > LONGEST) return 0;
        int first = list.idToState(0);
        if (first != 0) return -1;
        return size > 1 && section.getBlock(0, 0, 0) != 0 ? 1 : 0;
    }

    private static int biomes(DataPalette data, int plains) {
        Palette list = data.getPalette();
        int size = list.size();
        if (size == 0 || size > 64 || plains < 0) return 0;
        boolean listed = false;
        for (int i = 0; i < size; i++) listed |= list.idToState(i) == plains;
        if (!listed) return -1;
        if (size == 1) return 0;
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) if (biome(data, x, y, z) == plains) return 0;
        return 1;
    }

    /** DataPalette.get finds blocks, 16 to a side. Biomes are 4 to a side. */
    private static int biome(DataPalette data, int x, int y, int z) {
        return data.getStorage() == null ? data.getPalette().idToState(0) : data.getPalette().idToState(data.getStorage().get(y << 4 | z << 2 | x));
    }

    private static boolean isFrom112(ChunkSection[] sections, int minSection, String dimension, int x, int z, BlockFacts facts, Biomes biomes) {
        return switch (dimension) {
            case "overworld" -> {
                // Since 1.18 the stone turns to deepslate between height 8 and 0. Older chunks only got new ground below 0.
                int at = -minSection, stone = 0;
                if (at < 0 || at >= sections.length) yield false;
                for (int by = 5; by < 8; by++) for (int bz = 0; bz < 16; bz++) for (int bx = 0; bx < 16; bx++) {
                    int state = sections[at].getBlock(bx, by, bz);
                    if (facts.is(state, BlockFacts.DEEP)) yield false;
                    if (facts.is(state, BlockFacts.STONE)) stone++;
                }
                yield stone >= STONE;
            }
            case "the_nether" -> {
                int netherrack = 0;
                for (ChunkSection section : sections) {
                    if (!onlyHas(section.getBiomeData(), biomes.netherWastes())) yield false;
                    Palette list = section.getChunkData().getPalette();
                    if (list.size() > 4096) yield false;
                    boolean here = false;
                    for (int i = 0; i < list.size(); i++) {
                        int state = list.idToState(i);
                        if (facts.is(state, BlockFacts.NEW_NETHER)) yield false;
                        here |= facts.is(state, BlockFacts.NETHERRACK);
                    }
                    if (here) netherrack++;
                }
                yield netherrack >= 4;
            }
            case "the_end" -> {
                if ((long) x * x + (long) z * z < MAIN_ISLAND * MAIN_ISLAND) yield false;
                for (ChunkSection section : sections) if (!onlyHas(section.getBiomeData(), biomes.theEnd())) yield false;
                yield true;
            }
            default -> false;
        };
    }

    /** Whether a biome is the only one used. */
    private static boolean onlyHas(DataPalette data, int biome) {
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) if (biome(data, x, y, z) != biome) return false;
        return biome >= 0;
    }

    /** Water or lava that has already flowed. */
    static boolean hasFlown(ChunkSection[] sections, BlockFacts facts) {
        for (ChunkSection section : sections) {
            Palette list = section.getChunkData().getPalette();
            if (list.size() > 4096) return true;
            for (int i = 0; i < list.size(); i++) if (facts.is(list.idToState(i), BlockFacts.FLOWING)) return true;
        }
        return false;
    }
}
