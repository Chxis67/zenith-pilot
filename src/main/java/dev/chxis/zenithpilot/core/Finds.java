package dev.chxis.zenithpilot.core;

import java.util.List;

/** Stashes, bases, other places that players built, and trail notes, newest last. */
public interface Finds {
    /** The title of what is probably natural. */
    String MAYBE = "Maybe a stash";

    /** @param score how sure it is, from 1 to 100. 0 for trail notes, and for what was found before there were scores */
    record Find(long time, String dimension, int x, int y, int z, String title, String why, boolean big, int score) {
        public Find(long time, String dimension, int x, int y, int z, String title, String why, boolean big) { this(time, dimension, x, y, z, title, why, big, 0); }

        /** Whether Discord hears about it. @param from the lowest score for that */
        public boolean isSure(int from) { return score == 0 || score >= from; }
    }
    List<Find> all();
}
