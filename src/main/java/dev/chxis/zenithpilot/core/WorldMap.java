package dev.chxis.zenithpilot.core;

/** The map drawn from the chunks the account loads. Kept on disk, one folder per account and dimension. */
public interface WorldMap {
    enum Age { UNKNOWN, NEW, OLD, OLD_1_12 }
    /** Which chunks were seen, in squares of 32 by 32. */
    interface Seen {
        /**
         * A row for each z from z * 32 on. The lowest bit is the chunk at x * 32. Not to be changed.
         * @return null while it isn't known yet. It is looked up meanwhile, and nothing waits for that
         */
        int[] square(int x, int z);
    }
    /** @param months only land that was seen first within so many, or 0 for all of it */
    default Seen seen(String dimension, int months) {
        int[] nothing = new int[32];
        return (x, z) -> nothing;
    }
    Age age(String dimension, int chunkX, int chunkZ);
    /** A PNG around a place, with the route, plan and finds drawn in. Null if there is nothing to show. */
    byte[] picture(String dimension, int centerX, int centerZ, int blocksAcross, int pixels);
}
