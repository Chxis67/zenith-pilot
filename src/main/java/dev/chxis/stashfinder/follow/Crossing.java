package dev.chxis.stashfinder.follow;

import java.util.function.IntBinaryOperator;

/**
 * Looks back at a place where another trail crosses ours, and tells which way ours goes on.
 *
 * <p>Whoever flies mostly flies straight, and turning is rare. So it tries every way ours may go on, together with every
 * straight trail passing through, and takes the pair that fits the chunks best. Two trails that both turn at the same
 * place are not even considered.
 */
final class Crossing {
    /** Chunks looked at to each side, that many in a row, and longs for all their bits. */
    private final int R, N, WORDS;
    private static final int WAYS = 48, LINES = 24, OFFSETS = 11;
    /** Chunks that the other trail may be wider than ours. */
    private static final double[] WIDER = {-2, 0, 2.5};
    /** Chunks that may fit worse before we believe that we went wrong: turning back for nothing costs more than a missed one. */
    private static final int CLEARLY = 8;
    /** The same when we have seen all of it. */
    private static final int AROUND = 6;
    /** Share of the chunks that may be off in an explanation worth anything. */
    private static final double POOR = .08;
    /** Chunks that a sharp turn must fit better than going straight on. */
    private static final double TURN = 8;
    /** Radians. Closer to the way we went than this is the same way. */
    private static final double SAME = Math.toRadians(24);

    /** @param x and z where ours goes on, in chunks
     *  @param angle direction there, in radians from +x towards +z */
    record Way(double x, double z, double angle) { }

    /** @param way  the right way when we took a wrong one, or null
     *  @param sure nothing more to see here would change that */
    record Look(Way way, boolean sure) { }

    private Crossing(int reach) { R = reach; N = 2 * R + 1; WORDS = (N * N + 63) / 64; }

    /**
     * @param x      and z a place at the crossing, in chunks
     * @param came   lines we may have come in on: a place on it as x and z, and the direction back to where we came from
     * @param went   direction we went on in
     * @param width  of our trail
     * @param young  our trail has no chunks from before 1.17, or 1 for only such ones, or -1 when it is mixed
     * @param around we have flown around it and seen all of it
     * @param cells  0 unseen, 1 new, 2 old, 3 from before 1.17
     */
    static Look ours(double x, double z, double[][] came, double went, double width, int young, boolean around, IntBinaryOperator cells) {
        return new Crossing(around ? 18 : 12).look(x, z, came, went, width, young, around, cells);
    }

    private Look look(double x, double z, double[][] came, double went, double width, int young, boolean around, IntBinaryOperator cells) {
        int clearly = around ? AROUND : CLEARLY;
        int ox = (int) Math.floor(x) - R, oz = (int) Math.floor(z) - R;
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
        // All straight trails through here, of three widths.
        long[][] lines = new long[LINES * OFFSETS * 3][];
        for (int l = 0, k = 0; l < LINES; l++) for (int o = 0; o < OFFSETS; o++) for (double w : WIDER) lines[k++] = line(Math.PI * l / LINES, (o - OFFSETS / 2) * 2, width + w);
        long[][] m = {seen, old, foreign};
        int[] alone = alone(lines, m);
        Fit[] turned = {null, null}; // the way we went, and any other
        int off = R / 2;
        for (double[] line : came) for (int cz = -off; cz <= off; cz += 2) for (int cx = -off; cx <= off; cx += 2) {
            // We came along our trail, so the place where it turns lies on the line we came on.
            double back = line[2], lx = cx - line[0] + x, lz = cz - line[1] + z;
            if (Math.abs(lx * Math.sin(back) - lz * Math.cos(back)) > 2.5) continue;
            long[] in = strip(cx, cz, back, width, false);
            for (int i = 0; i < WAYS; i++) {
                double a = 2 * Math.PI * i / WAYS;
                if (between(a, back) < Math.toRadians(25)) continue;
                int same = between(a, went) < SAME ? 0 : 1;
                Fit f = fit(cx, cz, a, back, in, width, lines, alone, m, turned[same] == null ? Integer.MAX_VALUE : turned[same].off);
                if (turned[same] == null || f.off < turned[same].off) turned[same] = f;
            }
        }
        // The best of each, once more in small steps, so that both are as good as they can be.
        for (int same = 0; same < 2; same++) for (int round = 0; round < 2 && turned[same] != null; round++) {
            Fit from = turned[same];
            double step = Math.toRadians(round == 0 ? 5 : 2.5);
            long[][] near = new long[5 * 5 * 3][];
            int k = 0;
            for (int l = -2; l <= 2; l++) for (int o = -2; o <= 2; o++) for (int w = -1; w <= 1; w++) near[k++] = line(from.line[0] + l * step, from.line[1] + o * .7, Math.max(3, from.line[2] + w));
            int[] nearAlone = alone(near, m);
            double[][] at = new double[k][];
            k = 0;
            for (int l = -2; l <= 2; l++) for (int o = -2; o <= 2; o++) for (int w = -1; w <= 1; w++) at[k++] = new double[]{from.line[0] + l * step, from.line[1] + o * .7, Math.max(3, from.line[2] + w)};
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                long[][] in = new long[3][];
                for (int dc = -1; dc <= 1; dc++) in[dc + 1] = strip(from.x + dx * .8, from.z + dz * .8, from.came + dc * step, width, false);
                for (int da = -2; da <= 2; da++) for (int dc = -1; dc <= 1; dc++) {
                    double a = from.angle + da * step, c = from.came + dc * step;
                    if ((between(a, went) < SAME) != (same == 0) || between(a, c) < Math.toRadians(25)) continue;
                    Fit f = fit(from.x + dx * .8, from.z + dz * .8, a, c, in[dc + 1], width, near, nearAlone, m, turned[same].off);
                    if (f.off < turned[same].off) turned[same] = new Fit(f.off, f.x, f.z, f.angle, f.came, at[(int) f.line[0]]);
                }
            }
        }
        Fit way = turned[1];
        int all = 0, known = 0;
        for (int i = 0; i < N * N; i++) {
            int dx = i % N - R, dz = i / N - R;
            if (dx * dx + dz * dz > R * R) continue;
            all++;
            if ((seen[i >> 6] >>> i & 1) != 0) known++;
        }
        boolean complete = known >= all * .97;
        // Neither fits, so it isn't two trails crossing but something else, such as an explored area.
        if (Math.min(way == null ? Integer.MAX_VALUE : way.off, turned[0] == null ? Integer.MAX_VALUE : turned[0].off) > known * POOR) return new Look(null, true);
        if (way == null || turned[0] == null) return new Look(null, complete);
        int better = turned[0].off - way.off;
        // The other trail has to come in from somewhere else than ours. If not, ours only splits, and that has no wrong way.
        if (Math.abs(Math.IEEEremainder(way.line[0] - way.came, Math.PI)) < Math.toRadians(11)) return new Look(null, true);
        // We may have gone on between two trails. Then the better half of what we call the way we went counts.
        if (around && better < clearly && between(turned[0].angle, went) > Math.toRadians(15)) return new Look(place(turned[0], ox, oz), true);
        if (better < clearly) return new Look(null, complete || better <= -clearly);
        return new Look(place(way, ox, oz), true);
    }

    /** Where it leaves the crossing: some way from the middle, wherever it turned. */
    private Way place(Fit f, int ox, int oz) {
        double x = f.x, z = f.z;
        while (Math.hypot(x, z) < 11) { x += Math.cos(f.angle) * .5; z += Math.sin(f.angle) * .5; }
        return new Way(ox + R + x + .5, oz + R + z + .5, f.angle);
    }

    /** One explanation: how many chunks are off, where ours turns and which way, and the other trail as direction, offset and width. */
    private record Fit(int off, double x, double z, double angle, double came, double[] line) { }

    private Fit fit(double x, double z, double angle, double came, long[] in, double width, long[][] lines, int[] alone, long[][] m, int limit) {
        long[] ours = strip(x, z, angle, width, false);
        int turn = (int) Math.round(TURN * Math.min(1, (Math.PI - between(angle, came)) / Math.toRadians(60))), least = limit, which = 0, sure = turn, covers = 0;
        // What no other trail can make up for: ours would lie on new chunks.
        for (int j = 0; j < WORDS; j++) {
            ours[j] |= in[j];
            sure += Long.bitCount(ours[j] & ~m[1][j] & m[0][j]);
            covers += Long.bitCount(ours[j] & m[1][j]);
        }
        if (sure < least) for (int l = 0; l < lines.length; l++) {
            // Ours can't make it better than by all the old chunks that it covers.
            if (turn + alone[l] - covers >= least) continue;
            int off = turn;
            for (int j = 0; j < WORDS && off < least; j++) {
                off += Long.bitCount(((ours[j] | lines[l][j]) ^ m[1][j]) & m[0][j]) + Long.bitCount(ours[j] & ~lines[l][j] & m[2][j]);
            }
            if (off < least) { least = off; which = l; }
        }
        return new Fit(least, x, z, angle, came, lines.length == LINES * OFFSETS * 3
                ? new double[]{Math.PI * (which / (OFFSETS * 3)) / LINES, (which / 3 % OFFSETS - OFFSETS / 2) * 2, width + WIDER[which % 3]} : new double[]{which});
    }

    /** How many chunks each of them would have wrong, if it were the only trail here. */
    private int[] alone(long[][] lines, long[][] m) {
        int[] off = new int[lines.length];
        for (int l = 0; l < lines.length; l++) for (int j = 0; j < WORDS; j++) off[l] += Long.bitCount((lines[l][j] ^ m[1][j]) & m[0][j]);
        return off;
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
