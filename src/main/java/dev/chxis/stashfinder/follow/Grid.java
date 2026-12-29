package dev.chxis.stashfinder.follow;

import dev.chxis.stashfinder.core.Vec2;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Everything known about chunks near the player, in tiles of 32x32 so far away ones can be forgotten. */
final class Grid {
    /** Bits next to the cell kind (the low two bits). */
    static final int KIND = 3, VISITED = 4, BACK = 8, DEAD = 16;
    /** A chunk we generated ourselves reads as old when it is loaded again, so only a quick change is believed. */
    private static final long SETTLE_MS = 5000;
    /** Tiles further than this from the player are dropped. */
    private static final int KEEP_TILES = 8;
    private static final int MAX_FOLLOWED = 60_000;

    private static final class Tile {
        final byte[] cells = new byte[1024];
        final int[] since = new int[1024];
    }

    private final Map<Long, Tile> tiles = new HashMap<>();
    /** Squares of 4x4 chunks where we already followed the trail. Survives forgetting the tiles. */
    private final Set<Long> followed = new HashSet<>();
    private long lastKey = Long.MIN_VALUE;
    private Tile lastTile;

    private static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    private static int index(int x, int z) { return (z & 31) << 5 | x & 31; }

    private Tile tile(int x, int z, boolean create) {
        long k = key(x >> 5, z >> 5);
        if (k == lastKey && lastTile != null) return lastTile;
        Tile t = tiles.get(k);
        if (t == null && create) tiles.put(k, t = new Tile());
        if (t != null) { lastKey = k; lastTile = t; }
        return t;
    }

    int get(int x, int z) {
        Tile t = tile(x, z, false);
        return t == null ? 0 : t.cells[index(x, z)];
    }

    void flag(int x, int z, int bit) {
        Tile t = tile(x, z, false);
        if (t != null) t.cells[index(x, z)] |= (byte) bit;
    }

    void unflag(int x, int z, int bit) {
        Tile t = tile(x, z, false);
        if (t != null) t.cells[index(x, z)] &= (byte) ~bit;
    }

    /** Trail chunks in the square around a chunk. */
    int count(int x, int z, int radius, TrailBrain.Follow follow) {
        int n = 0;
        for (int dz = -radius; dz <= radius; dz++) for (int dx = -radius; dx <= radius; dx++) if (Planner.isTrail(get(x + dx, z + dz), follow)) n++;
        return n;
    }

    /** Every place where trail we never followed goes on into the unseen, and which is no part of an explored area. Slow, so only now and then. */
    List<int[]> loose(TrailBrain.Follow follow) {
        List<int[]> l = new ArrayList<>();
        for (var e : tiles.entrySet()) for (int i = 0; i < 1024; i++) {
            Tile t = e.getValue();
            int x = (int) (e.getKey() >> 32) << 5 | i & 31, z = e.getKey().intValue() << 5 | i >> 5;
            int own = t.cells[i];
            // Which way we once came from doesn't matter here: the other arm of a split lies on that side too.
            if ((own & (VISITED | DEAD)) != 0 || !Planner.isTrail(own, follow)) continue;
            boolean edge = false;
            for (int dz = -1; dz <= 1 && !edge; dz++) for (int dx = -1; dx <= 1; dx++) edge |= (get(x + dx, z + dz) & KIND) == 0;
            if (!edge) continue;
            int unseen = 0, fresh = 0;
            for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++) {
                int c = get(x + dx, z + dz);
                if ((c & KIND) == 0) unseen++;
                else if ((c & (VISITED | DEAD)) == 0 && Planner.isTrail(c, follow)) fresh++;
            }
            if (unseen >= 8 && fresh >= 12 && count(x, z, 6, follow) <= 95) l.add(new int[]{x, z});
        }
        return l;
    }

    /** The way the trail goes at an end: from its chunks around it to the end. */
    double[] outwards(int x, int z, TrailBrain.Follow follow) {
        double sx = 0, sz = 0;
        for (int dz = -6; dz <= 6; dz++) for (int dx = -6; dx <= 6; dx++) if (Planner.isTrail(get(x + dx, z + dz), follow)) { sx -= dx; sz -= dz; }
        double l = Math.hypot(sx, sz);
        return l < 1 ? new double[]{0, 1} : new double[]{sx / l, sz / l};
    }

    /** Trail we have not followed, with something unseen next to it. */
    boolean open(int x, int z, TrailBrain.Follow follow) {
        int c = get(x, z);
        if ((c & (VISITED | BACK | DEAD)) != 0 || !Planner.isTrail(c, follow)) return false;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if ((get(x + dx, z + dz) & KIND) == 0) return true;
        return false;
    }

    /** @return true if this told us something new */
    boolean set(int x, int z, Cell cell, long timeMs) {
        if (cell == null || cell == Cell.UNSEEN) return false;
        Tile t = tile(x, z, true);
        int i = index(x, z), was = t.cells[i] & KIND, kind = cell.ordinal();
        if (was == kind) return false;
        int now = (int) (timeMs / 100);
        if (was == 0) {
            t.since[i] = now;
            // It did arrive after all, so what we gave up on here counts again.
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) unflag(x + dx, z + dz, DEAD);
        }
        else if (was == Cell.NEW.ordinal() && (now - t.since[i]) * 100L > SETTLE_MS) return false;
        int bits = t.cells[i] & ~KIND;
        if (was == 0 && kind != Cell.NEW.ordinal() && wasFollowed(x, z)) bits |= VISITED;
        t.cells[i] = (byte) (bits | kind);
        return true;
    }

    void follow(int x, int z) { if (followed.size() < MAX_FOLLOWED) followed.add(key(x >> 2, z >> 2)); }

    /** A path from an earlier run: what lies along it counts as visited. */
    void follow(List<Vec2> path) {
        Vec2 last = null;
        for (Vec2 p : path) {
            int n = last == null || last.distance(p) > 400 ? 1 : (int) (last.distance(p) / 32) + 1;
            for (int i = 1; i <= n; i++) {
                double f = i / (double) n, x = last == null ? p.x() : last.x() + (p.x() - last.x()) * f, z = last == null ? p.z() : last.z() + (p.z() - last.z()) * f;
                follow((int) Math.floor(x / 16), (int) Math.floor(z / 16));
            }
            last = p;
        }
    }

    private boolean wasFollowed(int x, int z) {
        if (followed.isEmpty()) return false;
        for (int dz = -3; dz <= 3; dz += 3) for (int dx = -3; dx <= 3; dx += 3) if (followed.contains(key(x + dx >> 2, z + dz >> 2))) return true;
        return false;
    }

    /** Forgets what is far from the player, but keeps the surroundings of the saved branches. */
    void trim(int x, int z, List<TrailBrain.Branch> branches) {
        lastTile = null;
        Set<Long> keep = new HashSet<>();
        for (var b : branches) {
            int bx = (int) Math.floor(b.at().x() / 512), bz = (int) Math.floor(b.at().z() / 512);
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) keep.add(key(bx + dx, bz + dz));
        }
        tiles.keySet().removeIf(k -> Math.max(Math.abs((int) (k >> 32) - (x >> 5)), Math.abs(k.intValue() - (z >> 5))) > KEEP_TILES && !keep.contains(k));
    }

    int size() { return tiles.size(); }
}
