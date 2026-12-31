package dev.chxis.zenithpilot.fly;

import java.util.Arrays;

/**
 * How long the server takes to answer. The player list says 0 after a login and comes near the truth in steps of half a
 * minute, so what the proxy measured counts as well. That may be one slow answer, so it is the middle one of the last few.
 */
final class Pings {
    private static final int KEPT = 5, MOST = 20, TICK = 50;
    /** The proxy measures every 5 seconds, and what is older than a minute may be from another connection. */
    private static final long EVERY = 5000, OLD = 60_000;
    private final long[] last = new long[KEPT];
    private int count;
    private long at;

    /** @return ticks, from what the player list says and what the proxy measured last, or 0 where one knows nothing, in ms */
    synchronized int ticks(long listed, long measured, long now) {
        if (now - at > OLD) count = 0;
        if (measured > 0 && (count == 0 || now - at >= EVERY)) {
            last[count++ % KEPT] = measured;
            // So that it stays the number of those that are filled, and which one is next.
            if (count == 2 * KEPT) count = KEPT;
            at = now;
        }
        return (int) Math.min(MOST, Math.max(listed, middle()) / TICK);
    }

    private long middle() {
        int n = Math.min(count, KEPT);
        if (n == 0) return 0;
        long[] sorted = Arrays.copyOf(last, n);
        Arrays.sort(sorted);
        return sorted[(n - 1) / 2];
    }
}
