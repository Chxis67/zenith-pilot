package dev.chxis.zenithpilot.nether;

import java.util.Arrays;
import java.util.List;

/**
 * Finds a way through the cells of {@link Land}, up to the goal or to the first cell nobody has seen that looks best for
 * getting there. Keeps its memory from one search to the next, so each thread needs its own.
 */
final class RouteSearch {
    static final int CELL = 4;
    private static final int LAYERS = Land.HEIGHT / CELL, NODES = 1_500_000;
    /** Chunks along each side of the square it can look at, with the start in the middle, and what is kept for each one it gets to. */
    private static final int SPAN = 256, SIDE = SPAN * 4, PAGE = 16 * LAYERS, PAGES_KEPT = 2048, PAGES_MOST = 8192, HEAP_KEPT = 1 << 16;
    /** Looking a bit more for the short way than for the best finds it much sooner. */
    private static final double EAGER = 1.15;
    /** The lava sea's top is at 31. Below LOW it costs extra, and so does flying low over any lava. */
    private static final int LOW = 13, OVER_LAVA = 5;
    private static final double COST_LOW = 0.12, COST_LAVA = 0.35, COST_WALL = 0.25, COST_UNKNOWN = 1.3, COST_HEIGHT = 2, COST_AVOID = 5, COST_DRIPS = 15;
    private static final double AVOID_NEAR = 24;
    /** From this layer on it is close to the roof, and with so many of the 27 cells in and around it closed it is narrow. */
    private static final int ROOF = 26, SLOT = 14;
    private static final double COST_ROOF = 2.5;
    /** A place to wait has to be about this near. */
    private static final double REST_NEAR = 90;
    private static final int REST_ROOM = 4, REST_DROP = 12;

    /**
     * @param starts middles of free cells it can begin in, and what it costs to get to each: x, y, z, cost. More than one, because
     *               a gap we fit through can be the end of a room in cells.
     * @param farthest blocks from the goal beyond which it doesn't look
     */
    record Want(Land land, double[][] starts, double goalX, double goalZ, double reach, List<double[]> avoid, double lowest, double highest, double farthest) {
        Want(Land land, double[][] starts, double goalX, double goalZ, double reach, List<double[]> avoid) { this(land, starts, goalX, goalZ, reach, avoid, 0, Land.HEIGHT, Double.MAX_VALUE); }
    }

    /**
     * @param points where it goes, from the start. Empty when there is none.
     * @param arrives whether it ends at the goal and not at land nobody has seen
     * @param cut     whether it ends in land we know, because it only looks so far
     * @param rest    the roomiest and highest place near the start, or null
     * @param closed  whether nothing leads to the goal, whatever the land nobody has seen is like
     */
    record Route(double[][] points, boolean arrives, boolean cut, double[] rest, boolean closed, int looked, long nanos) { }

    private static final int[][] STEPS = new int[18][];
    private static final double[] LENGTH = new double[18];
    static {
        int n = 0;
        for (int far = 1; far <= 2; far++) for (int d = 0; d < 27; d++) {
            int[] s = {d % 3 - 1, d / 3 % 3 - 1, d / 9 - 1};
            int sum = s[0] * s[0] + s[1] * s[1] + s[2] * s[2];
            if (sum != far) continue;
            LENGTH[n] = Math.sqrt(sum) * CELL;
            STEPS[n++] = s;
        }
    }

    private static final byte NEVER = -2;
    /** What {@link #seen} says of a chunk: nobody has seen it, it came, it doesn't come, or it is only known from an earlier trip. */
    private static final byte UNSEEN = 0, CAME = 1, MISSING = 2, BEFORE = 3;
    /** Chunks from the start up to which it looks at what is known from earlier trips. Farther on is time enough later. */
    private static final int BEFORE_FAR = 64;

    /** For each chunk of the square its page plus 1, or 0. A page is made when the search gets there, so most cost nothing. */
    private final int[] pages = new int[SPAN * SPAN];
    private int used;
    /** The most pages it ever had, each about 5 kB. */
    int most;
    private int[] pageAt = new int[256];
    private float[] cost = new float[256 * PAGE], prices = new float[256 * PAGE];
    /** The step that led to a cell, -1 for a start. */
    private byte[] from = new byte[256 * PAGE];
    /** Free cells per column, those with lava, and those one can pass, and what is known of the chunk. */
    private int[] free = new int[256 * 16], hot = new int[256 * 16], open = new int[256 * 16];
    private byte[] seen = new byte[256];
    /** Whether it looks at land from earlier trips, and whether there was any. */
    private boolean before, metBefore;
    /**
     * With land from earlier trips there are known cells far ahead beside unseen ones much nearer. Land nobody has seen looks as if it went
     * straight to the goal, and then every way left the known land for it, which made the trips a quarter longer. So what is left from there
     * counts this many times as much, about what a way through the nether really costs. Without such land it is 1 and changes nothing.
     */
    private static final double GUESS = 3;
    private double guess;
    private Land land;
    /** The corner of the square, in cells. */
    private int left, top;
    private long[] heap = new long[4096];
    private int queued;
    /** For looking whether the goal is closed in: cells along each side of the square around it, and from how near it looks. */
    private static final int AROUND = 128, CLOSED_NEAR = 400;
    private final long[] been = new long[AROUND * AROUND * LAYERS / 64], ours = new long[AROUND * AROUND * LAYERS / 64];
    private final int[] queue = new int[40_000];

    static int cell(double at) { return Math.floorDiv((int) Math.floor(at), CELL); }
    /** The middle of a cell for a gliding player's feet. */
    static double middle(int cell) { return cell * CELL + 2; }
    static double level(int cell) { return cell * CELL + 1.7; }

    /**
     * Also through land as it was on an earlier trip. That may have changed since, so it only says where to go. That a way arrives
     * or that there is none is only said of land that came in this one.
     */
    Route find(Want w) {
        before = true;
        metBefore = false;
        guess = 1;
        Route found = look(w);
        if (metBefore) {
            guess = GUESS;
            found = after(found, look(w));
        }
        if (found.points.length > 0 || !metBefore) return found;
        before = false;
        guess = 1;
        return after(found, look(w));
    }

    /** The second one, with the work of both. */
    private static Route after(Route one, Route two) {
        return new Route(two.points, two.arrives, two.cut, two.rest, two.closed, one.looked + two.looked, one.nanos + two.nanos);
    }

    private Route look(Want w) {
        long began = System.nanoTime();
        land = w.land;
        left = (cell(w.starts[0][0]) & -4) - SIDE / 2;
        top = (cell(w.starts[0][2]) & -4) - SIDE / 2;
        Arrays.fill(pages, 0);
        used = queued = 0;
        for (double[] s : w.starts) {
            int cx = cell(s[0]) - left, cy = cell(s[1]), cz = cell(s[2]) - top, column = column(cx, cz), start = column * LAYERS + cy;
            prices[start] = (float) price(w, cx, cy, cz, column);
            cost[start] = (float) s[3];
            from[start] = -1;
            push((float) (s[3] + left(w, cx, cz, column)), start);
        }
        int looked = 0, end = -1;
        boolean arrives = false, cut = false;
        double[] rest = null;
        double best = -1;
        while (queued > 0) {
            // It begins again with the other guess.
            if (metBefore && before && guess == 1) break;
            long next = pop();
            int u = (int) next;
            int cy = u % LAYERS, cx = cellX(u), cz = cellZ(u);
            // Reached for less since.
            if (Float.intBitsToFloat((int) (next >>> 32)) > cost[u] + left(w, cx, cz, u / LAYERS) + 0.01) continue;
            // Enough for one search, also for the memory: up to the best it has so far, and on from there.
            if (++looked > NODES || used > PAGES_MOST - 16) {
                end = u;
                cut = true;
                break;
            }
            double x = middle(cx + left), z = middle(cz + top);
            if (Math.sqrt((x - w.goalX) * (x - w.goalX) + (z - w.goalZ) * (z - w.goalZ)) <= w.reach && level(cy) >= w.lowest && level(cy) <= w.highest) {
                end = u;
                arrives = true;
                break;
            }
            boolean unknown = seen[u / PAGE] == UNSEEN;
            cut = !unknown && (cx == 0 || cz == 0 || cx == SIDE - 1 || cz == SIDE - 1);
            if (unknown || cut) {
                end = u;
                break;
            }
            if (cost[u] < REST_NEAR && seen[u / PAGE] == CAME) {
                double room = room(cx, cy, cz) * 20 + drop(u / LAYERS, cy) * 6 - cost[u] * 0.2;
                if (room > best) {
                    best = room;
                    rest = new double[]{x, level(cy), z};
                }
            }
            for (int k = 0; k < STEPS.length; k++) {
                int[] s = STEPS[k];
                int a = cx + s[0], b = cy + s[1], c = cz + s[2];
                if (b < 1 || b > 30) continue;
                int column = column(a, c), v = column * LAYERS + b;
                if (seen[column >> 4] == MISSING || !open(a, b, c)) continue;
                if (w.farthest < SIDE * CELL && Math.hypot(middle(a + left) - w.goalX, middle(c + top) - w.goalZ) > w.farthest) continue;
                // Diagonally only when both corners are free too.
                if (k >= 6 && !(s[1] == 0 ? open(a, b, cz) && open(cx, b, c) : open(cx, b, cz) && open(a, cy, c))) continue;
                boolean been = from[v] != NEVER;
                if (!been) prices[v] = (float) price(w, a, b, c, column);
                float total = (float) (cost[u] + LENGTH[k] * prices[v] + Math.abs(s[1]) * COST_HEIGHT);
                if (been && total >= cost[v] - 1e-3) continue;
                cost[v] = total;
                from[v] = (byte) k;
                push((float) (total + left(w, a, c, column)), v);
            }
        }
        double[][] points = end < 0 ? new double[0][] : trace(end);
        for (int u = end; arrives && from[u] >= 0; u = back(u)) arrives = seen[u / PAGE] != BEFORE;
        // Far away it costs time and can still change.
        boolean closed = !arrives && Math.hypot(w.starts[0][0] - w.goalX, w.starts[0][2] - w.goalZ) < CLOSED_NEAR && closed(w);
        land = null;
        if (pageAt.length > PAGES_KEPT) room(PAGES_KEPT);
        if (heap.length > HEAP_KEPT) heap = new long[HEAP_KEPT];
        return new Route(points, arrives, cut, rest, closed, looked, System.nanoTime() - began);
    }

    /**
     * Whether the goal is closed in: from there back it ends in rock all around, before it comes to us or to land nobody has seen.
     * Without this the search goes for all the land that isn't known yet, farther and farther away.
     */
    private boolean closed(Want w) {
        int x0 = cell(w.goalX) - AROUND / 2, z0 = cell(w.goalZ) - AROUND / 2, reach = (int) (w.reach / CELL) + 1, tail = 0;
        Arrays.fill(been, 0);
        for (double[] s : w.starts) {
            int x = cell(s[0]) - x0, z = cell(s[2]) - z0;
            // The place of the starts is marked, so that it notices when it gets there.
            if (x >= 0 && z >= 0 && x < AROUND && z < AROUND) ours[(z * AROUND + x) * LAYERS + cell(s[1]) >> 6] |= 1L << (z * AROUND + x) * LAYERS + cell(s[1]);
        }
        boolean closed = true;
        for (int z = AROUND / 2 - reach; z <= AROUND / 2 + reach && closed; z++) for (int x = AROUND / 2 - reach; x <= AROUND / 2 + reach && closed; x++) {
            if (Math.hypot(middle(x + x0) - w.goalX, middle(z + z0) - w.goalZ) > w.reach) continue;
            for (int y = 1; y <= 30 && closed; y++) if (level(y) >= w.lowest && level(y) <= w.highest) {
                int t = visit(x, y, z, x0, z0, tail);
                closed = t >= 0;
                tail = Math.max(tail, t);
            }
        }
        for (int head = 0; head < tail && closed; head++) {
            int u = queue[head], y = u % LAYERS, x = u / LAYERS % AROUND, z = u / LAYERS / AROUND;
            for (int k = 0; k < 6 && closed; k++) {
                int[] s = STEPS[k];
                if (y + s[1] < 1 || y + s[1] > 30) continue;
                int t = visit(x + s[0], y + s[1], z + s[2], x0, z0, tail);
                closed = t >= 0;
                tail = Math.max(tail, t);
            }
        }
        for (double[] s : w.starts) {
            int x = cell(s[0]) - x0, z = cell(s[2]) - z0;
            if (x >= 0 && z >= 0 && x < AROUND && z < AROUND) ours[(z * AROUND + x) * LAYERS + cell(s[1]) >> 6] = 0;
        }
        return closed;
    }

    /** Adds a cell when it is free and new. Returns how many there are then, or -1 when it isn't closed in. */
    private int visit(int x, int y, int z, int x0, int z0, int tail) {
        if (x < 0 || z < 0 || x >= AROUND || z >= AROUND) return -1;
        int n = (z * AROUND + x) * LAYERS + y;
        if ((been[n >> 6] >>> n & 1) != 0) return tail;
        been[n >> 6] |= 1L << n;
        Land.Chunk c = land.seen(x + x0 >> 2, z + z0 >> 2);
        if (c == null || tail == queue.length) return -1;
        int i = (z + z0 & 3) * 4 + (x + x0 & 3);
        if (((c.free[i] | c.drips[i]) >>> y & 1) == 0) return tail;
        if ((ours[n >> 6] >>> n & 1) != 0) return -1;
        queue[tail] = n;
        return tail + 1;
    }

    private void room(int pages) {
        most = Math.max(most, pages);
        pageAt = Arrays.copyOf(pageAt, pages);
        cost = Arrays.copyOf(cost, pages * PAGE);
        prices = Arrays.copyOf(prices, pages * PAGE);
        from = Arrays.copyOf(from, pages * PAGE);
        free = Arrays.copyOf(free, pages * 16);
        hot = Arrays.copyOf(hot, pages * 16);
        open = Arrays.copyOf(open, pages * 16);
        seen = Arrays.copyOf(seen, pages);
    }

    /** The column of a cell, times LAYERS plus its height is the cell. */
    private int column(int cx, int cz) {
        int chunk = (cz >> 2) * SPAN + (cx >> 2), page = pages[chunk] - 1;
        if (page < 0) page = page(chunk);
        return page * 16 + (cz & 3) * 4 + (cx & 3);
    }

    private int page(int chunk) {
        int page = used++, x = (left >> 2) + chunk % SPAN, z = (top >> 2) + chunk / SPAN;
        if (page == pageAt.length) room(Math.min(PAGES_MOST + 64, page * 2));
        pages[chunk] = page + 1;
        pageAt[page] = chunk;
        Land.Chunk c = land.seen(x, z);
        int[] old = c != null || !before || Math.abs(chunk % SPAN - SPAN / 2) > BEFORE_FAR || Math.abs(chunk / SPAN - SPAN / 2) > BEFORE_FAR || land.isMissing(x, z) ? null : land.before(x, z);
        metBefore |= old != null;
        seen[page] = c != null ? CAME : old != null ? BEFORE : land.isMissing(x, z) ? MISSING : UNSEEN;
        for (int i = 0; i < 16; i++) {
            free[page * 16 + i] = c != null ? c.free[i] : old != null ? old[i] : -1;
            hot[page * 16 + i] = c != null ? c.hot[i] : old != null ? old[16 + i] : 0;
            open[page * 16 + i] = c != null ? c.free[i] | c.drips[i] : old != null ? old[i] | old[32 + i] : -1;
        }
        Arrays.fill(from, page * PAGE, (page + 1) * PAGE, NEVER);
        return page;
    }

    private int cellX(int node) { return pageAt[node / PAGE] % SPAN * 4 + (node / LAYERS & 3); }
    private int cellZ(int node) { return pageAt[node / PAGE] / SPAN * 4 + (node / LAYERS >> 2 & 3); }

    /** The free cells of a column. Making room for a new page replaces the arrays, so the column comes first. */
    private int freeAt(int cx, int cz) {
        int column = column(cx, cz);
        return free[column];
    }

    private boolean open(int cx, int cy, int cz) {
        int column = column(cx, cz);
        return (open[column] >>> cy & 1) != 0;
    }

    /** About what is left from a cell to the goal. */
    private double ahead(Want w, int cx, int cz) {
        double x = middle(cx + left) - w.goalX, z = middle(cz + top) - w.goalZ;
        return Math.sqrt(x * x + z * z) * EAGER;
    }

    private double left(Want w, int cx, int cz, int column) { return seen[column >> 4] == UNSEEN ? ahead(w, cx, cz) * guess : ahead(w, cx, cz); }

    /** What a block of flight through a cell costs, 1 in the open. */
    private double price(Want w, int cx, int cy, int cz, int column) {
        if (seen[column >> 4] == UNSEEN) return COST_UNKNOWN;
        int walls = 0;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++)
            if (inside(cx + dx, cz + dz)) walls += Integer.bitCount(~freeAt(cx + dx, cz + dz) >>> cy - 1 & 7);
        double price = 1 + Math.min(8, walls) * COST_WALL;
        // Right under the roof there are slots that end in rock. A way through them has to be worth it.
        if (cy >= ROOF && walls >= SLOT) price += COST_ROOF;
        // Close by falling lava only when there is no other way for a long distance.
        if ((free[column] >>> cy & 1) == 0) price += COST_DRIPS;
        if (cy < LOW) price += (LOW - cy) * COST_LOW;
        int below = ~free[column] & (1 << cy) - 1;
        if (below != 0) {
            int floor = 31 - Integer.numberOfLeadingZeros(below);
            if (cy - floor <= OVER_LAVA && (hot[column] >>> floor & 1) != 0) price += COST_LAVA;
        }
        for (double[] p : w.avoid) {
            double x = middle(cx + left) - p[0], y = level(cy) - p[1], z = middle(cz + top) - p[2];
            if (x * x + y * y + z * z < AVOID_NEAR * AVOID_NEAR) price += COST_AVOID;
        }
        return price;
    }

    private static boolean inside(int cx, int cz) { return cx >= 0 && cz >= 0 && cx < SIDE && cz < SIDE; }

    /** How many cells around are free in all directions. */
    private int room(int cx, int cy, int cz) {
        for (int r = 1; r <= REST_ROOM; r++) {
            if (cy < r || cy + r >= LAYERS) return r - 1;
            int mask = (1 << 2 * r + 1) - 1;
            for (int z = cz - r; z <= cz + r; z++) for (int x = cx - r; x <= cx + r; x++) {
                int column = column(x, z);
                if (seen[column >> 4] != CAME || (free[column] >>> cy - r & mask) != mask) return r - 1;
            }
        }
        return REST_ROOM;
    }

    /** Free cells below, up to a limit. Whoever waits sinks, and a rocket can fail. */
    private int drop(int column, int cy) {
        int below = ~free[column] & (1 << cy) - 1;
        return Math.min(REST_DROP, below == 0 ? cy : cy - 32 + Integer.numberOfLeadingZeros(below));
    }

    private double[][] trace(int end) {
        int n = 1;
        for (int u = end; from[u] >= 0; u = back(u)) n++;
        double[][] points = new double[n][];
        for (int u = end; ; u = back(u)) {
            points[--n] = new double[]{middle(cellX(u) + left), level(u % LAYERS), middle(cellZ(u) + top)};
            if (n == 0) return points;
        }
    }

    private int back(int u) {
        int[] s = STEPS[from[u]];
        return column(cellX(u) - s[0], cellZ(u) - s[2]) * LAYERS + u % LAYERS - s[1];
    }

    // ---- the queue: the cost in the upper half, the cell in the lower ----

    private void push(float cost, int node) {
        if (queued == heap.length) heap = Arrays.copyOf(heap, queued * 2);
        long value = (long) Float.floatToIntBits(cost) << 32 | node;
        int i = queued++;
        while (i > 0) {
            int up = i - 1 >> 1;
            if (heap[up] <= value) break;
            heap[i] = heap[up];
            i = up;
        }
        heap[i] = value;
    }

    private long pop() {
        long first = heap[0], last = heap[--queued];
        int i = 0;
        while (true) {
            int down = 2 * i + 1;
            if (down >= queued) break;
            if (down + 1 < queued && heap[down + 1] < heap[down]) down++;
            if (heap[down] >= last) break;
            heap[i] = heap[down];
            i = down;
        }
        heap[i] = last;
        return first;
    }
}
