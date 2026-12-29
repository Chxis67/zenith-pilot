package dev.chxis.stashfinder.flight;

import dev.chxis.stashfinder.core.Vec2;

/**
 * The geometry the user has chosen in the settings.
 *
 * @param gapChunks used when autoGap is off
 * @param start     typed start, or null for where the player is
 */
record Choice(Pattern.Kind kind, Heading first, boolean right, long laneLength,
              boolean autoGap, int overlap, int gapChunks, Vec2 start) {

    /** Whether a saved pattern can go on under these settings. Settings that pattern doesn't use are ignored. */
    boolean matches(SavedPattern saved) {
        Pattern p = saved.pattern();
        return p.kind() == kind && (kind == Pattern.Kind.BOX || p.first() == first && p.right() == right)
                && (kind != Pattern.Kind.BACK_AND_FORTH || p.laneLength() == laneLength)
                && (autoGap ? saved.autoGap() && saved.overlap() == overlap : p.gapChunks() == gapChunks)
                && (start == null || start.equals(p.start()));
    }

    Pattern pattern(Vec2 from, int gap) { return new Pattern(kind, from, gap, laneLength, first, right); }
}
