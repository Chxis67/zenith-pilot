package dev.chxis.zenithpilot.moment;

import dev.chxis.zenithpilot.core.Moment.Kind;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Keeps the same thing from being recorded again and again. */
final class Often {
    static final long HOUR = 3_600_000;
    /** In an hour: of the same thing, and of everything that is no log-out or worse. */
    static final int SAME = 3, ALL = 20;

    private final Map<String, ArrayDeque<Long>> same = new HashMap<>();
    private final ArrayDeque<Long> all = new ArrayDeque<>();
    private int skipped;

    /** Numbers don't make it another thing. */
    static String what(Kind kind, String text) { return kind + " " + text.replaceAll("\\d+", "#"); }

    boolean may(Kind kind, String text, long now) {
        same.values().removeIf(times -> old(times, now).isEmpty());
        old(all, now);
        var times = same.computeIfAbsent(what(kind, text), k -> new ArrayDeque<>());
        boolean small = kind.compareTo(Kind.LOGGED_OUT) < 0;
        if (times.size() >= SAME || small && all.size() >= ALL) {
            skipped++;
            return false;
        }
        times.add(now);
        if (small) all.add(now);
        return true;
    }

    private static ArrayDeque<Long> old(ArrayDeque<Long> times, long now) {
        while (!times.isEmpty() && now - times.peek() >= HOUR) times.poll();
        return times;
    }

    /** How many it has left out since this was asked the last time. */
    int skipped() {
        int n = skipped;
        skipped = 0;
        return n;
    }
}
