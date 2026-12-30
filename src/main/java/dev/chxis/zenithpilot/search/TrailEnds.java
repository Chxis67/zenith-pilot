package dev.chxis.zenithpilot.search;

import java.util.Arrays;
import java.util.List;

/**
 * Finds where trails go out of what we have seen. The trail we flew along touches unseen land too, but beside it and not
 * ahead: seen from such a place it goes away to two sides. From a real end it only goes one way.
 */
final class TrailEnds {
    /** How far back a trail is followed. */
    static final int FAR = 256;
    /** Unseen chunks a trail may cross and still be the same one. A spiral or lanes with a wide gap leave about 90. */
    static final int GAP = 130;
    /** Wider than this isn't a trail. */
    static final int WIDEST = 13;
    private static final int LEAST_DEPTH = 9, RINGS = 6, FIT = 20, AROUND = 24;
    /** A place along a long edge isn't an end. */
    private static final int LONGEST_EDGE = 60;

    private final Land land;
    private final Width width;
    private final int[] steps = new int[Land.SIDE * Land.SIDE], queue = new int[Land.SIDE * Land.SIDE];
    private final boolean[] used = new boolean[Land.SIDE * Land.SIDE];
    /** Where each distance starts in the queue. */
    private final int[] rings = new int[FAR + 3];
    private final int[] ring = new int[LONGEST_EDGE * 4];
    private final Sight back = new Sight(), ahead = new Sight();
    private double ringX, ringZ, ringWide;

    TrailEnds(Land land, Width width) {
        this.land = land;
        this.width = width;
    }

    /** Those in the middle square. */
    void find(List<Spot> into) {
        Arrays.fill(used, false);
        for (int z = Land.SQUARE; z < 2 * Land.SQUARE; z++) for (int x = Land.SQUARE; x < 2 * Land.SQUARE; x++) {
            int at = z * Land.SIDE + x;
            if (used[at] || !land.open(at)) continue;
            int size = edge(at);
            if (size < 3 || size > LONGEST_EDGE) continue;
            Spot spot = look(size);
            if (spot != null) into.add(spot);
        }
    }

    /** Puts the open chunks that belong together with this one first in the queue. */
    private int edge(int first) {
        int size = 1;
        used[first] = true;
        queue[0] = first;
        for (int i = 0; i < size; i++) for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            int next = queue[i] + dz * Land.SIDE + dx;
            if (next < 0 || next >= used.length || used[next] || !land.open(next)) continue;
            used[next] = true;
            queue[size++] = next;
        }
        return size;
    }

    private Spot look(int size) {
        double x = 0, z = 0;
        for (int i = 0; i < size; i++) {
            x += queue[i] % Land.SIDE;
            z += queue[i] / Land.SIDE;
        }
        x /= size;
        z /= size;
        if (!Land.inMiddle(x, z)) return null;
        int depth = walk(size);
        try {
            return depth < LEAST_DEPTH ? null : judge(x, z, depth);
        } finally {
            for (int i = 0; i < rings[depth + 1]; i++) steps[queue[i]] = 0;
        }
    }

    /** Goes back over the old chunks from the edge, all at once. @return how far it got */
    private int walk(int size) {
        int end = size, depth = 0;
        for (int i = 0; i < size; i++) steps[queue[i]] = 1;
        rings[0] = 0;
        rings[1] = end;
        for (int i = 0; i < end; i++) {
            int at = queue[i], next = steps[at] + 1;
            if (next > FAR + 1 || !Land.inside(at)) continue;
            for (int n = 0; n < 9; n++) {
                int to = at + (n / 3 - 1) * Land.SIDE + n % 3 - 1;
                if (steps[to] != 0 || land.cells[to] < Land.OLD) continue;
                steps[to] = next;
                queue[end++] = to;
                if (next - 1 > depth) {
                    depth = next - 1;
                    rings[depth] = end - 1;
                }
                rings[depth + 1] = end;
            }
        }
        return depth;
    }

    private Spot judge(double x, double z, int depth) {
        int wide = 0;
        for (int i = 0; i < rings[Math.min(depth, 10) + 1]; i++) wide = Math.max(wide, width.at(queue[i]));
        if (wide < 3 || wide > WIDEST) return null;
        // The first rings around the edge say whether it goes one way only.
        int good = 0, last = 0;
        double toX = 0, toZ = 0;
        for (int d = wide + 1; d <= Math.min(depth, FIT); d++) {
            boolean one = one(d) && ringWide <= wide * 1.6 + 2 && Math.hypot(ringX - x, ringZ - z) > d * 0.7;
            if (!one && (good >= 2 || d > wide + RINGS)) break;
            good = one ? good + 1 : 0;
            if (!one) continue;
            last = d;
            toX = ringX;
            toZ = ringZ;
        }
        if (good < 2 || last == 0) return null;
        double length = Math.hypot(x - toX, z - toZ), dx = (x - toX) / length, dz = (z - toZ) / length;
        back.look(land, x, z, -dx, -dz, wide, FAR, GAP);
        if (back.reach > last) {
            dx = -back.dx;
            dz = -back.dz;
        }
        if (!clear(x, z, dx, dz)) return null;
        ahead.look(land, x + dx * 2, z + dz * 2, dx, dz, wide, FAR, GAP);
        if (ahead.reach > 3) return null; // we have seen it further on
        // The whole trail behind it, also around corners.
        double endX = 0, endZ = 0;
        int from = rings[depth], n = rings[depth + 1] - from, ancient = 0;
        for (int i = from; i < from + n; i++) {
            endX += queue[i] % Land.SIDE;
            endZ += queue[i] / Land.SIDE;
        }
        double way = Math.max(Math.abs(endX / n - x), Math.abs(endZ / n - z));
        int near = rings[Math.min(depth, 40) + 1];
        for (int i = 0; i < near; i++) if (land.cells[queue[i]] == Land.ANCIENT) ancient++;
        return new Spot(land.left + (int) Math.round(x), land.top + (int) Math.round(z), dx, dz, wide, back.reach, depth, Math.min(1, way / depth), ahead.missed, 0, Math.max(busy((int) x, (int) z), back.busy * 1.4), ancient * 2 > near);
    }

    /** Whether the chunks this far back are all in one place. Leaves where, and how wide it is. */
    private boolean one(int distance) {
        int from = rings[distance], to = rings[distance + 1];
        if (to - from < 2) return false;
        int minX = Integer.MAX_VALUE, maxX = -1, minZ = Integer.MAX_VALUE, maxZ = -1, done = 1, sign = distance + 1;
        ringX = ringZ = 0;
        // Turns the steps negative on the way, so nothing is counted twice.
        ring[0] = queue[from];
        steps[queue[from]] = -sign;
        for (int i = 0; i < done; i++) {
            int at = ring[i], cx = at % Land.SIDE, cz = at / Land.SIDE;
            minX = Math.min(minX, cx);
            maxX = Math.max(maxX, cx);
            minZ = Math.min(minZ, cz);
            maxZ = Math.max(maxZ, cz);
            ringX += cx;
            ringZ += cz;
            for (int n = 0; n < 9; n++) {
                int next = at + (n / 3 - 1) * Land.SIDE + n % 3 - 1;
                if (next < 0 || next >= steps.length || steps[next] != sign || done == ring.length) continue;
                steps[next] = -sign;
                ring[done++] = next;
            }
        }
        for (int i = 0; i < done; i++) steps[ring[i]] = sign;
        ringX /= done;
        ringZ /= done;
        ringWide = Math.hypot(maxX - minX + 1, maxZ - minZ + 1);
        return done * 10 >= (to - from) * 9;
    }

    private double busy(int x, int z) {
        int seen = 0, old = 0;
        for (int dz = -AROUND; dz <= AROUND; dz++) for (int dx = -AROUND; dx <= AROUND; dx++) {
            byte cell = land.at(x + dx, z + dz);
            if (cell != Land.UNSEEN) seen++;
            if (cell >= Land.OLD) old++;
        }
        return old / (double) seen;
    }

    /** Whether it looks out over unseen land, and not into a small hole. */
    private boolean clear(double x, double z, double dx, double dz) {
        int unseen = 0, all = 0;
        for (int s = 4; s <= 24; s += 2) for (int side = -1; side <= 1; side++) {
            double o = side * s * 0.4;
            all++;
            if (land.at((int) Math.round(x + dx * s - dz * o), (int) Math.round(z + dz * s + dx * o)) == Land.UNSEEN) unseen++;
        }
        return unseen * 10 >= all * 7;
    }
}
