package dev.chxis.zenithpilot.xaero;

import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.DataPalette;
import org.geysermc.mcprotocollib.protocol.data.game.level.LightUpdateData;

import java.util.Arrays;
import java.util.BitSet;
import java.util.function.IntFunction;

/**
 * Looks at a chunk the way Xaero's World Map 1.47.2 does (MapWriter.loadPixel and OverlayBuilder), so that the result looks
 * like the player had been there. In the nether it does what XaeroPlus' "Nether Cave Fix" does: under the roof, to the first
 * ground below the first air.
 *
 * <p>Heights inside this class count from the bottom of the world.
 */
public final class SurfaceReader {
    /** Xaero's. After this many blocks of water only its bottom matters. */
    private static final int DEEP = 5, MOST_LAYERS = 10;

    private final XaeroBlocks blocks;
    private final ChunkSection[] sections;
    private final byte[][] lights;
    private final Surface out = new Surface();

    // The column being read.
    private int x, z, top, firstOver, picture, layers;
    private final int[] overState = new int[MOST_LAYERS], overOpacity = new int[MOST_LAYERS], overLight = new int[MOST_LAYERS];

    private SurfaceReader(ChunkSection[] sections, LightUpdateData light, XaeroBlocks blocks) {
        this.sections = sections;
        this.blocks = blocks;
        lights = lights(light, sections.length);
    }

    /**
     * @param seed   the world's hashed seed, which the game uses to give biomes wavy edges
     * @param biomes from a biome's number to its name
     */
    public static Surface read(ChunkSection[] sections, LightUpdateData light, int minSection, int chunkX, int chunkZ, boolean nether, long seed,
                               XaeroBlocks blocks, IntFunction<String> biomes) {
        return new SurfaceReader(sections, light, blocks).read(minSection, chunkX, chunkZ, nether, new BiomeEdges(sections, seed, minSection, chunkX, chunkZ), biomes);
    }

    private Surface read(int minSection, int chunkX, int chunkZ, boolean nether, BiomeEdges edges, IntFunction<String> names) {
        int bottom = minSection * 16, highest = sections.length - 1, found = 0;
        while (highest >= 0 && sections[highest].isBlockCountEmpty()) highest--;
        int[] biomes = new int[256], all = new int[256];
        int[] over = new int[64];
        int overs = 0;
        for (int i = 0; i < 256; i++) {
            x = i >> 4;
            z = i & 15;
            int y = ground(highest * 16 + 15, nether);
            out.state[i] = y < 0 ? 0 : (char) state(y);
            out.light[i] = y < 0 ? 0 : (byte) light(y + 1);
            out.height[i] = (short) (Math.max(y, 0) + bottom);
            out.top[i] = (short) (top + bottom);
            biomes[i] = edges.at(x, layers > 0 ? firstOver : top, z);
            out.overs[i] = (byte) layers;
            if (overs + layers > over.length) over = Arrays.copyOf(over, over.length * 2);
            for (int j = 0; j < layers; j++) over[overs++] = Surface.over(overState[j], overOpacity[j], overLight[j]);
        }
        out.over = Arrays.copyOf(over, overs);
        for (int i = 0; i < 256; i++) {
            int at = 0;
            while (at < found && all[at] != biomes[i]) at++;
            if (at == found) all[found++] = biomes[i];
            out.biome[i] = (byte) at;
        }
        out.biomes = new String[found];
        for (int i = 0; i < found; i++) out.biomes[i] = String.valueOf(names.apply(all[i]));
        return out;
    }

    /** Finds the ground in a column, and collects what lies over it. -1 when there is none. */
    private int ground(int from, boolean nether) {
        top = 0;
        layers = 0;
        // Whether there was air since the roof, and whether the roof is still to come.
        boolean open = true, roof = nether, toBottom = false;
        int bottom = 0;
        for (int y = from; y >= 0; y = toBottom ? bottom : y - 1) {
            if (layers == 0 && sections[y >> 4].isBlockCountEmpty()) {
                y = y >> 4 << 4;
                open = true;
                continue;
            }
            int state = state(y), facts = blocks.facts(state), kind = facts & XaeroBlocks.KIND;
            toBottom = !toBottom && layers > 0 && firstOver - y >= DEEP;
            if (toBottom) for (bottom = y - 1; bottom >= 0 && isClear(blocks.facts(state(bottom))); ) bottom--;

            if ((facts & XaeroBlocks.WATER) != 0 && !roof) {
                open = true;
                over(blocks.water, y, toBottom ? y - bottom : 0);
            }
            if (kind == XaeroBlocks.AIR) open = true;
            else if ((facts & XaeroBlocks.LAVA) != 0) {
                if (roof) continue;
                open = true;
                top = Math.max(top, y);
                return y;
            } else if (open && !isWater(state)) {
                if (roof) {
                    if ((facts & (XaeroBlocks.SOFT | XaeroBlocks.CLEAR)) == 0 && kind != XaeroBlocks.OVER) open = roof = false;
                } else if (kind == XaeroBlocks.OVER) over(state, y, toBottom ? y - bottom : 0);
                else if (kind == XaeroBlocks.GROUND) {
                    top = Math.max(top, y);
                    return y;
                }
            }
        }
        return -1;
    }

    /** @param depth when the way down to the bottom is skipped, how long it is, or 0 */
    private void over(int state, int y, int depth) {
        top = Math.max(top, y);
        if (layers == 0) firstOver = y;
        if (depth > 0) {
            dim(blocks.dims(overState[layers - 1]) * depth);
            return;
        }
        boolean first = layers == 0;
        if (first || overState[layers - 1] != state) {
            boolean other = first || blocks.picture(state) != picture;
            picture = blocks.picture(state);
            if (other && layers < MOST_LAYERS) {
                overState[layers] = state;
                overOpacity[layers] = 0;
                overLight[layers++] = light(y + 1);
            }
        }
        dim(blocks.dims(state));
    }

    private void dim(int by) { overOpacity[layers - 1] = Math.min(15, overOpacity[layers - 1] + by); }

    private boolean isWater(int state) { return state >= blocks.water && state < blocks.water + 16; }

    private static boolean isClear(int facts) {
        if ((facts & XaeroBlocks.LAVA) != 0) return false;
        int kind = facts & XaeroBlocks.KIND;
        return kind == XaeroBlocks.AIR || kind == XaeroBlocks.OVER || (facts & XaeroBlocks.CLEAR) != 0;
    }

    private int state(int y) { return sections[y >> 4].getBlock(x, y & 15, z); }

    private int light(int y) {
        byte[] section = lights[y >> 4];
        if (section == null) return 0;
        int at = (y & 15) << 8 | z << 4 | x;
        return section[at >> 1] >> (at & 1) * 4 & 15;
    }

    /** The light from blocks for each section, and for the one above the world. */
    private static byte[][] lights(LightUpdateData data, int sections) {
        byte[][] lights = new byte[sections + 1][];
        if (data == null) return lights;
        // The first bit is the section under the world.
        BitSet sent = BitSet.valueOf(data.getBlockYMask());
        int next = 0;
        for (int bit = sent.nextSetBit(0); bit >= 0 && next < data.getBlockUpdates().size(); bit = sent.nextSetBit(bit + 1)) {
            byte[] section = data.getBlockUpdates().get(next++);
            if (bit > 0 && bit <= lights.length && section.length == 2048) lights[bit - 1] = section;
        }
        return lights;
    }

    /** The game's BiomeManager. At the edge of a chunk it would look into the next one, which may not be here yet, so this takes the nearest. */
    private static final class BiomeEdges {
        private final ChunkSection[] sections;
        private final long seed;
        private final int minSection, chunkX, chunkZ;
        private final int only;

        BiomeEdges(ChunkSection[] sections, long seed, int minSection, int chunkX, int chunkZ) {
            this.sections = sections;
            this.seed = seed;
            this.minSection = minSection;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            int first = sections[0].getBiomeData().getPalette().idToState(0);
            for (ChunkSection s : sections) if (s.getBiomeData().getStorage() != null || s.getBiomeData().getPalette().idToState(0) != first) first = -1;
            only = first;
        }

        int at(int x, int y, int z) {
            if (only >= 0) return only;
            int bx = (chunkX << 4) + x - 2, by = (minSection << 4) + y - 2, bz = (chunkZ << 4) + z - 2;
            int qx = bx >> 2, qy = by >> 2, qz = bz >> 2;
            int first = quart(qx, qy, qz);
            boolean same = true;
            for (int i = 1; i < 8 && same; i++) same = quart(qx + (i >> 2), qy + (i >> 1 & 1), qz + (i & 1)) == first;
            if (same) return first;
            double dx = (bx & 3) / 4.0, dy = (by & 3) / 4.0, dz = (bz & 3) / 4.0, least = Double.POSITIVE_INFINITY;
            int best = 0;
            for (int i = 0; i < 8; i++) {
                int ax = i >> 2, ay = i >> 1 & 1, az = i & 1;
                double far = far(qx + ax, qy + ay, qz + az, dx - ax, dy - ay, dz - az);
                if (least > far) {
                    least = far;
                    best = i;
                }
            }
            return quart(qx + (best >> 2), qy + (best >> 1 & 1), qz + (best & 1));
        }

        private int quart(int x, int y, int z) {
            x = Math.clamp(x - (chunkX << 2), 0, 3);
            y = Math.clamp(y - (minSection << 2), 0, sections.length * 4 - 1);
            z = Math.clamp(z - (chunkZ << 2), 0, 3);
            DataPalette data = sections[y >> 2].getBiomeData();
            // DataPalette.get finds blocks, 16 to a side. Biomes are 4 to a side.
            return data.getPalette().idToState(data.getStorage() == null ? 0 : data.getStorage().get((y & 3) << 4 | z << 2 | x));
        }

        private double far(int x, int y, int z, double dx, double dy, double dz) {
            long m = seed;
            m = next(m, x);
            m = next(m, y);
            m = next(m, z);
            m = next(m, x);
            m = next(m, y);
            m = next(m, z);
            double ax = shift(m);
            m = next(m, seed);
            double ay = shift(m);
            m = next(m, seed);
            double az = shift(m);
            return square(dz + az) + square(dy + ay) + square(dx + ax);
        }

        private static double shift(long m) { return (Math.floorMod(m >> 24, 1024) / 1024.0 - 0.5) * 0.9; }
        private static double square(double d) { return d * d; }

        private static long next(long seed, long add) {
            seed *= seed * 6364136223846793005L + 1442695040888963407L;
            return seed + add;
        }
    }
}
