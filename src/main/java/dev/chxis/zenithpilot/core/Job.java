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
     * @param box     null when there is no end
     */
    public record Lines(int gap, long lane, long done, double length, double across, double x, double z, boolean after, Box box) { }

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
