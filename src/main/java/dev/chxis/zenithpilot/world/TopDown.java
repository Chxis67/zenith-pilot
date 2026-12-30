package dev.chxis.zenithpilot.world;

import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;

/** Draws a chunk from above in 8 by 8 squares, shaded like the game's own maps. */
final class TopDown {
    static final int SIDE = 8;
    /** Highest block under the nether's bedrock ceiling. */
    private static final int CEILING = 126;

    private TopDown() { }

    /** Colours by z * 8 + x. */
    static byte[] draw(ChunkSection[] sections, boolean ceiling, BlockFacts facts) {
        byte[] colors = new byte[SIDE * SIDE];
        int start = start(sections, ceiling);
        if (start < 0) return colors;
        for (int pz = 0; pz < SIDE; pz++) for (int px = 0; px < SIDE; px++) {
            // The block to the north, which decides the shade, is then always in this chunk.
            int x = px * 2 + 1, z = pz * 2 + 1;
            int y = top(sections, x, z, start, ceiling, facts);
            if (y < 0) continue;
            int color = facts.color(sections[y >> 4].getBlock(x, y & 15, z)), shade;
            if (color == MapColors.WATER) {
                int depth = 0;
                while (depth < 10 && y - depth >= 0 && facts.is(sections[y - depth >> 4].getBlock(x, y - depth & 15, z), BlockFacts.FLUID)) depth++;
                shade = depth < 4 ? MapColors.HIGH : depth < 9 ? MapColors.NORMAL : MapColors.LOW;
            } else {
                int north = top(sections, x, z - 1, start, ceiling, facts);
                shade = north < 0 || y == north ? MapColors.NORMAL : y > north ? MapColors.HIGH : MapColors.LOW;
            }
            colors[pz * SIDE + px] = (byte) (color << 2 | shade);
        }
        return colors;
    }

    private static int start(ChunkSection[] sections, boolean ceiling) {
        int section = sections.length - 1;
        while (section >= 0 && sections[section].isBlockCountEmpty()) section--;
        int top = section * 16 + 15;
        return ceiling ? Math.min(top, CEILING) : top;
    }

    /** Height of the block seen from above, counted from the bottom of the world, or -1. */
    private static int top(ChunkSection[] sections, int x, int z, int start, boolean ceiling, BlockFacts facts) {
        int y = start;
        if (ceiling) while (y >= 0 && color(sections, x, y, z, facts) != 0) y--;
        while (y >= 0) {
            if (sections[y >> 4].isBlockCountEmpty()) y = (y >> 4 << 4) - 1;
            else if (color(sections, x, y, z, facts) != 0) return y;
            else y--;
        }
        return -1;
    }

    private static int color(ChunkSection[] sections, int x, int y, int z, BlockFacts facts) {
        return facts.color(sections[y >> 4].getBlock(x, y & 15, z));
    }
}
