package dev.chxis.zenithpilot.core;

import java.util.List;

/** Where trails of other players likely run through land we have never seen, between our flights. Only for looking: nothing flies by it. Never waits for the work behind it. */
public interface LikelyTrails {
    enum Kind {
        /** It fits what was seen on both sides, and over several flights or with a clear direction. */
        LIKELY,
        /** It fits, but it could be two trails too. */
        MAYBE,
        /** The last flight there saw it leave, and it is drawn a bit further. */
        GOES_ON,
        /** One of two ways that fit about as well. */
        EITHER
    }

    /** A straight line in blocks, from where a trail leaves the land we have seen to where it comes back in. */
    record Piece(int x1, int z1, int x2, int z2, Kind kind) { }

    /**
     * Those that touch a box, the likely ones first.
     * @param shortest shorter ones are left out, in blocks
     */
    List<Piece> in(String dimension, double west, double north, double east, double south, double shortest, int most);
    /** False until the whole map was looked through once after a start. */
    boolean ready();
}
