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

    private final Land land;
    private int x0, z0, wide;
    private int[] from = new int[0];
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
        List<double[]> starts = new ArrayList<>();
        for (int head = 0; head < tail && (every || starts.size() < ENOUGH); head++) {
            int u = queue[head], cx = RouteSearch.cell(x(u)), cy = RouteSearch.cell(y(u)), cz = RouteSearch.cell(z(u));
            var seen = land.seen(cx >> 2, cz >> 2);
            if (cy >= 1 && cy <= 30 && seen != null && (seen.free[(cz & 3) * 4 + (cx & 3)] >>> cy & 1) != 0 && cells.putIfAbsent(key(cx, cy, cz), u) == null)
                starts.add(new double[]{RouteSearch.middle(cx), RouteSearch.level(cy), RouteSearch.middle(cz), steps[head] * SLOWER});
            for (int k = 0; k < 6 && tail < most; k++) {
                int a = (int) x(u) + (k == 0 ? 1 : k == 1 ? -1 : 0), b = u % Land.HEIGHT + (k == 2 ? 1 : k == 3 ? -1 : 0), c = (int) z(u) + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (a < x0 || c < z0 || a >= x0 + wide || c >= z0 + wide || b < 1 || b > 125) continue;
                int v = node(a, b, c);
                if (from[v] != -2 || !land.clear(a, b + 0.7, c, MARGIN)) continue;
                from[v] = u;
                steps[tail] = steps[head] + 1;
                queue[tail++] = v;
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
