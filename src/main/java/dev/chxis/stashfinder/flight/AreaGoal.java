package dev.chxis.stashfinder.flight;

import dev.chxis.stashfinder.core.Vec2;

import java.util.Locale;

/**
 * How far an endless pattern is with an area of some size, for a time estimate. The pattern itself never stops there.
 *
 * <p>For a spiral the area is a square around its start. Back-and-forth lanes have a length of their own, so there the
 * size is how far the lanes have moved sideways.
 *
 * @param size chunks
 */
record AreaGoal(Pattern pattern, long size) {
    /** More chunks than the world is wide. */
    private static final long MOST = 4_000_000;

    /** The first of size, twice that, twice that again ... that isn't searched yet. */
    static AreaGoal next(Pattern p, int size, long leg, Vec2 spot) {
        AreaGoal goal = new AreaGoal(p, Math.max(1, size));
        double done = p.done(leg, spot);
        while (goal.size < MOST && goal.blocks() <= done) goal = new AreaGoal(p, goal.size * 2);
        return goal;
    }

    /** Blocks to fly from the start of the pattern until all of the area is seen. */
    double blocks() {
        long gap = pattern.gapChunks();
        if (pattern.kind() == Pattern.Kind.SPIRAL) {
            // Every time around moves all four sides out by a gap, and a lane sees half a gap to each side.
            long around = (size + gap - 1) / (2 * gap);
            return 4.0 * around * (around + 1) * pattern.gap();
        }
        long lanes = (size + gap - 1) / gap;
        return lanes * (double) pattern.laneLength() + (lanes - 1) * pattern.gap();
    }

    double left(long leg, Vec2 spot) { return Math.max(0, blocks() - pattern.done(leg, spot)); }

    /** Rounded down, so it doesn't say 100 before the end. */
    double percent(long leg, Vec2 spot) {
        return blocks() <= 0 ? 100 : Math.floor(Math.min(1, pattern.done(leg, spot) / blocks()) * 1000) / 10;
    }

    /** e.g. "1,000 x 1,000 chunks" */
    String text() {
        long wide = pattern.kind() == Pattern.Kind.SPIRAL ? size : Math.max(1, Math.round(pattern.laneLength() / 16.0));
        return String.format(Locale.ROOT, "%,d x %,d chunks", wide, size);
    }

    /** With where it is, e.g. "1,000 x 1,000 chunks around the start" */
    String where() {
        return text() + (pattern.kind() == Pattern.Kind.SPIRAL ? " around the start"
                : " from the start and to the " + (pattern.right() ? "right" : "left"));
    }
}
