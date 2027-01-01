package dev.chxis.zenithpilot.core;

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
     */
    record There(After after, int gap, int length, float yaw) {
        public There(After after) { this(after, 0, 0, Float.NaN); }
    }

    Answer flyTo(double x, double z, There there);
    default Answer flyTo(double x, double z, After after) { return flyTo(x, z, new There(after)); }
    /** The same through the nether: it makes a portal, flies there, and makes one back. */
    default Answer goThroughNether(double x, double z, There there) { return new Answer(false, "This can't fly in the nether."); }
    default Answer goThroughNether(double x, double z, After after) { return goThroughNether(x, z, new There(after)); }
    /** NaN for x and z means where the account is now. */
    Answer spiral(double x, double z, int gap);
    Answer lanes(double x, double z, int gap, int laneLengthChunks, float yaw);
    Answer box(double x1, double z1, double x2, double z2, int gap);
    Answer trail();
    /** Flies to a trail and follows it from there. @param yaw the direction it goes on in */
    Answer trail(double x, double z, float yaw);
    /** Whether to leave trails that go back and forth when a better one is known. */
    Answer zigzags(boolean leave);
    Answer gap(int chunks);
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
    /** The planned line ahead as x, z pairs, for the map. */
    double[] plan(int points);
}
