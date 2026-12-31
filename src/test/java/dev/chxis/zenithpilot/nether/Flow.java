package dev.chxis.zenithpilot.nether;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;

/**
 * Lava that runs, on top of land that never changes, by the rules of the nether: a block further every 10 ticks, straight down as
 * long as it can, and where it can't up to 7 blocks sideways, towards the nearest edge within 5. Like a server does it, a chunk
 * is made with its springs still closed by nothing but air, and they start when the chunk is near enough to a player to be ticked.
 */
final class Flow {
    interface Told { void changed(int x, int y, int z, boolean lava); }

    private static final int SOURCE = 32, FALLING = 16, DELAY = 10;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** The blocks of a chunk lava ran to, and what its level is there. */
    private static final class Wet {
        final long[] bits = new long[Land.LONGS];
        final Map<Integer, Byte> level = new HashMap<>();
    }

    private record Tick(int at, long order, int x, int y, int z) { }

    private final Terrain terrain;
    private final Random random;
    private final Told told;
    private final Map<Long, Wet> wet = new HashMap<>();
    private final PriorityQueue<Tick> ticks = new PriorityQueue<>((a, b) -> a.at != b.at ? Integer.compare(a.at, b.at) : Long.compare(a.order, b.order));
    private final Set<Long> planned = new HashSet<>();
    private long order;
    private int now;
    /** Chunks that are ticked, those whose springs have begun, and what waits in those that aren't ticked any more. */
    private final Set<Long> awake = new HashSet<>(), begun = new HashSet<>();
    private final Map<Long, ArrayDeque<Tick>> asleep = new HashMap<>();

    Flow(Terrain terrain, long seed, Told told) {
        this.terrain = terrain;
        this.told = told;
        random = new Random(seed);
    }

    private static long key(int cx, int cz) { return (long) cx << 32 | cz & 0xFFFFFFFFL; }
    private static long key(int x, int y, int z) { return (long) (x & 0x1FFFFFF) << 32 | (long) (z & 0x1FFFFFF) << 7 | y; }
    private static int bit(int x, int z) { return ((z & 15) * 16 + (x & 15)) * 2; }

    boolean lava(int x, int y, int z) {
        if (wet.isEmpty() || y < 0 || y >= Land.HEIGHT) return false;
        Wet w = wet.get(key(x >> 4, z >> 4));
        return w != null && (w.bits[bit(x, z) + (y >> 6)] >>> y & 1) != 0;
    }

    /** 1 to 8 for how high it stands, and whether it falls or is a source. 0 without lava. */
    private int level(int x, int y, int z) {
        if (terrain.block(x, y, z) == Terrain.LAVA) return SOURCE | 8;
        return lava(x, y, z) ? wet.get(key(x >> 4, z >> 4)).level.get(bit(x, z) * 64 + y) : 0;
    }

    private boolean open(int x, int y, int z) { return y >= 0 && terrain.block(x, y, z) != Terrain.SOLID; }

    private void set(int x, int y, int z, int level, int delay) {
        Wet w = wet.computeIfAbsent(key(x >> 4, z >> 4), k -> new Wet());
        int i = bit(x, z) + (y >> 6);
        boolean was = (w.bits[i] >>> y & 1) != 0;
        if (level == 0) {
            w.bits[i] &= ~(1L << y);
            w.level.remove(bit(x, z) * 64 + y);
        } else {
            w.bits[i] |= 1L << y;
            w.level.put(bit(x, z) * 64 + y, (byte) level);
        }
        if (was != (level != 0)) told.changed(x, y, z, level != 0);
        plan(x, y, z, delay);
        plan(x, y + 1, z, DELAY);
        plan(x, y - 1, z, DELAY);
        for (int[] s : SIDES) plan(x + s[0], y, z + s[1], DELAY);
    }

    private void plan(int x, int y, int z, int delay) {
        if (y < 0 || y >= Land.HEIGHT || level(x, y, z) == 0 || !planned.add(key(x, y, z))) return;
        ticks.add(new Tick(now + delay, order++, x, y, z));
    }

    private void begin(int cx, int cz) {
        if (begun.add(key(cx, cz))) for (int s : terrain.springs(cx, cz)) plan(cx * 16 + (s >> 7 & 15), s & 127, cz * 16 + (s >> 11), 1);
    }

    /** What chunks are ticked now. A new one starts its springs, one that comes back goes on where it stopped. */
    void around(int cx, int cz, int far) {
        awake.removeIf(k -> Math.abs((int) (k >> 32) - cx) > far || Math.abs((int) (long) k - cz) > far);
        for (int z = cz - far; z <= cz + far; z++) for (int x = cx - far; x <= cx + far; x++) {
            if (!awake.add(key(x, z))) continue;
            begin(x, z);
            var rest = asleep.remove(key(x, z));
            if (rest != null) for (Tick t : rest) ticks.add(new Tick(now + 1, order++, t.x, t.y, t.z));
        }
    }

    /** Land where the lava ran long ago: all of it at once. */
    void old(int cx, int cz) {
        begin(cx, cz);
        for (int i = 0; i < 200_000 && !ticks.isEmpty(); i++) {
            Tick t = ticks.poll();
            planned.remove(key(t.x, t.y, t.z));
            now = Math.max(now, t.at);
            run(t.x, t.y, t.z);
        }
    }

    /** Land far away is as it was made again, or one long flight would take all the memory. */
    void forget(int cx, int cz, int far) {
        java.util.function.Predicate<Long> gone = k -> Math.abs((int) (k >> 32) - cx) > far || Math.abs((int) (long) k - cz) > far;
        wet.keySet().removeIf(gone);
        begun.removeIf(gone);
        for (var it = asleep.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!gone.test(e.getKey())) continue;
            for (Tick t : e.getValue()) planned.remove(key(t.x, t.y, t.z));
            it.remove();
        }
    }

    void tick(int now) {
        this.now = now;
        while (!ticks.isEmpty() && ticks.peek().at <= now) {
            Tick t = ticks.poll();
            long chunk = key(t.x >> 4, t.z >> 4);
            if (!awake.contains(chunk)) {
                asleep.computeIfAbsent(chunk, k -> new ArrayDeque<>()).add(t);
                continue;
            }
            planned.remove(key(t.x, t.y, t.z));
            run(t.x, t.y, t.z);
        }
    }

    private void run(int x, int y, int z) {
        int is = level(x, y, z);
        if (is == 0) return;
        if ((is & SOURCE) == 0) {
            int now = wants(x, y, z);
            if (now != is) {
                set(x, y, z, now, now > is && now < FALLING && random.nextInt(4) != 0 ? 4 * DELAY : DELAY);
                if (now == 0) return;
                is = now;
            }
        }
        if (level(x, y - 1, z) == 0 && open(x, y - 1, z)) {
            set(x, y - 1, z, FALLING | 8, DELAY);
            int sources = 0;
            for (int[] s : SIDES) if ((level(x + s[0], y, z + s[1]) & SOURCE) != 0) sources++;
            if (sources < 3) return;
        } else if ((is & SOURCE) == 0 && open(x, y - 1, z)) return;
        if ((is & FALLING) == 0 && (is & 15) <= 1) return;
        int best = 1000;
        int[] far = new int[4];
        for (int i = 0; i < 4; i++) {
            int a = x + SIDES[i][0], b = z + SIDES[i][1];
            far[i] = !passes(a, y, b) ? 2000 : open(a, y - 1, b) ? 0 : slope(a, y, b, 1, i ^ 1);
            best = Math.min(best, far[i]);
        }
        for (int i = 0; i < 4; i++) {
            int a = x + SIDES[i][0], b = z + SIDES[i][1];
            if (far[i] == best && level(a, y, b) == 0) set(a, y, b, wants(a, y, b), DELAY);
        }
    }

    private boolean passes(int x, int y, int z) { return open(x, y, z) && (level(x, y, z) & SOURCE) == 0; }

    /** How far it is to an edge it can fall over. */
    private int slope(int x, int y, int z, int depth, int from) {
        int best = 1000;
        for (int i = 0; i < 4; i++) {
            int a = x + SIDES[i][0], b = z + SIDES[i][1];
            if (i == from || !passes(a, y, b)) continue;
            if (open(a, y - 1, b)) return depth;
            if (depth < 4) best = Math.min(best, slope(a, y, b, depth + 1, i ^ 1));
        }
        return best;
    }

    /** What the blocks around make of this one. */
    private int wants(int x, int y, int z) {
        if (level(x, y + 1, z) != 0) return FALLING | 8;
        int most = 0;
        for (int[] s : SIDES) most = Math.max(most, level(x + s[0], y, z + s[1]) & 15);
        return Math.max(0, most - 1);
    }
}
