package dev.chxis.zenithpilot.fly;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Knows which chunks an anti-cheat counts as loaded: the ones that came before a ping we have answered. Whoever flies into
 * another one is moved back to its border. Pings, answers and chunks are reported in the order they pass the network.
 */
final class Arrivals {
    /** Without any ping after it for this long, there is nothing to wait for. */
    private static final long NO_PING_MS = 500;

    private record Chunk(int ping, long time) { }
    private record Ping(int id, int number) { }

    private final Map<Long, Chunk> chunks = new HashMap<>();
    private final ArrayDeque<Ping> open = new ArrayDeque<>();
    private int pinged, answered;
    private long last;

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    synchronized void came(int x, int z, long now) {
        chunks.put(key(x, z), new Chunk(pinged, now));
        last = now;
    }

    /** Milliseconds since the last chunk came. */
    synchronized long quiet(long now) { return now - last; }

    synchronized void left(int x, int z) { chunks.remove(key(x, z)); }

    synchronized void ping(int id) { open.add(new Ping(id, ++pinged)); }

    synchronized void answered(int id) {
        // Zenith tries some answers twice, and lets only the one through that is next.
        if (!open.isEmpty() && open.peek().id == id) answered = open.poll().number;
    }

    synchronized void forget() {
        chunks.clear();
        open.clear();
        pinged = answered = 0;
    }

    /** For a chunk that is here. One we know nothing about came before we listened. */
    synchronized boolean counts(int x, int z, long now) {
        var c = chunks.get(key(x, z));
        return c == null || answered > c.ping || pinged == c.ping && now - c.time > NO_PING_MS;
    }
}
