package dev.chxis.stashfinder.follow;

import java.util.Arrays;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;

/**
 * Finds where another player logged in or stood still: that leaves a square of old chunks, wider than a trail and with sides
 * along the axes. Flying past we often see only a part, so it looks for the square whose sides fit best to what is known.
 */
final class Stops {
    /** Chunks to each side that are looked at. */
    static final int R = 32, N = 2 * R + 1;
    /** Chunks across. Most are 21, which is also the guess when only a corner is in sight. */
    static final int LEAST = 9, MOST = 27, USUAL = 21;

    /**
     * In chunks: the first one, and how many across.
     * @param sure   its size is known, not guessed from a corner
     * @param closed all of its outside has been received, and nothing but our own trail goes on there
     * @param mouth  where a trail that isn't ours leaves it, as x, z and direction, or null
     */
    record Square(int x, int z, int size, boolean sure, boolean closed, double[] mouth) {
        double midX() { return x + size / 2.0; }
        double midZ() { return z + size / 2.0; }
        /** Is this place in it, or at most some chunks outside? */
        boolean holds(double px, double pz, double margin) { return px >= x - margin && pz >= z - margin && px <= x + size + margin && pz <= z + size + margin; }
        /** Does it cover much of the other one? Then it is the same one, of which we now know more or less. */
        boolean same(Square o) {
            int w = Math.min(x + size, o.x + o.size) - Math.max(x, o.x), h = Math.min(z + size, o.z + o.size) - Math.max(z, o.z);
            return w > 0 && h > 0 && w * h * 4 > Math.min(size * size, o.size * o.size);
        }
    }

    /** 0 unseen, 1 new, 2 old, 3 old and part of the trail we followed. */
    private final byte[] kind = new byte[N * N];
    /** Sums of new and of old chunks, and along rows and columns of clean sides: old inside, new outside. */
    private final int[] fresh = new int[(N + 1) * (N + 1)], old = new int[(N + 1) * (N + 1)], other = new int[(N + 1) * (N + 1)];
    private final short[][] side = new short[4][(N + 1) * (N + 1)];
    private int ox, oz;
    /** Share of the chunks along its outside that may be old. More, and it is part of something bigger. */
    private static final double RING = .45;

    /**
     * The best square around a place, or null.
     * @param cells  the kind of a chunk, as above
     * @param least  smallest size that is no ordinary trail
     * @param at     chunks it must hold with this margin, or a negative one for anywhere
     * @param loose  a small part of it will do
     */
    Square find(int cx, int cz, IntBinaryOperator cells, int least, double atX, double atZ, double margin, boolean loose, Predicate<Square> known) {
        ox = cx - R;
        oz = cz - R;
        for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) kind[z * N + x] = (byte) cells.applyAsInt(ox + x, oz + z);
        sums();
        Square best = null;
        double max = 0;
        int ties = 0, tx = 0, tz = 0;
        for (int s = Math.max(LEAST, least); s <= MOST; s++) for (int z = 1; z + s < N; z++) for (int x = 1; x + s < N; x++) {
            if (margin >= 0 && (atX < ox + x - margin || atZ < oz + z - margin || atX > ox + x + s + margin || atZ > oz + z + s + margin)) continue;
            int news = box(fresh, x, z, s, s);
            if (news > s * s / (loose ? 12 : 25)) continue;
            int w = run(0, x, z, s), e = run(1, x + s - 1, z, s), n = run(2, z, x, s), o = run(3, z + s - 1, x, s);
            if (w + e + n + o < (loose ? 7 : 10)) continue;
            int out = box(old, x - 1, z - 1, s + 2, s + 2) - box(old, x, z, s, s);
            double v = fit(w, e, n, o, s, loose ? 3 : 5) - (loose ? .7 : 2) * news - (loose ? 0 : .3 * (box(other, x - 1, z - 1, s + 2, s + 2) - box(other, x, z, s, s)));
            if (!loose && out > RING * (out + box(fresh, x - 1, z - 1, s + 2, s + 2) - news)) continue;
            if (v < max || v == 0 || v == max && s != best.size) continue;
            int olds = box(old, x, z, s, s);
            // Most of it must be something else than our own trail and what joins it.
            if (loose ? olds < 18 || news * 8 > olds || 2 * box(other, x, z, s, s) < olds : olds < Math.min(30, s * s * .6)) continue;
            Square q = look(x, z, s, w, e, n, o, 1.6 * least);
            if (q == null || known.test(q)) continue;
            if (v > max) { ties = tx = tz = 0; max = v; best = q; }
            ties++;
            tx += x;
            tz += z;
        }
        if (best == null) return null;
        // It can slide along two opposite sides when we saw neither of the others: the middle is the best guess.
        int x = Math.round(tx / (float) ties), z = Math.round(tz / (float) ties), s = best.size;
        if (!best.sure && s < USUAL) {
            // Only a corner of it. Most of them are as big as the server's view, so grow it from there if nothing speaks against that.
            int gx = run(0, x, z, s) >= run(1, x + s - 1, z, s) ? x : x + s - USUAL, gz = run(2, z, x, s) >= run(3, z + s - 1, x, s) ? z : z + s - USUAL;
            boolean fits = gx > 0 && gz > 0 && gx + USUAL < N && gz + USUAL < N;
            if (!fits && margin < 0) return null; // we get closer to it
            if (fits && box(fresh, gx, gz, USUAL, USUAL) <= USUAL * USUAL / 12) { x = gx; z = gz; s = USUAL; }
        }
        if (x == best.x - ox && z == best.z - oz && s == best.size) return best;
        Square q = look(x, z, s, run(0, x, z, s), run(1, x + s - 1, z, s), run(2, z, x, s), run(3, z + s - 1, x, s), 1.6 * least);
        return q == null || known.test(q) ? best : q;
    }

    /** How sure the sides are, or 0. */
    private static double fit(int w, int e, int n, int o, int s, int corner) {
        int sides = (w >= 3 ? 1 : 0) + (e >= 3 ? 1 : 0) + (n >= 3 ? 1 : 0) + (o >= 3 ? 1 : 0), sum = w + e + n + o;
        if (sides >= 3) return sum + 20 - Math.abs(s - USUAL) * .3;
        if (sides < 2) return 0;
        // Two opposite sides give the size. Two that meet give only the corner, so they must be longer.
        if (Math.min(w, e) >= 3 || Math.min(n, o) >= 3) return Math.max(Math.min(w, e), Math.min(n, o)) >= 5 ? sum + 4 - Math.abs(s - USUAL) * .3 : 0;
        return Math.min(Math.max(w, e), Math.max(n, o)) >= corner ? sum - Math.abs(s - USUAL) * .5 : 0;
    }

    /** Looks at the outside: an explored area goes on there, and a trail may leave. */
    private Square look(int x, int z, int s, int w, int e, int n, int o, double wide) {
        int seen = 0, more = 0, all = 0, row = 0;
        boolean leaves = false;
        for (int d = 1; d <= 3; d++) for (int i = 0; i < 4 * s; i++) {
            int c = around(x, z, s, i, d);
            if (d == 2) { row = c == 2 ? row + 1 : 0; leaves |= row >= 2; continue; }
            all++;
            if (c == 0) continue;
            seen++;
            if (c == 2) more++;
        }
        if (more > .42 * seen) return null;
        boolean opposite = Math.min(w, e) >= 3 || Math.min(n, o) >= 3;
        return new Square(ox + x, oz + z, s, opposite, !leaves && seen >= .93 * all, mouth(x, z, s, wide));
    }

    /** The widest place where old chunks we didn't follow go on for some chunks outside. */
    private double[] mouth(int x, int z, int s, double wide) {
        int longest = 0, end = 0, run = 0;
        for (int i = 0; i < 8 * s; i++) {
            if (around(x, z, s, i % (4 * s), 2) == 2) run++;
            else {
                // Longer than a trail is wide is the rest of the square, when its size was a guess.
                if (run > longest && run <= wide) { longest = run; end = i - 1; }
                run = 0;
            }
        }
        if (longest < 2) return null;
        int[] a = place(x, z, s, (end - longest / 2) % (4 * s), 2);
        // On from there: old chunks further out, close by.
        double sx = 0, sz = 0;
        int far = 0, unseen = 0;
        for (int i = 0; i < 4 * s; i++) for (int d = 5; d <= 7; d++) {
            int[] b = place(x, z, s, i, d);
            if (Math.hypot(b[0] - a[0], b[1] - a[1]) > 9) continue;
            int c = cell(b[0], b[1]);
            if (c == 0) unseen++;
            if (c == 2) { far++; sx += b[0] - a[0]; sz += b[1] - a[1]; }
        }
        if (far < 4 && unseen < 12) return null;
        if (far < 4) { sx = a[0] + .5 - x - s / 2.0; sz = a[1] + .5 - z - s / 2.0; }
        return new double[]{ox + a[0] + .5, oz + a[1] + .5, sx, sz};
    }

    /** The cell some chunks outside a side; i goes round the square. */
    private int around(int x, int z, int s, int i, int d) {
        int[] p = place(x, z, s, i, d);
        return cell(p[0], p[1]);
    }

    private static int[] place(int x, int z, int s, int i, int d) {
        int k = i % s;
        return switch (i / s) {
            case 0 -> new int[]{x + k, z - d};
            case 1 -> new int[]{x + s - 1 + d, z + k};
            case 2 -> new int[]{x + s - 1 - k, z + s - 1 + d};
            default -> new int[]{x - d, z + s - 1 - k};
        };
    }

    private int cell(int x, int z) { return x < 0 || z < 0 || x >= N || z >= N ? 0 : kind[z * N + x]; }

    private void sums() {
        int m = N + 1;
        for (short[] a : side) Arrays.fill(a, (short) 0);
        for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) {
            int i = (z + 1) * m + x + 1, k = kind[z * N + x];
            fresh[i] = fresh[i - 1] + fresh[i - m] - fresh[i - m - 1] + (k == 1 ? 1 : 0);
            old[i] = old[i - 1] + old[i - m] - old[i - m - 1] + (k > 1 ? 1 : 0);
            other[i] = other[i - 1] + other[i - m] - other[i - m - 1] + (k == 2 ? 1 : 0);
            // Row by row: the line across, then how far along it.
            for (int d = 0; d < 4; d++) {
                int line = d < 2 ? x : z, along = d < 2 ? z : x;
                boolean clean = k > 1 && cell(x + (d == 0 ? -1 : d == 1 ? 1 : 0), z + (d == 2 ? -1 : d == 3 ? 1 : 0)) == 1;
                side[d][line * m + along + 1] = (short) (clean ? 1 : 0);
            }
        }
        for (short[] a : side) for (int l = 0; l < N; l++) for (int i = 1; i <= N; i++) a[l * m + i] += a[l * m + i - 1];
    }

    private static int box(int[] sum, int x, int z, int w, int h) {
        int m = N + 1;
        return sum[(z + h) * m + x + w] - sum[z * m + x + w] - sum[(z + h) * m + x] + sum[z * m + x];
    }

    /** Clean chunks along a side. */
    private int run(int d, int line, int from, int s) { return side[d][line * (N + 1) + from + s] - side[d][line * (N + 1) + from]; }
}
