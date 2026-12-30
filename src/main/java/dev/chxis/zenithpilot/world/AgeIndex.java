package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.world.Tile.Key;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The ages of chunks for the bot's thread, which asks many times a tick and must never wait. What isn't in memory is
 * UNKNOWN for a moment and read meanwhile. Only the map's thread changes anything here.
 */
final class AgeIndex {
    /** Squares of 32 by 32 chunks, about 1 kB each. */
    private static final int MOST = 1500;
    private static final VarHandle CELLS = MethodHandles.arrayElementVarHandle(byte[].class);
    private static final Age[] AGES = Age.values();

    private static final class Part {
        final byte[] cells = new byte[32 * 32];
        boolean read;
        volatile int used;
    }

    private final ConcurrentHashMap<Key, Part> parts = new ConcurrentHashMap<>();
    private final Consumer<Key> wanted;
    private volatile int now;

    /** @param wanted told once about each square that has to be read; must not wait for the disk itself */
    AgeIndex(Consumer<Key> wanted) { this.wanted = wanted; }

    /** From any thread. */
    Age get(String dimension, int x, int z) {
        Key key = key(dimension, x, z);
        Part part = parts.get(key);
        if (part == null) {
            if (parts.putIfAbsent(key, part = new Part()) == null) wanted.accept(key);
            return Age.UNKNOWN;
        }
        if (part.used != now) part.used = now;
        return AGES[(byte) CELLS.getAcquire(part.cells, (z & 31) * 32 + (x & 31))];
    }

    void put(String dimension, int x, int z, Age age, TileStore from) {
        Key key = key(dimension, x, z);
        read(key, from);
        CELLS.setRelease(parts.get(key).cells, (z & 31) * 32 + (x & 31), (byte) age.ordinal());
    }

    void read(Key key, TileStore from) {
        Part part = parts.computeIfAbsent(key, k -> new Part());
        if (part.read) return;
        part.used = now;
        Age[] ages = from.ages(key);
        for (int i = 0; i < ages.length; i++) CELLS.setRelease(part.cells, i, (byte) ages[i].ordinal());
        part.read = true;
    }

    /** Once a second. */
    void clean() {
        now++;
        int over = parts.size() - MOST;
        if (over <= 0) return;
        record Old(Key key, int used) { }
        parts.entrySet().stream().map(e -> new Old(e.getKey(), e.getValue().used)).sorted(Comparator.comparingInt(Old::used))
            .limit(over + MOST / 10).toList().forEach(old -> parts.remove(old.key()));
    }

    private static Key key(String dimension, int x, int z) { return new Key(dimension, Tile.FIRST, x >> 5, z >> 5); }
}
