package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.Chunk;
import com.zenith.feature.player.World;
import com.zenith.mc.block.BlockRegistry;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static com.zenith.Globals.CACHE;

/** How high the terrain is along the way we move. */
final class Ground {
    /** Read every other block, up to further than a plan can reach. */
    private static final int STEP = 2, SAMPLES = 400;
    /** More than it ever drops in one go. */
    private static final int HIGHEST_DROP = 130;
    private static final int SEA_LEVEL = 63;
    private static final int KEEP_MS = 60_000, MOST_CHUNKS = 600;

    private record Heights(Chunk chunk, long since, short[] top) { }

    private final Map<Long, Heights> known = new HashMap<>();
    private final double[] tops = new double[SAMPLES];
    /** Highest terrain on the last look, for when no chunk ahead has arrived. */
    private double ground = SEA_LEVEL;
    private double y;

    double room() { return y - Math.max(tops[0], Math.max(tops[2], tops[5])); }

    double top(double ahead) { return tops[Math.min(SAMPLES - 1, Math.max(0, (int) Math.round(ahead / STEP)))]; }

    void read(double x, double y, double z, double vx, double vz, float look) {
        this.y = y;
        int highestBlock = World.getCurrentDimension().buildHeight();
        // Too far above the highest possible block for any terrain to matter.
        if (y - HIGHEST_DROP > highestBlock) {
            Arrays.fill(tops, highestBlock);
            return;
        }
        double speed = Math.hypot(vx, vz), yaw = Math.toRadians(look);
        double dx = speed > 0.2 ? vx / speed : -Math.sin(yaw), dz = speed > 0.2 ? vz / speed : Math.cos(yaw);
        double highest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < SAMPLES; i++) {
            double px = x + dx * i * STEP, pz = z + dz * i * STEP, top = Double.NaN;
            for (int side = -1; side <= 1; side++) {
                if (i == 0 && side != 0) continue;
                double t = surface((int) Math.floor(px - dz * side), (int) Math.floor(pz + dx * side), i == 0);
                if (!Double.isNaN(t)) top = Double.isNaN(top) ? t : Math.max(top, t);
            }
            // Chunks the server hasn't sent yet are taken to be as high as the highest place before them.
            if (Double.isNaN(top)) top = highest > Double.NEGATIVE_INFINITY ? highest : ground;
            else highest = Math.max(highest, top);
            tops[i] = top;
        }
        if (highest > Double.NEGATIVE_INFINITY) ground = highest;
    }

    /** Y above the highest block, or NaN when the chunk isn't loaded. */
    private double surface(int x, int z, boolean here) {
        if (!CACHE.getChunkCache().isChunkLoaded(x >> 4, z >> 4)) return Double.NaN;
        var chunk = CACHE.getChunkCache().get(x >> 4, z >> 4);
        if (chunk == null) return Double.NaN;
        // Something can be above us, for example a floating platform: what counts is the block below.
        if (here) return below(chunk, x & 15, (int) Math.floor(y), z & 15);
        long key = Chunk.chunkPosToLong(x >> 4, z >> 4), now = System.currentTimeMillis();
        var h = known.get(key);
        if (h == null || h.chunk != chunk || now - h.since > KEEP_MS) {
            if (known.size() > MOST_CHUNKS) known.clear();
            h = new Heights(chunk, now, new short[256]);
            Arrays.fill(h.top, Short.MIN_VALUE);
            known.put(key, h);
        }
        int i = (x & 15) | (z & 15) << 4;
        if (h.top[i] == Short.MIN_VALUE) h.top[i] = (short) below(chunk, x & 15, chunk.maxY() + 1, z & 15);
        return h.top[i];
    }

    private static int below(Chunk chunk, int x, int from, int z) {
        for (int y = Math.min(from, chunk.maxY() + 1) - 1; y >= chunk.minY(); y--) {
            var section = chunk.getChunkSection(y);
            if (section == null || section.isBlockCountEmpty()) {
                y &= ~15;
                continue;
            }
            if (!isAir(section.getBlock(x, y & 15, z))) return y + 1;
        }
        return chunk.minY();
    }

    private static boolean isAir(int state) {
        return state == 0 || BlockRegistry.CAVE_AIR.minStateId() == state || BlockRegistry.VOID_AIR.minStateId() == state;
    }
}
