package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.WorldMap.Seen;
import dev.chxis.zenithpilot.world.Tile.Key;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Which chunks are on the map, one bit each, for planning over many of them without waiting. What isn't here yet is read from
 * the tiles by a thread of its own.
 *
 * <p>The tiles know when each chunk was seen first, and not when it was seen last. So land stops counting a while after the first
 * time, which is too early when it was seen again since, and never too late. What arrives while this runs counts again.
 */
final class SeenIndex {
    /** Squares of 32 by 32 chunks, about 300 bytes each. */
    private static final int MOST = 40_000;
    private static final long MONTH = 2_629_746_000L;
    private static final VarHandle ROWS = MethodHandles.arrayElementVarHandle(int[].class);

    private static final class Part {
        final int[] rows = new int[32];
        /** Goes up when something is added, so that other threads see it. */
        volatile int ready;
        volatile int used;
    }

    private record Place(String dimension, int x, int z) { }

    private final ConcurrentHashMap<Place, Part> parts = new ConcurrentHashMap<>();
    private final TileStore tiles;
    private final ExecutorService reader = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ZenithPilot seen land");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private volatile int now;
    private int months;

    SeenIndex(TileStore tiles) { this.tiles = tiles; }

    Seen of(String dimension, int months) {
        synchronized (this) {
            if (this.months != months) parts.clear();
            this.months = months;
        }
        return (x, z) -> square(new Place(dimension, x, z), months);
    }

    private int[] square(Place at, int months) {
        Part part = parts.get(at);
        if (part == null) {
            part = new Part();
            part.used = now;
            Part mine = part;
            if (parts.putIfAbsent(at, part) == null) try {
                reader.execute(() -> read(at, mine, months));
            } catch (RejectedExecutionException e) {
                // Closed.
            }
            return null;
        }
        if (part.used != now) part.used = now;
        return part.ready == 0 ? null : part.rows;
    }

    private void read(Place at, Part part, int months) {
        try {
            int[] times = tiles.times(new Key(at.dimension, Tile.FIRST, at.x, at.z));
            int since = months == 0 ? 1 : TileStore.steps(System.currentTimeMillis() - months * MONTH);
            if (times != null) for (int i = 0; i < times.length; i++) if (times[i] >= since) ROWS.getAndBitwiseOr(part.rows, i >> 5, 1 << (i & 31));
            part.ready++;
        } catch (RuntimeException e) {
            // Left as not known, and read again when someone asks the next time.
            parts.remove(at, part);
        }
    }

    /** A chunk has just arrived. Only on the map's thread. */
    void put(String dimension, int x, int z) {
        Part part = parts.get(new Place(dimension, x >> 5, z >> 5));
        if (part == null) return;
        ROWS.getAndBitwiseOr(part.rows, z & 31, 1 << (x & 31));
        if (part.ready != 0) part.ready = part.ready == Integer.MAX_VALUE ? 1 : part.ready + 1;
    }

    /** Once a second. */
    void clean() {
        now++;
        int over = parts.size() - MOST;
        if (over <= 0) return;
        record Old(Place place, int used) { }
        parts.entrySet().stream().map(e -> new Old(e.getKey(), e.getValue().used)).sorted(Comparator.comparingInt(Old::used))
            .limit(over + MOST / 10).toList().forEach(old -> parts.remove(old.place()));
    }

    void stop() { reader.shutdownNow(); }
}
