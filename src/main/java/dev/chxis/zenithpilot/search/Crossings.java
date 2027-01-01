package dev.chxis.zenithpilot.search;

import java.util.Arrays;
import java.util.List;

/**
 * Finds where trails of old chunks run out of the land we have seen, mostly on both sides of a flight across them. The
 * direction comes from the edges between old and new land, since the outline of what we have seen has nothing to do with it.
 */
final class Crossings {
    private static final int LEAST_CHUNKS = 6;
    /** All of an old piece up to this size is one crossing. Of a bigger one, only the land around each way out is looked at. */
    private static final int SMALL = 48, NEAR = 20, MARGIN = 6;
    private static final int LONGEST_EDGE = 60;
    private static final int TURNS = 90;
    private static final double[] COS = new double[TURNS], SIN = new double[TURNS];
    static {
        for (int i = 0; i < TURNS; i++) {
            COS[i] = Math.cos(i * Math.PI / TURNS);
            SIN[i] = Math.sin(i * Math.PI / TURNS);
        }
    }

    private final Land land;
    private final int[] queue = new int[Land.SIDE * Land.SIDE];
    /** Which piece a chunk belongs to. */
    private final int[] piece = new int[Land.SIDE * Land.SIDE];
    private final boolean[] used = new boolean[Land.SIDE * Land.SIDE];
    private final int[] edge = new int[LONGEST_EDGE + 1];
    private static final int BINS = 2 * (SMALL + 2 * MARGIN) + 1;
    private final int[] bins = new int[BINS];
    private final int[] scores = new int[TURNS], from = new int[TURNS], to = new int[TURNS], ways = new int[TURNS];
    /** The chunks looked at now: first the old ones, then the new ones around them. */
    private int[] cells = new int[4096];
    private int old, all;

    Crossings(Land land) { this.land = land; }

    /** Those in the middle square. */
    void find(List<Crossing> into) {
        Arrays.fill(piece, 0);
        Arrays.fill(used, false);
        int pieces = 0;
        for (int z = Land.SQUARE - SMALL; z < 2 * Land.SQUARE + SMALL; z++) for (int x = Land.SQUARE - SMALL; x < 2 * Land.SQUARE + SMALL; x++) {
            int at = z * Land.SIDE + x;
            if (piece[at] != 0 || land.cells[at] != Land.OLD) continue;
            look(at, ++pieces, into);
        }
    }

    private void look(int first, int number, List<Crossing> into) {
        int size = 1, minX = Land.SIDE, maxX = 0, minZ = Land.SIDE, maxZ = 0;
        queue[0] = first;
        piece[first] = number;
        for (int i = 0; i < size; i++) {
            int cx = queue[i] % Land.SIDE, cz = queue[i] / Land.SIDE;
            minX = Math.min(minX, cx);
            maxX = Math.max(maxX, cx);
            minZ = Math.min(minZ, cz);
            maxZ = Math.max(maxZ, cz);
            for (int z = Math.max(0, cz - 2); z <= Math.min(Land.SIDE - 1, cz + 2); z++) for (int x = Math.max(0, cx - 2); x <= Math.min(Land.SIDE - 1, cx + 2); x++) {
                int next = z * Land.SIDE + x;
                if (piece[next] != 0 || land.cells[next] != Land.OLD) continue;
                piece[next] = number;
                queue[size++] = next;
            }
        }
        if (size < LEAST_CHUNKS) return;
        if (Math.max(maxX - minX, maxZ - minZ) < SMALL) {
            gather(number, (minX + maxX) / 2, (minZ + maxZ) / 2, SMALL / 2 + MARGIN, minX, maxX, minZ, maxZ);
            add(fit(Double.NaN, Double.NaN), into);
            return;
        }
        for (int i = 0; i < size; i++) {
            int at = queue[i], x = at % Land.SIDE, z = at / Land.SIDE;
            if (used[at] || !Land.inMiddle(x, z) || !land.open(at)) continue;
            int n = edge(at, number);
            if (n < 2 || n > LONGEST_EDGE) continue;
            double ex = 0, ez = 0;
            for (int j = 0; j < n; j++) {
                ex += edge[j] % Land.SIDE;
                ez += edge[j] / Land.SIDE;
            }
            ex /= n;
            ez /= n;
            gather(number, (int) ex, (int) ez, NEAR, 0, Land.SIDE, 0, Land.SIDE);
            Crossing one = fit(ex, ez);
            // One way out only, or else it's a flight along the trail that has lost sight of its side.
            if (one != null && one.open(0) != one.open(1)) add(one, into);
        }
    }

    private void add(Crossing one, List<Crossing> into) {
        if (one != null && Land.inMiddle(one.x(), one.z())) into.add(new Crossing(land.left + one.x(), land.top + one.z(), one.dx(), one.dz(), one.slack(), one.wide(), one.ahead(), one.back()));
    }

    /** The open chunks that belong together with this one. */
    private int edge(int first, int number) {
        int n = 1;
        used[first] = true;
        edge[0] = first;
        for (int i = 0; i < n; i++) for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            int next = edge[i] + dz * Land.SIDE + dx;
            if (next < 0 || next >= used.length || used[next] || piece[next] != number || !land.open(next)) continue;
            used[next] = true;
            if (n < edge.length) edge[n++] = next;
        }
        return n;
    }

    private void gather(int number, int cx, int cz, int far, int minX, int maxX, int minZ, int maxZ) {
        old = all = 0;
        for (int round = 0; round < 2; round++) {
            for (int z = Math.max(Math.max(0, cz - far), minZ - MARGIN); z <= Math.min(Math.min(Land.SIDE - 1, cz + far), maxZ + MARGIN); z++) {
                for (int x = Math.max(Math.max(0, cx - far), minX - MARGIN); x <= Math.min(Math.min(Land.SIDE - 1, cx + far), maxX + MARGIN); x++) {
                    int at = z * Land.SIDE + x;
                    if (round == 0 ? piece[at] != number : land.cells[at] != Land.NEW && land.cells[at] != Land.ANCIENT) continue;
                    if (all == cells.length) cells = Arrays.copyOf(cells, all * 2);
                    cells[all++] = at;
                }
            }
            if (round == 0) old = all;
        }
    }

    /** Lays a straight band over the old chunks, so that it covers as many of them and as few new ones as can be. Unseen land counts for nothing. */
    private Crossing fit(double nearX, double nearZ) {
        double mx = 0, mz = 0;
        for (int i = 0; i < old; i++) {
            mx += cells[i] % Land.SIDE;
            mz += cells[i] / Land.SIDE;
        }
        mx /= old;
        mz /= old;
        int best = 0;
        for (int turn = 0; turn < TURNS; turn++) best = Math.max(best, band(turn, mx, mz));
        if (best < old * 1.2) return null; // a bend, a crossroads or a place where someone stayed
        // Every direction that fits nearly as well could be the right one, and one that leads out on both sides is.
        int least = best - Math.max(4, old / 6), sides = 0;
        double sumX = 0, sumZ = 0;
        for (int turn = 0; turn < TURNS; turn++) {
            ways[turn] = -1;
            if (scores[turn] < least) continue;
            int open = ways[turn] = (Double.isNaN(way(turn, 1, mx, mz)) ? 0 : 1) + (Double.isNaN(way(turn, -1, mx, mz)) ? 0 : 1);
            if (open < sides) continue;
            if (open > sides) sumX = sumZ = 0;
            sides = open;
            sumX += COS[turn * 2 % TURNS] * (turn * 2 < TURNS ? 1 : -1) * weight(turn, best);
            sumZ += SIN[turn * 2 % TURNS] * (turn * 2 < TURNS ? 1 : -1) * weight(turn, best);
        }
        if (sides == 0) return null;
        double middle = Math.atan2(sumZ, sumX) / 2;
        int turn = Math.floorMod((int) Math.round(middle * TURNS / Math.PI), TURNS);
        double slack = 0;
        for (int i = 0; i < TURNS; i++) {
            if (ways[i] != sides) continue;
            int apart = Math.abs(i - turn);
            slack = Math.max(slack, Math.min(apart, TURNS - apart) * Math.PI / TURNS);
        }
        slack += Math.PI / TURNS / 2;
        int wide = to[turn] - from[turn] + 1;
        if (wide > TrailEnds.WIDEST) return null;
        double off = (from[turn] + to[turn]) / 2.0, dx = COS[turn], dz = SIN[turn];
        double x = mx - dz * off, z = mz + dx * off;
        return new Crossing(x, z, dx, dz, slack, wide, way(turn, 1, mx, mz), way(turn, -1, mx, mz));
    }

    private double weight(int turn, int best) { return 1 / (1.0 + best - scores[turn]); }

    /** How many more old than new chunks the best band in this direction has. */
    private int band(int turn, double mx, double mz) {
        Arrays.fill(bins, 0);
        double dx = COS[turn], dz = SIN[turn];
        for (int i = 0; i < all; i++) {
            int bin = (int) Math.round((cells[i] / Land.SIDE - mz) * dx - (cells[i] % Land.SIDE - mx) * dz) + BINS / 2;
            if (bin >= 0 && bin < BINS) bins[bin] += i < old ? 2 : -1;
        }
        int best = 0, sum = 0, start = 0;
        for (int i = 0; i < BINS; i++) {
            if (sum <= 0) {
                sum = 0;
                start = i;
            }
            sum += bins[i];
            if (sum <= best) continue;
            best = sum;
            from[turn] = start - BINS / 2;
            to[turn] = i - BINS / 2;
        }
        return scores[turn] = best;
    }

    /** How far the band goes this way until it leaves what we have seen, or NaN when it ends before. */
    private double way(int turn, int sign, double mx, double mz) {
        double dx = COS[turn] * sign, dz = SIN[turn] * sign, sum = 0;
        int n = 0;
        for (int i = 0; i < old; i++) {
            int x = cells[i] % Land.SIDE, z = cells[i] / Land.SIDE;
            int bin = (int) Math.round((z - mz) * COS[turn] - (x - mx) * SIN[turn]);
            if (bin < from[turn] || bin > to[turn]) continue;
            if (land.at((int) Math.round(x + dx * 1.5), (int) Math.round(z + dz * 1.5)) != Land.UNSEEN) continue;
            if (land.at((int) Math.round(x + dx * 4), (int) Math.round(z + dz * 4)) != Land.UNSEEN) continue;
            sum += (x - mx) * dx + (z - mz) * dz;
            n++;
        }
        return n < 2 ? Double.NaN : Math.max(0, sum / n);
    }
}
