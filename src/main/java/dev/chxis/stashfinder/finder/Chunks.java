package dev.chxis.stashfinder.finder;

/** Chunk positions packed in a long. */
final class Chunks {
    private Chunks() { }

    static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    static int x(long key) { return (int) (key >> 32); }
    static int z(long key) { return (int) key; }

    static int distance(long a, int x, int z) { return Math.max(Math.abs(x(a) - x), Math.abs(z(a) - z)); }
}
