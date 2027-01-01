package dev.chxis.zenithpilot.core;

import java.util.List;

/**
 * What the account was told to do and how far that is, for showing. What isn't known is null, and never guessed.
 *
 * @param arriving it is still on the way to where this begins
 * @param back     x, z where it goes on, when it is on the way back to there, or null
 * @param lines    for a box, a spiral or lanes, otherwise null
 * @param trail    for a trail, otherwise null
 */
public record Job(Kind kind, boolean arriving, double[] back, Lines lines, Trail trail, Shape shape) {
    public enum Kind { NONE, BOX, SPIRAL, LANES, TRAIL, CIRCLE, STRAIGHT }

    public static final Job NONE = place(Kind.NONE, false);

    public static Job place(Kind kind, boolean arriving) { return new Job(kind, arriving, null, null, null, Shape.NOTHING); }

    /**
     * @param lane    the one it flies, from 1
     * @param done    lanes flown to their end
     * @param length  blocks of a lane, or 0 for a spiral
     * @param across  blocks that a spiral has searched from side to side, or 0
     * @param x       where it began, which is the middle of a spiral
     * @param after   the box before these lanes is done
     * @param times   how long its parts take
     * @param box     null when there is no end
     * @param skips   it leaves out what is already searched. Then all of this only counts what is left
     * @param over    what it is on the way back to is the next piece of a spiral, and not where it stopped
     */
    public record Lines(int gap, long lane, long done, double length, double across, double x, double z, boolean after, Times times, Box box, boolean skips, boolean over) {
        public Lines(int gap, long lane, long done, double length, double across, double x, double z, boolean after, Times times, Box box) { this(gap, lane, done, length, across, x, z, after, times, box, false, false); }
    }

    /**
     * Seconds at the usual pace. NaN is not known or doesn't fit this kind.
     *
     * @param line      left on this side of a spiral or this lane, or on the way to the next lane. NaN while it isn't on it
     * @param turning   it is between two lanes
     * @param lane      a whole lane and the way to the next one
     * @param round     all four sides of this round of a spiral
     * @param roundLeft of it. NaN while it isn't on it
     * @param nextRound the one after it
     * @param reach     a round number of blocks that will be searched to every side of the middle
     * @param reachIn   until then. NaN while it isn't on it
     * @param flown     blocks on this pattern so far
     * @param chunks    that it has searched
     * @param anHour    chunks that it searches in an hour
     */
    public record Times(double line, boolean turning, double lane, double round, double roundLeft, double nextRound, double reach, double reachIn, double flown, double chunks, double anHour) { }

    /**
     * @param width blocks along x, and depth along z
     * @param lanes how many it has in all
     * @param share searched, from 0 to 1
     */
    public record Box(double width, double depth, long lanes, double share, double seconds) { }

    /**
     * @param doing    in words
     * @param followed blocks so far, or NaN
     * @param splits   how many are saved for later
     * @param at       x, z of the last place on it, or null
     */
    public record Trail(String doing, double followed, int splits, double[] at) { }

    /**
     * For the map. All of them are x, z pairs.
     *
     * @param outline  the corners of a box, or null
     * @param searched four corners each
     * @param path     the trail as far as it was followed, in pieces
     * @param splits   places
     */
    public record Shape(double[] outline, List<double[]> searched, List<double[]> path, double[] splits) {
        public static final Shape NOTHING = new Shape(null, List.of(), List.of(), new double[0]);
    }
}
