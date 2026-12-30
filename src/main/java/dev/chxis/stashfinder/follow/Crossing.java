package dev.chxis.stashfinder.follow;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * Looks back at a place where another trail crosses ours, and tells which way ours goes on.
 *
 * <p>Whoever flies mostly flies straight, and turning is rare. So it tries every way ours may go on, together with every
 * straight trail passing through or every two of them, and takes what fits the chunks best. Two trails that both turn at
 * the same place are not even considered.
 */
final class Crossing {
    /** Chunks looked at to each side, that many in a row, and longs for all their bits. */
    private final int R, N, WORDS;
    private static final int WAYS = 48, LINES = 24, CLEAR = 8;
    /** Rough fits to look at more closely, and chunks that they may be worse than the best of them. */
    private static final int TRIES = 3, ROUGH = 20;
    /** Other trails at one place, at most. */
    private static final int MANY = 4;
    /** Chunks that the other trail may be wider than ours. */
    private static final double[] WIDER = {-2, 0, 2.5};
    /** Chunks that may fit worse before we believe that we went wrong: turning back for nothing costs more than a missed one. */
    private static final int CLEARLY = 8;
    /** The same when we have seen all of it. */
    private static final int AROUND = 6;
    /** Share of the chunks that may be off in an explanation worth anything. */
    private static final double POOR = .08;
    /** The same for one that is good enough to turn back for. */
    private static final double GOOD = .065;
    /** Chunks that a sharp turn must fit better than going straight on. */
    private static final double TURN = 8;
    /** Radians between where we came from and where we went, for going straight on. */
    private static final double STRAIGHT = Math.toRadians(170);
    /** Radians. Closer to the way we went than this is the same way. */
    private static final double SAME = Math.toRadians(24);

    /** @param x and z where ours goes on, in chunks
     *  @param angle direction there, in radians from +x towards +z */
    record Way(double x, double z, double angle) { }

    /** @param way  the right way when we took a wrong one, or null
     *  @param sure nothing more to see here would change that */
    record Look(Way way, boolean sure) { }

    private final double width, went;
    private final boolean around;
    /** The place, and the first chunk that is looked at. */
    private final double x, z;
    private final int ox, oz;
    /** The chunks seen, the old ones, and those too old or too young for our trail. */
    private final long[][] m;
    /** All straight trails through here, and the few of them that may really be one. */
    private final List<Other> others = new ArrayList<>();
    private List<Other> clear;
    private int[] alone;
    /** The best explanation for each direction, and chunks that are off for the way we went and for any other. */
    private final Fit[] ways = new Fit[WAYS], turned = {null, null};
    private final int[] best = {Integer.MAX_VALUE, Integer.MAX_VALUE};
    /** What is left to do, in pieces, because all of it at once would hold up the game. */
    private final Deque<Runnable> todo = new ArrayDeque<>();
    /** The directions we may have come from. */
    private final List<Double> came = new ArrayList<>();

    /**
     * @param x      and z a place at the crossing, in chunks
     * @param lines  what we may have come in on: a place on it as x and z, and the direction back to where we came from
     * @param went   direction we went on in
     * @param width  of our trail
     * @param young  our trail has no chunks from before 1.17, or 1 for only such ones, or -1 when it is mixed
     * @param around we have flown around it and seen all of it
     * @param cells  0 unseen, 1 new, 2 old, 3 from before 1.17
     */
    Crossing(double x, double z, double[][] lines, double went, double width, int young, boolean around, IntBinaryOperator cells) {
        R = around ? 21 : 12;
        N = 2 * R + 1;
        WORDS = (N * N + 63) / 64;
        this.x = x;
        this.z = z;
        this.went = went;
        this.width = width;
        this.around = around;
        ox = (int) Math.floor(x) - R;
        oz = (int) Math.floor(z) - R;
        long[] seen = new long[WORDS], old = new long[WORDS], foreign = new long[WORDS];
        for (int i = 0; i < N * N; i++) {
            int dx = i % N - R, dz = i / N - R;
            if (dx * dx + dz * dz > R * R) continue;
            int c = cells.applyAsInt(ox + i % N, oz + i / N);
            if (c == 0) continue;
            seen[i >> 6] |= 1L << i;
            if (c >= 2) old[i >> 6] |= 1L << i;
            if (young == 0 && c == 3 || young == 1 && c == 2) foreign[i >> 6] |= 1L << i;
        }
        m = new long[][]{seen, old, foreign};
        for (int l = 0; l < LINES; l++) {
            double angle = Math.PI * l / LINES;
            todo.add(() -> { for (int o = 2 - R; o <= R - 2; o += 2) for (double w : WIDER) others.add(other(List.of(new double[]{angle, o, width + w}))); });
        }
        todo.add(() -> clear = clear(others));
        todo.add(() -> {
            for (int i = 0; i < clear.size(); i++) for (int j = 0; j < i; j++) others.add(other(List.of(clear.get(i).lines.get(0), clear.get(j).lines.get(0))));
        });
        todo.add(() -> alone = alone(others));
        int off = R / 2;
        for (double[] line : lines) came.add(line[2]);
        for (double[] line : lines) for (int cz = -off; cz <= off; cz += 2) for (int cx = -off; cx <= off; cx += 2) {
            // We came along our trail, so the place where it turns lies on the line we came on.
            double back = line[2], lx = cx - line[0] + x, lz = cz - line[1] + z;
            if (Math.abs(lx * Math.sin(back) - lz * Math.cos(back)) > 2.5) continue;
            int atX = cx, atZ = cz;
            todo.add(() -> rough(atX, atZ, back));
        }
        // The best ones, once more in small steps, so that all are as good as they can be. In steps this large the right
        // one doesn't always come first.
        for (int n = 0; n < 2 * TRIES; n++) {
            int same = n % 2;
            todo.add(() -> closer(same));
        }
    }

    /** Does the next piece of the work.
     *  @return whether there is more to do */
    boolean step() {
        if (!todo.isEmpty()) todo.poll().run();
        return !todo.isEmpty();
    }

    /** Every way out, if ours turns here. */
    private void rough(int cx, int cz, double back) {
        long[] in = strip(cx, cz, back, width, false);
        for (int i = 0; i < WAYS; i++) {
            double a = 2 * Math.PI * i / WAYS;
            if (between(a, back) < Math.toRadians(25)) continue;
            int same = between(a, went) < SAME ? 0 : 1;
            Fit f = fit(cx, cz, a, back, in, others, alone, ways[i] != null ? ways[i].off : best[same] == Integer.MAX_VALUE ? best[same] : best[same] + ROUGH);
            if (f == null) continue;
            ways[i] = f;
            best[same] = Math.min(best[same], f.off);
        }
    }

    private void closer(int same) {
        Fit from = null;
        for (Fit f : ways) if (f != null && (between(f.angle, went) < SAME ? 0 : 1) == same && f.off <= best[same] + ROUGH && (from == null || f.off < from.off)) from = f;
        if (from == null) return;
        for (int i = 0; i < WAYS; i++) if (ways[i] != null && between(ways[i].angle, from.angle) < Math.toRadians(20)) ways[i] = null;
        Fit rough = from;
        // Before the other tries, so in the opposite order.
        todo.addFirst(() -> {
            Fit once = refine(rough, same, 5);
            todo.addFirst(() -> {
                Fit f = more(refine(once, same, 2.5));
                if (turned[same] == null || f.off < turned[same].off) turned[same] = f;
            });
        });
    }

    /** What came out of it, when there is nothing more to do. */
    Look look() {
        Fit way = turned[1], on = turned[0];
        int known = 0;
        for (long bits : m[0]) known += Long.bitCount(bits);
        // Neither fits, so it isn't two trails crossing but something else, such as an explored area.
        if (Math.min(way == null ? Integer.MAX_VALUE : way.off, on == null ? Integer.MAX_VALUE : on.off) > known * POOR) return new Look(null, true);
        if (way == null || on == null) return new Look(null, around);
        // The other trail has to come in from somewhere else than ours. If not, ours only splits, and that has no wrong way.
        boolean splits = way.other.lines.stream().anyMatch(l -> along(l, way.came));
        int better = splits ? 0 : on.off - way.off, clearly = around ? AROUND : CLEARLY;
        // Turning back needs an explanation that leaves little open.
        if (around && Math.min(way.off, on.off) > known * GOOD) return new Look(null, true);
        // We may have gone on between two trails. Then the better half of what we call the way we went counts.
        if (around && better < clearly && between(on.angle, went) > Math.toRadians(15)) return new Look(place(on), true);
        // From further around we see more, but going straight on needs less to be believed.
        if (better < clearly) return new Look(null, around || splits || better <= (Math.min(between(on.angle, on.came), between(went, on.came)) > STRAIGHT ? -1 : -clearly));
        return new Look(place(way), true);
    }

    /** The same explanation in small steps of some degrees, still going out the way we went, or not. */
    private Fit refine(Fit from, int same, double degrees) {
        Fit best = from;
        double step = Math.toRadians(degrees);
        List<Other> near = new ArrayList<>();
        for (int l = -2; l <= 2; l++) for (int o = -2; o <= 2; o++) for (int w = -1; w <= 1; w++) for (int i = 0; i < from.other.lines.size(); i++) {
            List<double[]> lines = new ArrayList<>(from.other.lines);
            double[] a = lines.get(i);
            lines.set(i, new double[]{a[0] + l * step, a[1] + o * .7, Math.max(3, a[2] + w)});
            near.add(other(lines));
        }
        int[] nearAlone = alone(near);
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) for (int dc = -1; dc <= 1; dc++) {
            double c = from.came + dc * step;
            long[] in = strip(from.x + dx * .8, from.z + dz * .8, c, width, false);
            for (int da = -2; da <= 2; da++) {
                double a = from.angle + da * step;
                if ((between(a, went) < SAME) != (same == 0) || between(a, c) < Math.toRadians(25)) continue;
                Fit f = fit(from.x + dx * .8, from.z + dz * .8, a, c, in, near, nearAlone, best.off);
                if (f != null) best = f;
            }
        }
        return best;
    }

    private static boolean along(double[] line, double angle) { return Math.abs(Math.IEEEremainder(line[0] - angle, Math.PI)) < Math.toRadians(11); }

    /** Where it leaves the crossing: some way from the middle, wherever it turned, and beside the other trail instead of on it. */
    private Way place(Fit f) {
        double x = f.x, z = f.z;
        while (Math.hypot(x, z) < 11 || Math.hypot(x, z) < R && f.other.on(x, z)) { x += Math.cos(f.angle) * .5; z += Math.sin(f.angle) * .5; }
        return new Way(ox + R + x + .5, oz + R + z + .5, f.angle);
    }

    /** Other trails, each as direction, offset and width, and the chunks of all of them.
     *  @param cost chunks that every one after the first must explain to be worth it */
    private record Other(List<double[]> lines, long[] cells, int cost) {
        /** On one of them, or right beside it? */
        boolean on(double x, double z) { return lines.stream().anyMatch(l -> Math.abs(x * Math.sin(l[0]) - z * Math.cos(l[0]) + l[1]) < l[2] / 2 + 2); }
    }

    private Other other(List<double[]> lines) {
        long[] cells = new long[WORDS];
        for (double[] l : lines) {
            long[] one = line(l[0], l[1], l[2]);
            for (int j = 0; j < WORDS; j++) cells[j] |= one[j];
        }
        return new Other(lines, cells, (int) TURN * (lines.size() - 1));
    }

    /** The same way of ours with still more trails across, as long as they explain something. */
    private Fit more(Fit fit) {
        for (int n = fit.other.lines.size(); n < MANY; n++) {
            List<Other> l = new ArrayList<>();
            for (Other o : clear) {
                List<double[]> lines = new ArrayList<>(fit.other.lines);
                lines.add(o.lines.get(0));
                l.add(other(lines));
            }
            int[] alone = alone(l);
            Fit better = fit(fit.x, fit.z, fit.angle, fit.came, strip(fit.x, fit.z, fit.came, width, false), l, alone, fit.off);
            if (better == null) break;
            fit = better;
        }
        return fit;
    }

    /** The few with old chunks nearly everywhere along them, each in another place or direction. */
    private List<Other> clear(List<Other> from) {
        record Good(Other other, int covers) { }
        List<Good> good = new ArrayList<>();
        for (Other o : from) {
            int covers = 0, wrong = 0;
            for (int j = 0; j < WORDS; j++) { covers += Long.bitCount(o.cells[j] & m[1][j]); wrong += Long.bitCount(o.cells[j] & ~m[1][j] & m[0][j]); }
            // One along the way we came in would only say that ours splits here.
            boolean ours = came.stream().anyMatch(a -> along(o.lines.get(0), a));
            if (wrong * 8 < covers && !ours) good.add(new Good(o, covers - 4 * wrong));
        }
        good.sort(Comparator.comparingInt(g -> -g.covers));
        List<Other> out = new ArrayList<>();
        for (Good g : good) {
            double[] a = g.other.lines.get(0);
            if (out.size() < CLEAR && out.stream().map(o -> o.lines.get(0)).noneMatch(l -> Math.abs(Math.IEEEremainder(l[0] - a[0], Math.PI)) < Math.toRadians(16)
                    && Math.abs(l[1] * Math.cos(l[0] - a[0]) - a[1]) < 4)) out.add(g.other);
        }
        return out;
    }

    /** One explanation: how many chunks are off, where ours turns and which way, and the others. */
    private record Fit(int off, double x, double z, double angle, double came, Other other) { }

    /** Or null when none is better than the limit. */
    private Fit fit(double x, double z, double angle, double came, long[] in, List<Other> others, int[] alone, int limit) {
        long[] ours = strip(x, z, angle, width, false);
        int turn = (int) Math.round(TURN * Math.min(1, (Math.PI - between(angle, came)) / Math.toRadians(60))), least = limit, which = -1, sure = turn, covers = 0;
        // What no other trail can make up for: ours would lie on new chunks.
        for (int j = 0; j < WORDS; j++) {
            ours[j] |= in[j];
            sure += Long.bitCount(ours[j] & ~m[1][j] & m[0][j]);
            covers += Long.bitCount(ours[j] & m[1][j]);
        }
        if (sure < least) for (int l = 0; l < alone.length; l++) {
            // Ours can't make it better than by all the old chunks that it covers.
            if (turn + alone[l] - covers >= least) break;
            Other o = others.get(l);
            int off = turn + o.cost;
            for (int j = 0; j < WORDS && off < least; j++) {
                off += Long.bitCount(((ours[j] | o.cells[j]) ^ m[1][j]) & m[0][j]) + Long.bitCount(ours[j] & ~o.cells[j] & m[2][j]);
            }
            if (off < least) { least = off; which = l; }
        }
        return which < 0 ? null : new Fit(least, x, z, angle, came, others.get(which));
    }

    /** How many chunks each of them would have wrong if nothing else were here. Sorts them by that. */
    private int[] alone(List<Other> others) {
        record Off(Other other, int off) { }
        List<Off> l = new ArrayList<>(others.size());
        for (Other o : others) {
            int off = o.cost;
            for (int j = 0; j < WORDS; j++) off += Long.bitCount((o.cells[j] ^ m[1][j]) & m[0][j]);
            l.add(new Off(o, off));
        }
        l.sort(Comparator.comparingInt(Off::off));
        for (int i = 0; i < l.size(); i++) others.set(i, l.get(i).other);
        return l.stream().mapToInt(Off::off).toArray();
    }

    private long[] line(double angle, double offset, double width) { return strip(-Math.sin(angle) * offset, Math.cos(angle) * offset, angle, width, true); }

    /** The chunks of a trail from a place in one direction, or both. */
    private long[] strip(double x, double z, double angle, double width, boolean both) {
        long[] m = new long[WORDS];
        double c = Math.cos(angle), s = Math.sin(angle);
        for (int row = 0, i = 0; row < N; row++) for (int col = 0; col < N; col++, i++) {
            double dx = col - R - x, dz = row - R - z;
            if (Math.abs(dx * s - dz * c) <= width / 2 && (both || dx * c + dz * s >= -width / 2)) m[i >> 6] |= 1L << i;
        }
        return m;
    }

    static double between(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }
}
