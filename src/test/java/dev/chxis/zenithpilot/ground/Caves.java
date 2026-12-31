package dev.chxis.zenithpilot.ground;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Land like the nether: big rooms in rock, a lava sea at the bottom, a roof at the top. */
final class Caves implements Blocks {
    private static final int GRID = 14;
    private final long seed;
    private final Map<Long, Double> corners = new HashMap<>();

    Caves(long seed) { this.seed = seed; }

    private double corner(int x, int y, int z) {
        long key = (x & 0x1FFFFFL) << 42 | (y & 0x1FFFFFL) << 21 | z & 0x1FFFFFL;
        return corners.computeIfAbsent(key, k -> new Random(seed * 31 + k * 0x9E3779B97F4A7C15L).nextDouble());
    }

    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    @Override public Kind at(int x, int y, int z) {
        if (y <= 5 || y >= 122) return Kind.BLOCK;
        int gx = Math.floorDiv(x, GRID), gy = Math.floorDiv(y, GRID), gz = Math.floorDiv(z, GRID);
        double fx = smooth((x - gx * GRID) / (double) GRID), fy = smooth((y - gy * GRID) / (double) GRID), fz = smooth((z - gz * GRID) / (double) GRID), v = 0;
        for (int i = 0; i < 8; i++) v += corner(gx + (i & 1), gy + (i >> 1 & 1), gz + (i >> 2)) * ((i & 1) == 0 ? 1 - fx : fx) * ((i >> 1 & 1) == 0 ? 1 - fy : fy) * (i >> 2 == 0 ? 1 - fz : fz);
        if (v > 0.57) return Kind.GROUND;
        return y < 32 ? Kind.LAVA : Kind.AIR;
    }
    @Override public int top(int x, int z) { return 128; }
}
