package dev.chxis.zenithpilot.core;

/** The map drawn from the chunks the account loads. Kept on disk, one folder per account and dimension. */
public interface WorldMap {
    enum Age { UNKNOWN, NEW, OLD, OLD_1_12 }
    Age age(String dimension, int chunkX, int chunkZ);
    /** A PNG around a place, with the route, plan and finds drawn in. Null if there is nothing to show. */
    byte[] picture(String dimension, int centerX, int centerZ, int blocksAcross, int pixels);
}
