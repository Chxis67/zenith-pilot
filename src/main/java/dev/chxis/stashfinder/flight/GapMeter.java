package dev.chxis.stashfinder.flight;

import java.util.ArrayDeque;
import java.util.OptionalInt;

/** Decides how many chunks to each side the server reliably sends while flying. */
final class GapMeter {
    /** Chunks from before take-off are left behind first, since a standing player gets more of them. */
    static final double WARM_UP = 256;
    static final int WINDOW = 12;
    static final int GIVE_UP = 60;
    static final int FALLBACK = 3;

    private final ArrayDeque<Integer> window = new ArrayDeque<>();
    private int samples;

    /**
     * @param flown blocks flown since measuring began
     * @param side  chunks loaded to the poorer side of the flight path
     * @return the number to use, once known
     */
    OptionalInt add(double flown, int side) {
        if (flown < WARM_UP) return OptionalInt.empty();
        samples++;
        window.addLast(side);
        if (window.size() > WINDOW) window.removeFirst();
        if (window.size() < WINDOW) return OptionalInt.empty();
        int[] sorted = window.stream().mapToInt(i -> i).sorted().toArray();
        if (sorted[0] >= 2 && sorted[WINDOW - 1] - sorted[0] <= 1) return OptionalInt.of(sorted[0]);
        if (samples < GIVE_UP) return OptionalInt.empty();
        // Never settled: a low but typical value, since too small a gap only costs time.
        return OptionalInt.of(Math.max(FALLBACK, sorted[WINDOW / 4]));
    }

    static int gap(int side, int overlap) { return Math.max(1, 2 * side + 1 - overlap); }
}
