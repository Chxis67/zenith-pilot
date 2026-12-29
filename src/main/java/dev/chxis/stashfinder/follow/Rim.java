package dev.chxis.stashfinder.follow;

/**
 * Finds chunks that look old only because of us. The server makes and saves chunks around the player that it never
 * sends. When they do arrive later, they come from its disk like the ones other players have loaded. They lie along the
 * edge of what we saw before, so an old chunk right next to a new one that we found clearly earlier isn't trusted,
 * unless the trail we saw there comes just as near: then it is where that trail leaves what we saw.
 */
public final class Rim {
    /** Chunks, and milliseconds. In simulated flights this finds about 98% of them. */
    static final int RADIUS = 3;
    static final long EARLIER = 5_000;

    @FunctionalInterface public interface Times {
        /** When a chunk of this kind was first seen, or Long.MAX_VALUE when it isn't one. */
        long found(int x, int z);
    }

    private Rim() { }

    /** @param found when the old looking chunk was first seen */
    public static boolean isOurs(int x, int z, long found, Times fresh) {
        for (int dz = -RADIUS; dz <= RADIUS; dz++) for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            if (fresh.found(x + dx, z + dz) < found - EARLIER) return true;
        }
        return false;
    }

    /** The same, but keeps a trail in one piece where it leaves what we saw. Much better at sharp corners. */
    public static boolean isOurs(int x, int z, long found, Times fresh, Times old) {
        int near = nearest(x, z, found, fresh);
        if (near == Integer.MAX_VALUE) return false;
        for (int dz = -RADIUS; dz <= RADIUS; dz++) for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            if (dx * dx + dz * dz > near) continue;
            long t = old.found(x + dx, z + dz);
            if (t < found - EARLIER && !isOurs(x + dx, z + dz, t, fresh)) return false;
        }
        return true;
    }

    /** Squared distance to the nearest new chunk that was seen clearly earlier. */
    private static int nearest(int x, int z, long found, Times fresh) {
        int min = Integer.MAX_VALUE;
        for (int dz = -RADIUS; dz <= RADIUS; dz++) for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            int d = dx * dx + dz * dz;
            if (d < min && fresh.found(x + dx, z + dz) < found - EARLIER) min = d;
        }
        return min;
    }
}
