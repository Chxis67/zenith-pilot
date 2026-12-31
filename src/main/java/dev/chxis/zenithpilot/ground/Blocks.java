package dev.chxis.zenithpilot.ground;

/** The world around, as far as it is known. */
public interface Blocks {
    Kind at(int x, int y, int z);
    /** Y above the highest block there, or {@link Integer#MIN_VALUE} when its chunk hasn't arrived. */
    int top(int x, int z);

    default Kind at(Cell c) { return at(c.x(), c.y(), c.z()); }
}
