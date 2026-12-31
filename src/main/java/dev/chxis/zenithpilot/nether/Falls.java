package dev.chxis.zenithpilot.nether;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Where lava is going to run. The server makes new land with its springs closed by nothing but air, sends it, and lets the lava
 * run only when a player is near: a block every half second straight down, and where it can't fall up to 7 blocks sideways,
 * towards an edge within 5 if there is one. So the end of it is known as soon as the chunk is here, long before the lava is.
 */
final class Falls {
    private static final int SOURCE = 32, FALLING = 16, FULL = 8, MOST = 40_000, SLOPE = 4;
    static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    static final long[] NONE = {};

    private final Land land;
    private final Map<Long, Byte> ran = new HashMap<>();
    private final ArrayDeque<Long> next = new ArrayDeque<>();
    private final Set<Long> planned = new HashSet<>();
    private Land.Chunk from;
    /** Whether it came to land that isn't here yet. */
    boolean cut;
    /** Whether there is lava whose source we don't see. */
    boolean strays;

    Falls(Land land) { this.land = land; }

    private static long key(int x, int y, int z) { return (long) x << 34 | (long) (z & 0x3FFFFFF) << 8 | y; }
    static int x(long key) { return (int) (key >> 34); }
    static int y(long key) { return (int) key & 255; }
    static int z(long key) { return (int) (key << 30 >> 38); }

    /** Every block the lava of a chunk will run to, wherever it isn't already coming from somewhere else. */
    long[] of(Land.Chunk c) {
        from = c;
        cut = strays = false;
        ran.clear();
        next.clear();
        planned.clear();
        boolean flows = false;
        for (int i = 0; i < Land.LONGS; i++) {
            flows |= (c.lava[i] & ~c.still[i]) != 0;
            if (c.still[i] == 0) continue;
            int x = c.x * 16 + (i >> 1 & 15), z = c.z * 16 + (i >> 5), half = i & 1;
            // Under the sea and in the rock all sides are closed, so this is quick for most of them.
            long open = ~(wall(x, z, half) << 1 | (half == 0 ? 1 : wall(x, z, 0) >>> 63));
            for (int[] s : SIDES) open |= ~wall(x + s[0], z + s[1], half);
            for (long left = c.still[i] & open; left != 0; left &= left - 1) again(x, half * 64 + Long.numberOfTrailingZeros(left), z);
        }
        run();
        if (flows) {
            for (int i = 0; i < Land.LONGS; i++) for (long left = c.lava[i] & ~c.still[i]; left != 0; left &= left - 1) {
                int x = c.x * 16 + (i >> 1 & 15), y = (i & 1) * 64 + Long.numberOfTrailingZeros(left), z = c.z * 16 + (i >> 5);
                if (ran.containsKey(key(x, y, z)) || land.comingFromElsewhere(c, x, y, z)) continue;
                strays = true;
                // Where it stands on something it only goes on when it fell there.
                if (!hole(x, y - 1, z) && !land.lava(x, y + 1, z)) continue;
                ran.put(key(x, y, z), (byte) (FALLING | FULL));
                next.add(key(x, y, z));
            }
            run();
        }
        if (ran.isEmpty()) return NONE;
        long[] all = new long[ran.size()];
        int n = 0;
        for (long k : ran.keySet()) all[n++] = k;
        return all;
    }

    private long wall(int x, int z, int half) {
        if (land.known(x >> 4, z >> 4)) return land.wall(x, z, half);
        cut = true;
        return -1;
    }

    /** In the order the game does it, one step of all lava after the other. */
    private void run() {
        for (int i = 0; i < MOST && !next.isEmpty(); i++) {
            long k = next.poll();
            planned.remove(k);
            step(x(k), y(k), z(k));
        }
    }

    private void step(int x, int y, int z) {
        int is = level(x, y, z);
        if (is == 0) return;
        if ((is & SOURCE) == 0) {
            int now = Math.max(is, wants(x, y, z));
            if (now != is) set(x, y, z, now);
            is = now;
        }
        if (open(x, y - 1, z) && level(x, y - 1, z) == 0) {
            set(x, y - 1, z, FALLING | FULL);
            int sources = 0;
            for (int[] s : SIDES) if ((level(x + s[0], y, z + s[1]) & SOURCE) != 0) sources++;
            if (sources < 3) return;
        } else if ((is & SOURCE) == 0 && hole(x, y - 1, z)) return;
        if ((is & FALLING) == 0 && (is & 15) <= 1) return;
        int best = 1000;
        int[] far = new int[4];
        for (int i = 0; i < 4; i++) {
            int a = x + SIDES[i][0], b = z + SIDES[i][1];
            far[i] = !open(a, y, b) ? 2000 : hole(a, y - 1, b) ? 0 : slope(a, y, b, 1, i ^ 1);
            best = Math.min(best, far[i]);
        }
        for (int i = 0; i < 4; i++) {
            int a = x + SIDES[i][0], b = z + SIDES[i][1];
            if (far[i] == best && level(a, y, b) == 0) set(a, y, b, wants(a, y, b));
        }
    }

    private void set(int x, int y, int z, int level) {
        ran.put(key(x, y, z), (byte) level);
        again(x, y, z);
        again(x, y + 1, z);
        again(x, y - 1, z);
        for (int[] s : SIDES) again(x + s[0], y, z + s[1]);
    }

    private void again(int x, int y, int z) { if (level(x, y, z) != 0 && planned.add(key(x, y, z))) next.add(key(x, y, z)); }

    /** 1 to 8, and whether it falls or is a source. Lava that has run already counts as what it is going to be. */
    private int level(int x, int y, int z) { return land.still(x, y, z) ? SOURCE | FULL : ran.getOrDefault(key(x, y, z), (byte) 0); }

    /** Whether lava can go there. */
    private boolean open(int x, int y, int z) { return hole(x, y, z) && !land.still(x, y, z); }

    /** Whether it could, or a source is there. */
    private boolean hole(int x, int y, int z) {
        if (y < 0 || Math.abs((x >> 4) - from.x) > Land.FAR || Math.abs((z >> 4) - from.z) > Land.FAR) return false;
        if (land.known(x >> 4, z >> 4)) return !land.stops(x, y, z);
        cut = true;
        return false;
    }

    private int slope(int x, int y, int z, int depth, int back) {
        int best = 1000;
        for (int i = 0; i < 4; i++) {
            int a = x + SIDES[i][0], b = z + SIDES[i][1];
            if (i == back || !open(a, y, b)) continue;
            if (hole(a, y - 1, b)) return depth;
            if (depth < SLOPE) best = Math.min(best, slope(a, y, b, depth + 1, i ^ 1));
        }
        return best;
    }

    private int wants(int x, int y, int z) {
        if (level(x, y + 1, z) != 0) return FALLING | FULL;
        int most = 0;
        for (int[] s : SIDES) most = Math.max(most, level(x + s[0], y, z + s[1]) & 15);
        return Math.max(0, most - 1);
    }

}
