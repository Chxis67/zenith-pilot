package dev.chxis.zenithpilot.nether;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The nether under its roof as far as the bot has seen it, also after it went out of sight. Near the bot every block, and
 * everywhere in cells of 4 blocks for {@link RouteSearch}. Everything that isn't air is in the way: lava, fire, vines, mushrooms.
 * So is every block lava is going to run to, see {@link Falls}. That is kept apart, since it isn't there yet.
 * Only the bot's thread changes it. The search reads the cells from another thread, and one that is a moment old does no harm.
 */
public final class Land {
    public static final int HEIGHT = 128;
    /** Longs per chunk: for each column, by z and then x, the lower and the upper 64 blocks. */
    public static final int LONGS = 512;
    private static final int RING = 32, EXACT = 12, MOST = 60_000, FOLLOW_MOST = 2000, FOLLOW_ONE = 50;
    /** How many chunks away lava is followed. */
    static final int FAR = 2;
    /** Half as wide as the player, and as high as one who glides. */
    static final double HALF = 0.3, TALL = 0.6;

    /**
     * The blocks of a chunk, one bit for each, in arrays {@link #LONGS} long that are never changed after.
     * @param blocked what isn't air
     * @param lava    all lava
     * @param still   lava that is a source, and stays where it is
     * @param light   what is in our way but not in the way of lava: fire, vines, mushrooms
     */
    public record Blocks(long[] blocked, long[] lava, long[] still, long[] light) { }

    static final class Chunk {
        final int x, z;
        private long[] blocked, light;
        long[] lava, still;
        /** Where lava is going to be, whatever it comes from, or null. */
        private long[] coming;
        /** Where the lava of this chunk goes, which can be into others. */
        private long[] falls = Falls.NONE;
        private boolean cut, strays, look;
        /** Per column of cells, by z and then x, one bit for each cell from the bottom. */
        final int[] free = new int[16], hot = new int[16];
        /** Cells with nothing in them but one or two blocks wide falls of lava, there or to come. There is room to pass beside them. */
        final int[] drips = new int[16];
        /** Whether it is loaded now, whether the server counts it as loaded for us, and whether the blocks are only ours. */
        private boolean here, ready, own;

        Chunk(int x, int z) {
            this.x = x;
            this.z = z;
        }

        /** Returns whether something is in the way now that wasn't. */
        private boolean cells(int column) {
            long lo = 0, hi = 0, hotLo = 0, hotHi = 0;
            int one = 0, two = 0, more = 0;
            for (int i = 0; i < 16; i++) {
                int at = (((column >> 2) * 4 + (i >> 2)) * 16 + (column & 3) * 4 + (i & 3)) * 2;
                long low = lava[at] & ~still[at], high = lava[at + 1] & ~still[at + 1];
                lo |= blocked[at] & ~low;
                hi |= blocked[at + 1] & ~high;
                if (coming != null) {
                    low |= coming[at];
                    high |= coming[at + 1];
                }
                hotLo |= lava[at];
                hotHi |= lava[at + 1];
                if ((low | high) == 0) continue;
                int falls = any(low) | any(high) << 16;
                more |= two & falls;
                two |= one & falls;
                one |= falls;
            }
            int was = free[column], walls = any(lo) | any(hi) << 16;
            free[column] = ~(walls | one);
            drips[column] = one & ~walls & ~more;
            hot[column] = any(hotLo) | any(hotHi) << 16;
            return (was & ~free[column]) != 0;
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
    /** Chunks whose lava has to be followed again. */
    private final ArrayDeque<Chunk> toFollow = new ArrayDeque<>();
    private final Falls follow = new Falls(this);
    private int came, closed;
    private volatile LandMemory memory;
    /**
     * What counts as in the way besides what is there: everywhere lava is going to run to, or only where it can be before we
     * hear of it, or nothing. Less than all only counts where we are already in it, or when there is nothing else left.
     */
    static final int ALL = 2, SOON = 1, THERE = 0;
    private int heed = ALL, soon = 3;

    /** Whether a place is in a room so large that a route finds it, and not behind a gap that is narrower than a cell. */
    public boolean roomy(double x, double y, double z) {
        var been = new java.util.HashSet<Long>();
        var next = new ArrayDeque<int[]>();
        int cx = RouteSearch.cell(x), cy = RouteSearch.cell(y), cz = RouteSearch.cell(z);
        for (int i = 0; i < 27; i++) next.add(new int[]{cx + i % 3 - 1, cy + i / 9 - 1, cz + i / 3 % 3 - 1});
        while (!next.isEmpty()) {
            int[] c = next.remove();
            if (c[1] < 1 || c[1] > 30) continue;
            Chunk k = seen(c[0] >> 2, c[2] >> 2);
            if (k == null) return true;
            if (((k.free[(c[2] & 3) * 4 + (c[0] & 3)] >>> c[1]) & 1) == 0 || !been.add(key(c[0], c[2]) * 31 + c[1])) continue;
            if (been.size() > ROOMY) return true;
            for (int i = 0; i < 6; i++) next.add(new int[]{c[0] + (i == 0 ? 1 : i == 1 ? -1 : 0), c[1] + (i == 2 ? 1 : i == 3 ? -1 : 0), c[2] + (i == 4 ? 1 : i == 5 ? -1 : 0)});
        }
        return false;
    }
    private static final int ROOMY = 1500;

    public interface Counts { boolean counts(int x, int z); }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    private static int ring(int x, int z) { return (z & RING - 1) * RING + (x & RING - 1); }

    /** Tells it what came, for later trips, and lets {@link RouteSearch} look at what it knows from before. Null for neither. */
    public void memory(LandMemory with) { memory = with; }
    /**
     * The cells of a chunk as they were on an earlier trip, see {@link LandMemory#cells}, or null. It may look different by now.
     * So this is only good for choosing a way, and everything that asks whether we may be somewhere leaves it out.
     */
    int[] before(int x, int z) {
        LandMemory m = memory;
        return m == null ? null : m.cells(x, z);
    }
    /** Where we are and where we want to go, so that it can have the land there ready. */
    void heads(double x, double z, double goalX, double goalZ) { if (memory != null) memory.heads(x, z, goalX, goalZ); }
    private void keep(Chunk c) { if (memory != null) memory.saw(c); }

    /** A chunk came. */
    public void came(int x, int z, Blocks blocks) {
        // A way may lead through here because it was free on an earlier trip.
        if (memory != null && memory.used() && seen(x, z) == null) closed++;
        Chunk c = all.computeIfAbsent(key(x, z), k -> new Chunk(x, z));
        c.blocked = blocks.blocked;
        c.lava = blocks.lava;
        c.still = blocks.still;
        c.light = blocks.light;
        c.own = false;
        for (int i = 0; i < 16; i++) if (c.cells(i)) closed++;
        if (!c.here) waiting.add(c);
        c.here = true;
        missing.remove(key(x, z));
        Chunk old = near[ring(x, z)];
        if (old != null && old != c) forget(old);
        near[ring(x, z)] = c;
        came++;
        keep(c);
        follow(c);
        // What stopped at the border before can go on now.
        for (int dz = -FAR; dz <= FAR; dz++) for (int dx = -FAR; dx <= FAR; dx++) {
            Chunk n = at(x + dx, z + dz);
            if (n != null && n != c && (n.cut || n.strays)) follow(n);
        }
    }

    private static void forget(Chunk c) {
        c.blocked = c.lava = c.still = c.light = c.coming = null;
        c.falls = Falls.NONE;
        c.here = c.ready = c.cut = c.strays = false;
    }

    private void follow(Chunk c) {
        if (c.look) return;
        c.look = true;
        toFollow.add(c);
    }

    private void followAll() {
        for (int work = 0; work < FOLLOW_MOST && !toFollow.isEmpty(); work += FOLLOW_ONE) {
            Chunk c = toFollow.poll();
            c.look = false;
            if (c.blocked == null) continue;
            long[] before = c.falls, now = follow.of(c);
            c.falls = now;
            work += now.length;
            c.cut = follow.cut;
            c.strays = follow.strays;
            for (int dz = -FAR; dz <= FAR; dz++) for (int dx = -FAR; dx <= FAR; dx++) {
                Chunk to = at(c.x + dx, c.z + dz);
                if (to != null && (to == c || reaches(before, to) || reaches(now, to))) gather(to);
            }
        }
    }

    private static boolean reaches(long[] falls, Chunk c) {
        for (long k : falls) if (Falls.x(k) >> 4 == c.x && Falls.z(k) >> 4 == c.z) return true;
        return false;
    }

    /** All that comes into a chunk, from itself and those around it. */
    private void gather(Chunk c) {
        long[] was = c.coming, bits = null;
        for (int dz = -FAR; dz <= FAR; dz++) for (int dx = -FAR; dx <= FAR; dx++) {
            Chunk n = at(c.x + dx, c.z + dz);
            if (n != null) for (long k : n.falls) {
                int x = Falls.x(k), y = Falls.y(k), z = Falls.z(k);
                if (x >> 4 != c.x || z >> 4 != c.z) continue;
                if (bits == null) bits = new long[LONGS];
                bits[index(x, y, z)] |= 1L << y;
            }
        }
        c.coming = bits;
        if (was == null && bits == null) return;
        for (int i = 0; i < 16; i++) if (c.cells(i)) closed++;
        keep(c);
    }

    /** Whether lava of another chunk is known to come here. */
    boolean comingFromElsewhere(Chunk c, int x, int y, int z) {
        if (c.coming == null || (c.coming[index(x, y, z)] >>> y & 1) == 0) return false;
        for (long k : c.falls) if (Falls.x(k) == x && Falls.y(k) == y && Falls.z(k) == z) return false;
        return true;
    }

    private static int index(int x, int y, int z) { return ((z & 15) * 16 + (x & 15)) * 2 + (y >> 6); }
    boolean known(int cx, int cz) {
        Chunk c = at(cx, cz);
        return c != null && c.blocked != null;
    }
    private boolean is(long[] bits, int x, int y, int z) { return bits != null && (bits[index(x, y, z)] >>> y & 1) != 0; }
    boolean lava(int x, int y, int z) {
        Chunk c = at(x >> 4, z >> 4);
        return y >= 0 && y < HEIGHT && c != null && is(c.lava, x, y, z);
    }
    boolean still(int x, int y, int z) {
        Chunk c = at(x >> 4, z >> 4);
        return y >= 0 && y < HEIGHT && c != null && is(c.still, x, y, z);
    }
    /** Whether lava can't go there. */
    boolean stops(int x, int y, int z) {
        Chunk c = at(x >> 4, z >> 4);
        return y < HEIGHT && is(c.blocked, x, y, z) && !is(c.lava, x, y, z) && !is(c.light, x, y, z);
    }
    /** Half a column of what lava can't run into. */
    long wall(int x, int z, int half) {
        Chunk c = at(x >> 4, z >> 4);
        int i = index(x, 0, z) + half;
        return c.blocked[i] & ~c.lava[i] & ~c.light[i] | c.still[i];
    }
    /** Whether there is nothing but air or lava. */
    boolean swims(int x, int y, int z) {
        Chunk c = at(x >> 4, z >> 4);
        return y >= 0 && y < HEIGHT && c != null && c.ready && (!is(c.blocked, x, y, z) || is(c.lava, x, y, z));
    }
    /** The same for the whole player on a straight line, with half as wide as it is told. */
    boolean swims(double ax, double ay, double az, double bx, double by, double bz, double half) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        int steps = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) * 3));
        for (int i = 1; i <= steps; i++) for (int k = 0; k < 8; k++) {
            double t = (double) i / steps;
            if (!swims(floor(ax + dx * t + (k & 1) * 2 * half - half), floor(ay + dy * t + (k >> 1 & 1) * 0.6), floor(az + dz * t + (k >> 2) * 2 * half - half))) return false;
        }
        return true;
    }
    boolean coming(int x, int y, int z) {
        Chunk c = at(x >> 4, z >> 4);
        return y >= 0 && y < HEIGHT && c != null && is(c.coming, x, y, z);
    }

    /** The same around a place. */
    public boolean comesNear(int x, int y, int z, int around, int above) {
        for (int dz = -around; dz <= around; dz++) for (int dx = -around; dx <= around; dx++) {
            Chunk c = at(x + dx >> 4, z + dz >> 4);
            if (c != null && c.coming != null) for (int dy = -around; dy <= above; dy++) if (coming(x + dx, y + dy, z + dz)) return true;
        }
        return false;
    }

    /** Flying into a chunk the server doesn't count as loaded gets us moved back, so ask this for each new one, once per tick. */
    public void settle(Counts server) {
        followAll();
        waiting.removeIf(c -> !c.here || !c.look && (c.ready = server.counts(c.x, c.z)));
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

    /** One block is another one now, see {@link Blocks} for what it is. */
    public void changed(int x, int y, int z, boolean blocked, boolean lava, boolean still, boolean light) {
        Chunk c = at(x >> 4, z >> 4);
        if (c == null || c.blocked == null || y < 0 || y >= HEIGHT) return;
        if (!c.own) {
            c.blocked = c.blocked.clone();
            c.lava = c.lava.clone();
            c.still = c.still.clone();
            c.light = c.light.clone();
            c.own = true;
        }
        int i = index(x, y, z);
        long bit = 1L << y;
        boolean stopped = stops(x, y, z), wasStill = (c.still[i] & bit) != 0;
        c.blocked[i] = blocked || lava ? c.blocked[i] | bit : c.blocked[i] & ~bit;
        c.lava[i] = lava ? c.lava[i] | bit : c.lava[i] & ~bit;
        c.still[i] = still ? c.still[i] | bit : c.still[i] & ~bit;
        c.light[i] = light ? c.light[i] | bit : c.light[i] & ~bit;
        if (c.cells((z & 15) / 4 * 4 + (x & 15) / 4)) closed++;
        keep(c);
        // Lava that runs where it was going to is nothing new.
        if (stopped == stops(x, y, z) && wasStill == still) {
            if (lava ? !coming(x, y, z) : c.strays) follow(c);
            return;
        }
        for (int dz = -FAR; dz <= FAR; dz++) for (int dx = -FAR; dx <= FAR; dx++) {
            Chunk n = at((x >> 4) + dx, (z >> 4) + dz);
            if (n != null && (n == c || n.falls.length > 0)) follow(n);
        }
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
    /** Goes up each time something is in the way that wasn't. */
    int closed() { return closed; }
    int heed() { return heed; }
    void heed(int what) { heed = what; }
    /** Tells where we are, and how many blocks lava can fall before we hear of it. */
    void we(double x, double y, double z, int soon) {
        this.soon = soon;
        for (heed = ALL; heed > THERE && !clear(x, y, z, 0); ) heed--;
        // Then it isn't lava that is in the way.
        if (heed == THERE && !clear(x, y, z, 0)) heed = ALL;
    }
    /** Whether lava is going to run anywhere around here. */
    boolean fallsNear(double x, double z) {
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Chunk c = at(chunk(x) + dx, chunk(z) + dz);
            if (c != null && c.coming != null) return true;
        }
        return false;
    }

    /** Whether lava to come is in the way in a column. */
    private boolean comes(Chunk c, int i, long lo, long hi) {
        if (heed == ALL) return (c.coming[i] & lo | c.coming[i + 1] & hi) != 0;
        if (heed == THERE) return false;
        long low = c.lava[i], high = c.lava[i + 1];
        for (int k = 0; k < soon; k++) {
            low |= (low >>> 1 | high << 63) & c.coming[i];
            high |= high >>> 1 & c.coming[i + 1];
        }
        return (low & lo | high & hi) != 0;
    }
    int size() { return all.size(); }
    /** Whether the lava of all chunks that came has been followed. */
    boolean followed() { return toFollow.isEmpty(); }
    void missing(int x, int z) { missing.put(key(x, z), true); }
    boolean isMissing(int x, int z) { return !missing.isEmpty() && missing.containsKey(key(x, z)); }
    void lookAgain() { missing.clear(); }

    /** Whether we may be in the chunk this place is in. */
    public boolean ready(double x, double z) {
        Chunk c = at(chunk(x), chunk(z));
        return c != null && c.ready;
    }

    /** Whether one of the chunks around isn't there. The server says nothing about whoever stands still in the air then. */
    boolean atEdge(double x, double z) {
        for (int i = 0; i < 9; i++) if (!ready(x + (i % 3 - 1) * 16, z + (i / 3 - 1) * 16)) return true;
        return false;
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
            if (c.coming != null && comes(c, i, lo, hi)) return false;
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

    /** How many blocks above open lava, or most when it is further, there is ground, or it isn't known. */
    int overLava(double x, double y, double z, int most) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        for (int down = 1; down < most; down++) {
            if (lava(bx, by - down, bz)) return down;
            if (!swims(bx, by - down, bz)) break;
        }
        return most;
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
