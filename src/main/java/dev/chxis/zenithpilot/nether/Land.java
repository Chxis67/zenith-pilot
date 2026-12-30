package dev.chxis.zenithpilot.nether;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The nether under its roof as far as the bot has seen it, also after it went out of sight. Near the bot every block, and
 * everywhere in cells of 4 blocks for {@link RouteSearch}. Everything that isn't air is in the way: lava, fire, vines, mushrooms.
 * Only the bot's thread changes it. The search reads the cells from another thread, and one that is a moment old does no harm.
 */
public final class Land {
    public static final int HEIGHT = 128;
    /** Longs per chunk: for each column, by z and then x, the lower and the upper 64 blocks. */
    public static final int LONGS = 512;
    private static final int RING = 32, EXACT = 12, MOST = 60_000;
    /** Half as wide as the player, and as high as one who glides. */
    static final double HALF = 0.3, TALL = 0.6;

    static final class Chunk {
        final int x, z;
        private long[] blocked, lava;
        /** Per column of cells, by z and then x, one bit for each cell from the bottom. */
        final int[] free = new int[16], hot = new int[16];
        /** Whether it is loaded now, whether the server counts it as loaded for us, and whether the blocks are only ours. */
        private boolean here, ready, own;

        Chunk(int x, int z) {
            this.x = x;
            this.z = z;
        }

        private void cells(int column) {
            long lo = 0, hi = 0, hotLo = 0, hotHi = 0;
            for (int i = 0; i < 16; i++) {
                int at = (((column >> 2) * 4 + (i >> 2)) * 16 + (column & 3) * 4 + (i & 3)) * 2;
                lo |= blocked[at];
                hi |= blocked[at + 1];
                hotLo |= lava[at];
                hotHi |= lava[at + 1];
            }
            free[column] = ~(any(lo) | any(hi) << 16);
            hot[column] = any(hotLo) | any(hotHi) << 16;
        }

        /** One bit for each 4 bits, set when one of them is. */
        private static int any(long bits) {
            int cells = 0;
            for (int i = 0; i < 16; i++) if ((bits >>> i * 4 & 15) != 0) cells |= 1 << i;
            return cells;
        }
    }

    private final Map<Long, Chunk> all = new ConcurrentHashMap<>();
    /** Chunks the server doesn't seem to send, so the way has to go around them. */
    private final Map<Long, Boolean> missing = new ConcurrentHashMap<>();
    private final Chunk[] near = new Chunk[RING * RING];
    private final List<Chunk> waiting = new ArrayList<>();
    private int came;

    interface Counts { boolean counts(int x, int z); }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    private static int ring(int x, int z) { return (z & RING - 1) * RING + (x & RING - 1); }

    /**
     * A chunk came. The arrays are kept, and never changed.
     * @param blocked a bit for each block that isn't air, {@link #LONGS} long
     * @param lava    the same for lava
     */
    public void came(int x, int z, long[] blocked, long[] lava) {
        Chunk c = all.computeIfAbsent(key(x, z), k -> new Chunk(x, z));
        c.blocked = blocked;
        c.lava = lava;
        c.own = false;
        for (int i = 0; i < 16; i++) c.cells(i);
        if (!c.here) waiting.add(c);
        c.here = true;
        missing.remove(key(x, z));
        Chunk old = near[ring(x, z)];
        if (old != null && old != c) forget(old);
        near[ring(x, z)] = c;
        came++;
    }

    private static void forget(Chunk c) {
        c.blocked = c.lava = null;
        c.here = c.ready = false;
    }

    /** Flying into a chunk the server doesn't count as loaded gets us moved back, so ask this for each new one, once per tick. */
    public void settle(Counts server) {
        waiting.removeIf(c -> !c.here || (c.ready = server.counts(c.x, c.z)));
    }

    /** The server unloaded it. */
    public void left(int x, int z) {
        Chunk c = at(x, z);
        if (c != null) c.here = c.ready = false;
    }

    /** After losing the connection nothing is loaded any more. */
    public void leftAll() {
        for (Chunk c : near) if (c != null) c.here = c.ready = false;
        waiting.clear();
        missing.clear();
    }

    public void changed(int x, int y, int z, boolean blocked, boolean lava) {
        Chunk c = at(x >> 4, z >> 4);
        if (c == null || y < 0 || y >= HEIGHT) return;
        if (!c.own) {
            c.blocked = c.blocked.clone();
            c.lava = c.lava.clone();
            c.own = true;
        }
        int i = ((z & 15) * 16 + (x & 15)) * 2 + (y >> 6);
        long bit = 1L << y;
        c.blocked[i] = blocked || lava ? c.blocked[i] | bit : c.blocked[i] & ~bit;
        c.lava[i] = lava ? c.lava[i] | bit : c.lava[i] & ~bit;
        c.cells((z & 15) / 4 * 4 + (x & 15) / 4);
    }

    /** Now and then: single blocks are only needed near the bot, and cells only up to a limit. */
    void tidy(double x, double z) {
        int cx = chunk(x), cz = chunk(z);
        for (int i = 0; i < near.length; i++) {
            Chunk c = near[i];
            if (c == null || Math.abs(c.x - cx) <= EXACT && Math.abs(c.z - cz) <= EXACT) continue;
            forget(c);
            near[i] = null;
        }
        for (int far = 1024; all.size() > MOST && far >= 2 * EXACT; far /= 2) {
            int most = far;
            all.values().removeIf(c -> Math.abs(c.x - cx) > most || Math.abs(c.z - cz) > most);
        }
    }

    static int chunk(double at) { return (int) Math.floor(at) >> 4; }

    private Chunk at(int x, int z) {
        Chunk c = near[ring(x, z)];
        return c != null && c.x == x && c.z == z ? c : null;
    }

    /** What is remembered of a chunk, or null. */
    Chunk seen(int x, int z) { return all.get(key(x, z)); }
    /** How many chunks have come so far. */
    int count() { return came; }
    int size() { return all.size(); }
    void missing(int x, int z) { missing.put(key(x, z), true); }
    boolean isMissing(int x, int z) { return !missing.isEmpty() && missing.containsKey(key(x, z)); }
    void lookAgain() { missing.clear(); }

    /** Whether we may be in the chunk this place is in. */
    boolean ready(double x, double z) {
        Chunk c = at(chunk(x), chunk(z));
        return c != null && c.ready;
    }

    /** Whether the whole player is in chunks that count, with this much to spare. */
    boolean readyAround(double x, double z, double spare) {
        return ready(x - spare, z - spare) && ready(x - spare, z + spare) && ready(x + spare, z - spare) && ready(x + spare, z + spare);
    }

    /** Whether a gliding player gets from one place to the other without coming nearer than the margin to anything. */
    boolean clear(double ax, double ay, double az, double bx, double by, double bz, double margin) {
        int x0 = floor(Math.min(ax, bx) - HALF - margin), x1 = floor(Math.max(ax, bx) + HALF + margin);
        int y0 = floor(Math.min(ay, by) - margin), y1 = floor(Math.max(ay, by) + TALL + margin);
        int z0 = floor(Math.min(az, bz) - HALF - margin), z1 = floor(Math.max(az, bz) + HALF + margin);
        if (y0 < 0 || y1 >= HEIGHT) return false;
        long lo = y0 > 63 ? 0 : -1L << y0 & (y1 > 62 ? -1L : (1L << y1 + 1) - 1);
        long hi = y1 < 64 ? 0 : (y0 < 64 ? -1L : -1L << y0) & (y1 > 126 ? -1L : (1L << y1 + 1) - 1);
        Chunk c = null;
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            if (c == null || c.x != x >> 4 || c.z != z >> 4) {
                c = at(x >> 4, z >> 4);
                if (c == null || !c.ready) return false;
            }
            int i = ((z & 15) << 4 | x & 15) << 1;
            if ((c.blocked[i] & lo | c.blocked[i + 1] & hi) != 0) return false;
        }
        return true;
    }

    boolean clear(double x, double y, double z, double margin) { return clear(x, y, z, x, y, z, margin); }

    /** Free blocks straight below the player, up to a limit. */
    int below(double x, double y, double z, int most) {
        int down = 0;
        while (down < most && clear(x, Math.floor(y) - down, z, 0)) down++;
        return down;
    }

    /** Free blocks straight above, the same way. */
    int above(double x, double y, double z, int most) {
        int up = 0;
        while (up < most && clear(x, Math.floor(y) + up + 1, z, 0)) up++;
        return up;
    }

    /** Whether the straight line is clear, looked at every block. */
    boolean sees(double ax, double ay, double az, double bx, double by, double bz, double margin) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        int steps = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz)));
        dx /= steps;
        dy /= steps;
        dz /= steps;
        for (int i = 0; i < steps; i++)
            if (!clear(ax + dx * i, ay + dy * i, az + dz * i, ax + dx * (i + 1), ay + dy * (i + 1), az + dz * (i + 1), margin)) return false;
        return true;
    }

    private static int floor(double v) { return (int) Math.floor(v); }
}
