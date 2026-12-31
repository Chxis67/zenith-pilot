package dev.chxis.zenithpilot.nether;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The way out of a room that is closed in cells of 4 blocks: through gaps of 2 blocks, looked for block by block around the
 * player. Too much work for everywhere, so it is only used when {@link RouteSearch} gets nowhere.
 */
final class Squeeze {
    /** Blocks along each side, places it looks at and free cells that are enough. Far is slow, so that is only for when near finds nothing. */
    private static final int NEAR = 64, FAR = 160, MOST_NEAR = 60_000, MOST_FAR = 250_000, ENOUGH = 400;
    /** With this the player only fits where 2 by 2 by 2 blocks are free. */
    private static final double MARGIN = 0.5;
    private static final double SLOWER = 1.5;
    /** Where only the nearest room counts, not how good the way from there is. And cells to each side to look for it in rock. */
    private static final double NEAREST = 4;
    private static final int AROUND = 8, STEPS_ASIDE = 2;

    private final Land land;
    private int x0, z0, wide;
    private int[] from = new int[0];
    /** Whether the last look came to an end by itself: rock all around, and no land that isn't there yet. */
    private boolean closed;
    /** How many free cells it got to then. */
    private int size;
    /** The first place reached in each free cell. */
    private final Map<Long, Integer> cells = new HashMap<>();

    Squeeze(Land land) { this.land = land; }

    private int node(int x, int y, int z) { return ((z - z0) * wide + x - x0) * Land.HEIGHT + y; }
    private double x(int n) { return n / Land.HEIGHT % wide + x0; }
    private static double y(int n) { return n % Land.HEIGHT + 0.7; }
    private double z(int n) { return n / Land.HEIGHT / wide + z0; }
    private static long key(int x, int y, int z) { return ((long) x & 0xFFFFFFF) << 33 | ((long) z & 0xFFFFFFF) << 5 | y; }

    /** The free cells it gets to, as {@link RouteSearch.Want} wants them. Not all are needed to get out of a corridor, but a big room can have only one gap. */
    double[][] starts(double x, double y, double z, boolean far, boolean every) {
        wide = far ? FAR : NEAR;
        int most = far ? MOST_FAR : MOST_NEAR;
        x0 = (int) Math.floor(x) - wide / 2;
        z0 = (int) Math.floor(z) - wide / 2;
        cells.clear();
        int all = wide * wide * Land.HEIGHT;
        if (from.length != all) from = new int[all];
        Arrays.fill(from, -2);
        int[] queue = new int[most], steps = new int[most];
        int tail = 0;
        for (int i = 0; i < 27 * 5; i++) {
            int a = (int) Math.round(x) + i % 3 - 1, b = (int) Math.floor(y) + i / 9 % 5 - 2, c = (int) Math.round(z) + i / 3 % 3 - 1;
            if (b < 1 || b > 125 || !land.clear(a, b + 0.7, c, MARGIN) || !land.sees(x, y, z, a, b + 0.7, c, 0.02)) continue;
            int n = node(a, b, c);
            if (from[n] != -2) continue;
            from[n] = -1;
            queue[tail++] = n;
        }
        if (tail == 0) tail = beside(x, y, z, queue);
        List<double[]> starts = new ArrayList<>();
        closed = tail > 0;
        for (int head = 0; head < tail && (every || starts.size() < ENOUGH); head++) {
            int u = queue[head], cx = RouteSearch.cell(x(u)), cy = RouteSearch.cell(y(u)), cz = RouteSearch.cell(z(u));
            var seen = land.seen(cx >> 2, cz >> 2);
            if (cy >= 1 && cy <= 30 && seen != null && (seen.free[(cz & 3) * 4 + (cx & 3)] >>> cy & 1) != 0 && cells.putIfAbsent(key(cx, cy, cz), u) == null)
                starts.add(new double[]{RouteSearch.middle(cx), RouteSearch.level(cy), RouteSearch.middle(cz), steps[head] * SLOWER});
            for (int k = 0; k < 6 && tail < most; k++) {
                int a = (int) x(u) + (k == 0 ? 1 : k == 1 ? -1 : 0), b = u % Land.HEIGHT + (k == 2 ? 1 : k == 3 ? -1 : 0), c = (int) z(u) + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (b < 1 || b > 125) continue;
                if (a < x0 || c < z0 || a >= x0 + wide || c >= z0 + wide) {
                    closed = false;
                    continue;
                }
                int v = node(a, b, c);
                if (from[v] != -2) continue;
                if (!land.clear(a, b + 0.7, c, MARGIN)) {
                    closed &= land.readyAround(a, c, MARGIN + 0.3);
                    continue;
                }
                from[v] = u;
                steps[tail] = steps[head] + 1;
                queue[tail++] = v;
            }
        }
        closed &= tail < most && (every || starts.size() < ENOUGH);
        size = tail == 0 ? -1 : starts.size();
        return starts.toArray(new double[0][]);
    }

    /** Pressed into a corner, as beside a portal, there may be room only a step or two away. Fills the queue and returns how many. */
    private int beside(double x, double y, double z, int[] queue) {
        List<int[]> steps = new ArrayList<>(List.of(new int[]{(int) Math.floor(x), (int) Math.floor(y + 0.3), (int) Math.floor(z)}));
        int tail = 0;
        for (int far = 0, i = 0; far <= STEPS_ASIDE; far++) for (int end = steps.size(); i < end; i++) {
            int[] s = steps.get(i);
            for (int k = 0; k < 8; k++) {
                int a = s[0] + (k & 1), b = s[1] + (k >> 2), c = s[2] + (k >> 1 & 1);
                if (b < 1 || b > 125 || !land.clear(a, b + 0.7, c, MARGIN) || from[node(a, b, c)] != -2) continue;
                from[queue[tail++] = node(a, b, c)] = -1;
            }
            for (int k = 0; k < 5; k++) {
                int[] next = {s[0] + (k == 0 ? 1 : k == 1 ? -1 : 0), s[1] + (k == 4 ? 1 : 0), s[2] + (k == 2 ? 1 : k == 3 ? -1 : 0)};
                if (land.clear(next[0] + 0.5, next[1] + 0.2, next[2] + 0.5, 0.05) && steps.stream().noneMatch(o -> Arrays.equals(o, next))) steps.add(next);
            }
        }
        return tail;
    }

    /** Whether we are in a room that is known all around, with at most so many free cells. Where nothing begins at all only standing says that. */
    boolean closed(int most, boolean stands) { return size < 0 ? stands : closed && size <= most; }

    /**
     * The free cells one gets to on foot, also through gaps one block wide, where nobody can fly. Only to say where there is
     * room, so how it gets up a wall doesn't matter.
     */
    double[][] onFoot(double x, double y, double z) {
        wide = NEAR;
        x0 = (int) Math.floor(x) - wide / 2;
        z0 = (int) Math.floor(z) - wide / 2;
        cells.clear();
        int all = wide * wide * Land.HEIGHT;
        if (from.length != all) from = new int[all];
        Arrays.fill(from, -2);
        int[] queue = new int[MOST_NEAR], steps = new int[MOST_NEAR];
        int tail = 0;
        for (int i = 0; i < 27; i++) {
            int a = (int) Math.floor(x) + i % 3 - 1, b = (int) Math.floor(y) + i / 9 - 1, c = (int) Math.floor(z) + i / 3 % 3 - 1;
            if (b < 1 || !stands(a, b, c)) continue;
            from[queue[tail++] = node(a, b, c)] = -1;
        }
        List<double[]> starts = new ArrayList<>();
        for (int head = 0; head < tail && starts.size() < ENOUGH; head++) {
            int u = queue[head], a = u / Land.HEIGHT % wide + x0, b = u % Land.HEIGHT, c = u / Land.HEIGHT / wide + z0;
            int cx = RouteSearch.cell(a), cy = RouteSearch.cell(b), cz = RouteSearch.cell(c);
            var seen = land.seen(cx >> 2, cz >> 2);
            if (cy >= 1 && cy <= 30 && seen != null && (seen.free[(cz & 3) * 4 + (cx & 3)] >>> cy & 1) != 0 && cells.putIfAbsent(key(cx, cy, cz), u) == null)
                starts.add(new double[]{RouteSearch.middle(cx), RouteSearch.level(cy), RouteSearch.middle(cz), steps[head] * NEAREST});
            for (int k = 0; k < 6 && tail < queue.length; k++) {
                int d = a + (k == 0 ? 1 : k == 1 ? -1 : 0), e = b + (k == 2 ? 1 : k == 3 ? -1 : 0), f = c + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (d < x0 || f < z0 || d >= x0 + wide || f >= z0 + wide || e < 1 || e > 124) continue;
                int v = node(d, e, f);
                if (from[v] != -2 || !stands(d, e, f)) continue;
                from[v] = u;
                steps[tail] = steps[head] + 1;
                queue[tail++] = v;
            }
        }
        return starts.toArray(new double[0][]);
    }

    /** Whether the player fits into this block and the one above. */
    private boolean stands(int x, int y, int z) { return land.clear(x + 0.5, y + 0.2, z + 0.5, 0.05) && land.clear(x + 0.5, y + 1.2, z + 0.5, 0.05); }

    /** Every free cell around, also behind rock. */
    double[][] behindRock(double x, double y, double z) {
        List<double[]> starts = new ArrayList<>();
        int cx = RouteSearch.cell(x), cy = RouteSearch.cell(y), cz = RouteSearch.cell(z);
        for (int c = cz - AROUND; c <= cz + AROUND; c++) for (int a = cx - AROUND; a <= cx + AROUND; a++) {
            var seen = land.seen(a >> 2, c >> 2);
            if (seen == null) continue;
            for (int b = Math.max(1, cy - AROUND); b <= Math.min(30, cy + AROUND); b++) {
                if ((seen.free[(c & 3) * 4 + (a & 3)] >>> b & 1) == 0) continue;
                double[] p = {RouteSearch.middle(a), RouteSearch.level(b), RouteSearch.middle(c), 0};
                p[3] = Math.sqrt((p[0] - x) * (p[0] - x) + (p[1] - y) * (p[1] - y) + (p[2] - z) * (p[2] - z)) * NEAREST;
                starts.add(p);
            }
        }
        return starts.toArray(new double[0][]);
    }

    /** From the player to the start a route took, every other block. */
    double[][] to(double[] start) {
        Integer n = cells.get(key(RouteSearch.cell(start[0]), RouteSearch.cell(start[1]), RouteSearch.cell(start[2])));
        List<double[]> points = new ArrayList<>();
        for (int u = n == null ? -1 : n, i = 0; u >= 0; u = from[u], i++) if (i % 2 == 0) points.add(new double[]{x(u), y(u), z(u)});
        Collections.reverse(points);
        return points.toArray(new double[0][]);
    }
}
