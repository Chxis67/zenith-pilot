package dev.chxis.zenithpilot.nether;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/** From inside lava the way to the nearest open air, block by block, also around a ceiling. */
final class WayUp {
    private static final int WIDE = 64, MOST = 80_000;
    /** What a block costs: up rather than aside, and not close to rock, where it is easy to get stuck. */
    private static final int UP = 2, ASIDE = 3, BESIDE = 3;

    private final Land land;
    private int x0, z0;

    WayUp(Land land) { this.land = land; }

    private record Step(int cost, int node) { }

    /** The middles of the blocks to swim through, the last one in the air. Null when there is none. */
    double[][] find(double x, double y, double z) {
        x0 = (int) Math.floor(x) - WIDE / 2;
        z0 = (int) Math.floor(z) - WIDE / 2;
        int[] from = new int[WIDE * WIDE * Land.HEIGHT], cost = new int[from.length];
        Arrays.fill(cost, Integer.MAX_VALUE);
        var next = new PriorityQueue<Step>((a, b) -> Integer.compare(a.cost, b.cost));
        int start = node((int) Math.floor(x), Math.max(1, (int) Math.floor(y + 0.2)), (int) Math.floor(z)), air = -1;
        from[start] = -1;
        cost[start] = 0;
        next.add(new Step(0, start));
        for (int looked = 0; looked < MOST && !next.isEmpty(); looked++) {
            Step s = next.poll();
            int u = s.node, ux = u / Land.HEIGHT % WIDE + x0, uy = u % Land.HEIGHT, uz = u / Land.HEIGHT / WIDE + z0;
            if (s.cost > cost[u]) continue;
            if (!land.lava(ux, uy, uz) && u != start) {
                if (roomy(ux, uy, uz)) return way(from, u);
                // A bubble is better than nothing.
                if (air < 0) air = u;
            }
            for (int k = 0; k < 6; k++) {
                int a = ux + (k == 0 ? 1 : k == 1 ? -1 : 0), b = uy + (k == 2 ? 1 : k == 3 ? -1 : 0), c = uz + (k == 4 ? 1 : k == 5 ? -1 : 0);
                if (a <= x0 || c <= z0 || a >= x0 + WIDE - 1 || c >= z0 + WIDE - 1 || b < 1 || b > 125 || !land.swims(a, b, c)) continue;
                int v = node(a, b, c), total = s.cost + (k == 2 ? UP : ASIDE);
                for (int[] side : Falls.SIDES) if (!land.swims(a + side[0], b, c + side[1])) total += BESIDE;
                if (total >= cost[v]) continue;
                cost[v] = total;
                from[v] = u;
                next.add(new Step(total, v));
            }
        }
        return air < 0 ? null : way(from, air);
    }

    /** Whether there is room to fly from here: a free cell in it or right above. */
    private boolean roomy(int x, int y, int z) {
        var c = land.seen(x >> 4, z >> 4);
        int cells = c.free[(z >> 2 & 3) * 4 + (x >> 2 & 3)] >>> (y >> 2);
        return (cells & 1) != 0 || (cells & 2) != 0 && !land.lava(x, y + 1, z) && land.swims(x, y + 1, z);
    }

    private int node(int x, int y, int z) { return ((z - z0) * WIDE + x - x0) * Land.HEIGHT + y; }

    private double[][] way(int[] from, int end) {
        List<double[]> points = new ArrayList<>();
        for (int u = end; u >= 0; u = from[u]) points.add(new double[]{u / Land.HEIGHT % WIDE + x0 + 0.5, u % Land.HEIGHT + 0.2, u / Land.HEIGHT / WIDE + z0 + 0.5});
        Collections.reverse(points);
        return points.toArray(new double[0][]);
    }
}
