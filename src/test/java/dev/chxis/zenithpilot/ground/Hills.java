package dev.chxis.zenithpilot.ground;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Made-up land with hills, lakes, trees, plants, ice and things people built. */
final class Hills implements Blocks {
    static final int SEA = 63;
    private final long seed;
    private final double bumps;
    private final double rough, wide, trees, plants;
    private final Map<Long, int[][]> known = new HashMap<>();
    private int[][] last;
    private long lastKey = Long.MIN_VALUE;
    final Map<Cell, Kind> changed = new HashMap<>();

    Hills(long seed) { this(seed, 0); }

    /** @param bumps blocks up and down within a few steps, as in woods and badlands */
    Hills(long seed, double bumps) {
        this.bumps = bumps;
        this.seed = seed;
        Random r = new Random(seed);
        rough = Math.pow(r.nextDouble(), 2) * 70;
        wide = r.nextDouble(30, 160);
        trees = Math.pow(r.nextDouble(), 3) * 0.03;
        plants = r.nextDouble(0.4);
    }

    private double dot(int x, int z, int salt) {
        long h = seed * 31 + salt;
        h = (h ^ x * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 29 ^ z * 0x94D049BB133111EBL) * 0xD6E8FEB86659FD93L;
        return ((h ^ h >>> 32) & 0xFFFFFF) / (double) 0x1000000;
    }

    private double smooth(double x, double z, int salt) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double fx = x - x0, fz = z - z0;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        return (dot(x0, z0, salt) * (1 - fx) + dot(x0 + 1, z0, salt) * fx) * (1 - fz) + (dot(x0, z0 + 1, salt) * (1 - fx) + dot(x0 + 1, z0 + 1, salt) * fx) * fz;
    }

    /** Ground height, what is on top (0 nothing, 1 plant, more is a tree that high), kind of ground. */
    private int[] column(int x, int z) {
        long key = (long) (x >> 6) << 32 | z >> 6 & 0xFFFFFFFFL;
        if (key != lastKey) {
            last = known.computeIfAbsent(key, k -> new int[4096][]);
            lastKey = key;
        }
        int at = (x & 63) << 6 | z & 63;
        return last[at] != null ? last[at] : (last[at] = make(x, z));
    }

    private int[] make(int x, int z) {
            int h = (int) Math.floor(66 + rough * (smooth(x / wide, z / wide, 1) * 2 - 0.9) + 3 * smooth(x / 12.0, z / 12.0, 2) * Math.min(1, rough / 10) + (bumps == 0 ? 0 : bumps * (smooth(x / 4.0, z / 4.0, 7) - 0.5)));
            int on = 0;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (dot(x + dx, z + dz, 3) < trees) on = Math.abs(dx) + Math.abs(dz) == 0 ? 7 : Math.max(on, 6);
            if (on == 0 && dot(x, z, 4) < plants) on = 1;
            double d = dot(x, z, 5);
            int kind = (d < 0.0004 ? Kind.HARM : d < 0.0008 ? Kind.LAVA : d < 0.002 ? Kind.BLOCK : smooth(x / 40.0, z / 40.0, 6) > 0.8 ? Kind.SAND : Kind.GROUND).ordinal();
            return new int[]{h, h < SEA ? 0 : on, kind};
    }

    @Override public Kind at(int x, int y, int z) {
        Kind own = changed.isEmpty() ? null : changed.get(new Cell(x, y, z));
        if (own != null) return own;
        int[] c = column(x, z);
        if (y < c[0]) return y == c[0] - 1 ? Kind.values()[c[2]] : Kind.GROUND;
        if (y < SEA) return Kind.WATER;
        if (c[1] == 1) return y == c[0] ? Kind.PLANT : Kind.AIR;
        return y < c[0] + c[1] && (c[1] == 7 || y >= c[0] + 4) ? Kind.BLOCK : Kind.AIR;
    }

    @Override public int top(int x, int z) {
        int[] c = column(x, z);
        int top = Math.max(SEA, c[0] + c[1]);
        if (!changed.isEmpty()) for (Cell k : changed.keySet()) if (k.x() == x && k.z() == z && changed.get(k) != Kind.AIR) top = Math.max(top, k.y() + 1);
        return top;
    }
}
