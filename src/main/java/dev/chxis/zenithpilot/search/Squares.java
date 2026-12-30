package dev.chxis.zenithpilot.search;

import java.io.IOException;
import java.util.Map;

/** The ages of chunks in squares of 256 by 256, read from the saved map. Both methods may wait for the disk. */
public interface Squares {
    /** What is known about a chunk. NEW is everything we got that isn't old. */
    byte UNSEEN = 0, NEW = 1, OLD = 2, OLD_1_12 = 3;
    int SIDE = 256;

    record Place(int x, int z) { }

    /** All squares with something in them, each with a text that changes when it does. */
    Map<Place, String> stamps(String dimension) throws IOException;

    /** Row by row, or null when nothing was seen there. */
    byte[] square(String dimension, Place place);
}
