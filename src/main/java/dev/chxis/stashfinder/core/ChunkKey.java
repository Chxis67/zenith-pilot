package dev.chxis.stashfinder.core;

/** A chunk's place in one number, packed like the game and XaeroPlus do it. */
public final class ChunkKey {
    private ChunkKey() { }

    public static long of(int x, int z) { return x & 0xffffffffL | (z & 0xffffffffL) << 32; }
    public static int x(long key) { return (int) key; }
    public static int z(long key) { return (int) (key >>> 32); }
}
