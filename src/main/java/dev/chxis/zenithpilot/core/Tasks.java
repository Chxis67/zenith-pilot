package dev.chxis.zenithpilot.core;

import java.util.List;
import java.util.OptionalLong;

/** Everything a person can ask for. Discord commands and the website both use only this. Coordinates are blocks, gaps are chunks. */
public interface Tasks {
    /** ok false means nothing changed, and text says why in plain English. */
    record Answer(boolean ok, String text) {}
    enum After { SPIRAL, LANES, CIRCLE, STRAIGHT }

    /**
     * What it does when it is there.
     * @param gap    0 lets the pilot choose
     * @param length of each lane, in chunks. 0 is the usual
     * @param yaw    of the first lane, or NaN to go on the way it came
     * @param all    whether spirals and lanes also search land that is searched already, or null for the usual
     */
    record There(After after, int gap, int length, float yaw, Boolean all) {
        public There(After after, int gap, int length, float yaw) { this(after, gap, length, yaw, null); }
        public There(After after) { this(after, 0, 0, Float.NaN); }
    }

    Answer flyTo(double x, double z, There there);
    default Answer flyTo(double x, double z, After after) { return flyTo(x, z, new There(after)); }
    /** The same through the nether: it makes a portal, flies there, and makes one back. */
    default Answer goThroughNether(double x, double z, There there) { return new Answer(false, "This can't fly in the nether."); }
    default Answer goThroughNether(double x, double z, After after) { return goThroughNether(x, z, new There(after)); }
    /** Which way it would take to a place by itself, now. It only looks. */
    default Choice choose(double x, double z) { return Choice.NONE; }
    /** To a place a person gave, the way {@link #choose} says. @param nether what they were told. When that isn't so any more, nothing starts */
    default Answer travel(double x, double z, There there, boolean nether) { return flyTo(x, z, there); }
    /** From how many blocks on it chooses the nether. */
    default int netherFrom() { return Choice.USUAL; }
    default Answer netherFrom(int blocks) { return new Answer(false, "This can't fly in the nether."); }
    /** NaN for x and z means where the account is now. */
    Answer spiral(double x, double z, int gap);
    Answer lanes(double x, double z, int gap, int laneLengthChunks, float yaw);
    Answer box(double x1, double z1, double x2, double z2, int gap);

    // Leaving out land that is already searched. All of it, or null for the usual

    default Answer spiral(double x, double z, int gap, Boolean all) { return spiral(x, z, gap); }
    default Answer lanes(double x, double z, int gap, int laneLengthChunks, float yaw, Boolean all) { return lanes(x, z, gap, laneLengthChunks, yaw); }
    default Answer box(double x1, double z1, double x2, double z2, int gap, Boolean all) { return box(x1, z1, x2, z2, gap); }
    /**
     * @param seconds to search it
     * @param left    the share of it that is left out, from 0 to 1
     * @param reading the map isn't read yet, so it can be less
     */
    record Estimate(OptionalLong seconds, double left, boolean reading) { }
    default Estimate estimate(double x1, double z1, double x2, double z2, int gap, Boolean all) { return new Estimate(estimate(x1, z1, x2, z2, gap), 0, false); }
    /** Whether new spirals, lanes and boxes leave it out. */
    default boolean skips() { return true; }
    default Answer skip(boolean on) { return new Answer(false, "This can't be changed here."); }
    /** Whether the one it flies now does, from here on. */
    default Answer skipNow(boolean on) { return new Answer(false, "This can't be changed here."); }
    /** How many months land counts as searched, or 0 for always. */
    default int searchedFor() { return 12; }
    default Answer searchedFor(int months) { return new Answer(false, "This can't be changed here."); }

    /**
     * A spiral, lanes or a box that something else replaced. It never goes on by itself.
     * @param at      when it was replaced, as milliseconds. No two have the same, so it also names one
     * @param text    what it is and how far
     * @param x       where it goes on, and z
     * @param blocks  to there, or NaN when the account isn't in that dimension
     * @param seconds the same through the overworld
     * @param nether  why the nether would be the better way there and how to order that, or null
     */
    record Kept(long at, String dimension, String text, double x, double z, double blocks, double seconds, String nether) { }
    /** Newest first. */
    default List<Kept> kept() { return List.of(); }
    /** Whether what it flies now would be kept too. */
    default boolean keepsThis() { return false; }
    /** Goes on with one of those where it was left. @param at its name */
    default Answer goOnWith(long at) { return new Answer(false, "This can't go on with an older task."); }
    /** The same, but it goes there through the nether. @param at its name, or 0 for the one it is flying back to now */
    default Answer goOnThroughNether(long at) { return new Answer(false, "This can't fly in the nether."); }
    /**
     * A way at a split that it didn't take, or the place where it left a trail.
     * @param number names it, also later
     * @param left   it was on this trail and left it here
     * @param yaw    the direction it goes on in
     * @param seen   as milliseconds, or 0 when that isn't known
     * @param blocks to there, or NaN when the account isn't in that dimension
     * @param seconds the same
     * @param own    it belongs to the trail it follows now, and it goes there by itself when that ends
     * @param going  it is on the way there
     */
    record Split(int number, boolean left, String dimension, double x, double z, float yaw, long seen, double blocks, double seconds, boolean own, boolean going) { }
    /** Nearest first, and those in other dimensions last. */
    default List<Split> splits() { return List.of(); }
    /** Flies to one of them and follows it. @param number its name */
    default Answer followSplit(int number) { return new Answer(false, "This can't follow a saved split."); }
    /** The lines of all trails it has followed, the oldest first. Never waits. */
    default List<Followed> followed() { return List.of(); }
    Answer trail();
    /** Flies to a trail and follows it from there. @param yaw the direction it goes on in */
    Answer trail(double x, double z, float yaw);
    /** Whether to leave trails that go back and forth when a better one is known. */
    Answer zigzags(boolean leave);
    Answer gap(int chunks);
    /** Whether it flies once around each find. */
    default boolean circlesFinds() { return false; }
    default Answer circleFinds(boolean on) { return new Answer(false, "This can't fly around what it finds."); }
    /** Discord hears about finds with this score or more. 0 is for all. */
    default int discordFrom() { return 0; }
    default Answer discordFrom(int score) { return new Answer(false, "This can't choose what Discord hears about."); }
    /** What it does on such a round, or null when it is on none. */
    default String round() { return null; }
    Answer height(int y);
    /** Logs out for a while when a stranger is closer than this many blocks. 0 turns it off. */
    Answer strangers(int blocks);
    Answer pause();
    Answer resume();
    /** Logs the account out and keeps it out until start(). */
    Answer logOut();
    Answer start();
    /** Seconds to search this box with this gap, or empty if it can't be worked out. */
    OptionalLong estimate(double x1, double z1, double x2, double z2, int gap);
    /** Blocks per second it usually makes in the overworld. */
    default double pace() { return 30; }
    /**
     * The place it was sent to.
     * @param dimension where that is
     * @param blocks    to go, as blocks of that dimension, or NaN when it isn't known
     * @param seconds   left, or NaN
     * @param there     it has arrived and waits there
     */
    record Goal(String dimension, double x, double z, double blocks, double seconds, boolean there) { }
    /** Null when it isn't on the way to a place, as in the middle of a spiral. */
    default Goal goal() { return null; }
    /** What it was told to do and how far that is, or null when this can't tell. Its places are in {@link #planDimension}. */
    default Job job() { return null; }
    /** When it was told, as milliseconds, or 0 when that isn't known. */
    default long jobSince() { return 0; }
    /** Logged out by someone or by a safety rule, until it is started or until {@link #backAt}. */
    default boolean isLoggedOut() { return false; }
    /** When it logs in again by itself, as milliseconds, or 0. */
    default long backAt() { return 0; }
    /** The dimension of {@link #plan}, or null for the one the account is in. */
    default String planDimension() { return null; }
    /** The planned line ahead as x, z pairs, for the map. */
    double[] plan(int points);
}
