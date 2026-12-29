package dev.chxis.stashfinder.follow;

/** What is known about one chunk. */
public enum Cell {
    /** Never received. Says nothing about whether there is a trail. */
    UNSEEN,
    /** Generated for the first time when we came, so nobody has been here. */
    NEW,
    /** Loaded by someone before (red on the map). */
    OLD,
    /** Loaded before Minecraft 1.17 (green or yellow on the map). */
    ANCIENT
}
