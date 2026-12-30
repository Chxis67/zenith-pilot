package dev.chxis.zenithpilot.core;

import java.util.List;

/** Where it's worth searching next, worked out from the map. Can be asked from any thread and never waits for the work behind it. */
public interface Leads {
    enum Kind {
        /** A trail of old chunks that goes on into land we have never seen. */
        TRAIL("Trail goes on here"),
        /** Much more old land than a trail leaves. */
        PATCH("Someone was busy here");

        public final String title;
        Kind(String title) { this.title = title; }
    }

    /**
     * @param x    in blocks, as z
     * @param yaw  the direction it goes on in, or NaN when it is open all around
     * @param good false is only a maybe
     * @param away blocks from the account, or NaN when it isn't in this dimension
     */
    record Lead(String id, Kind kind, String dimension, int x, int z, float yaw, boolean good, double away, String why) { }

    /** Best first. NaN for x and z when the account isn't there. */
    List<Lead> best(String dimension, double x, double z, int most);
    /** False until the whole map was looked through once after a start. */
    boolean ready();
    /** Never shows this one again, nor others right beside it. */
    Tasks.Answer hide(String id);
    Tasks.Answer showHidden();
    int hidden();
}
