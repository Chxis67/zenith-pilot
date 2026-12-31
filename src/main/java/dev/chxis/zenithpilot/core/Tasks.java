package dev.chxis.zenithpilot.core;

import java.util.OptionalLong;

/** Everything a person can ask for. Discord commands and the website both use only this. Coordinates are blocks, gaps are chunks. */
public interface Tasks {
    /** ok false means nothing changed, and text says why in plain English. */
    record Answer(boolean ok, String text) {}
    enum After { SPIRAL, LANES, CIRCLE, STRAIGHT }

    Answer flyTo(double x, double z, After after);
    /** The same through the nether: it makes a portal, flies there, and makes one back. */
    default Answer goThroughNether(double x, double z, After after) { return new Answer(false, "This can't fly in the nether."); }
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
    /** The planned line ahead as x, z pairs, for the map. */
    double[] plan(int points);
}
