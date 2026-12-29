package dev.chxis.stashfinder.follow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Looks at the chunks around the player: where the trail is, the cheapest way along its middle, and where it leaves what we can see. */
final class Planner {
    static final int R = 28, N = 2 * R + 1;
    private static final int CELLS = N * N;
    /** Lone old chunks smaller than this are noise. */
    private static final int MIN_PATCH = 5;
    /** Trail cells around an exit, at most, for it to be a trail and not an explored area. */
    private static final int STRIP = 85;
    /** Chunks to stay away from the side of a wide trail. */
    private static final int SIDE = 7;
    /** New chunks in a row the way along the trail may cross. */
    private static final int MAX_HOLE = 3;
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    /**
     * A place where the trail goes on into chunks we haven't received.
     * @param goal      cell to fly to
     * @param cells     how many cells it is wide (roughly)
     * @param strip     looks like a trail going out, not like the side of an explored area
     * @param edge      has new chunks right next to it
     * @param length    chunks to get there along the trail
     * @param unvisited how many of those chunks, at the end, we have not followed yet
     * @param holes     new chunks on the way
     * @param ox        direction in which it goes out
     */
    record Exit(int goal, int cells, boolean strip, boolean edge, double length, double unvisited, int holes, double ox, double oz) { }

    /** A separate piece of trail. */
    record Piece(int nearest, double distance, int cells) { }

    private final Grid grid;
    int cx, cz;
    /** 0 unseen, 1 new, 2 trail, 3 a patch too small to count. */
    private final byte[] kind = new byte[CELLS];
    private final byte[] flags = new byte[CELLS];
    /** Distance to the nearest new chunk. */
    private final byte[] room = new byte[CELLS];
    private final int[] label = new int[CELLS], queue = new int[CELLS], parent = new int[CELLS];
    private final float[] cost = new float[CELLS];
    private final byte[] hole = new byte[CELLS];
    private final boolean[] done = new boolean[CELLS], mark = new boolean[CELLS];
    private long[] heap = new long[1024];
    private int heapSize, labels;
    private int[] sizes = new int[64];

    Planner(Grid grid) { this.grid = grid; }

    int x(int i) { return cx - R + i % N; }
    int z(int i) { return cz - R + i / N; }
    int at(int x, int z) {
        int dx = x - cx + R, dz = z - cz + R;
        return dx < 0 || dz < 0 || dx >= N || dz >= N ? -1 : dz * N + dx;
    }
    boolean trail(int i) { return i >= 0 && kind[i] == 2; }
    boolean unseen(int i) { return i >= 0 && kind[i] == 0; }
    boolean visited(int i) { return (flags[i] & Grid.VISITED) != 0; }
    void visit(int i) { flags[i] |= Grid.VISITED; grid.flag(x(i), z(i), Grid.VISITED); }
    boolean reached(int i) { return i >= 0 && done[i]; }
    private boolean fresh(int i) { return (flags[i] & (Grid.VISITED | Grid.BACK | Grid.DEAD)) == 0; }

    static boolean isTrail(int cell, TrailBrain.Follow follow) {
        int k = cell & Grid.KIND;
        return switch (follow) {
            case BOTH -> k >= Cell.OLD.ordinal();
            case OLD_ONLY -> k == Cell.OLD.ordinal();
            case ANCIENT_ONLY -> k == Cell.ANCIENT.ordinal();
        };
    }

    /** Reads the surroundings of a chunk. */
    void load(int centreX, int centreZ, TrailBrain.Follow follow) {
        cx = centreX;
        cz = centreZ;
        for (int i = 0; i < CELLS; i++) {
            int c = grid.get(x(i), z(i));
            kind[i] = (byte) ((c & Grid.KIND) == 0 ? 0 : isTrail(c, follow) ? 2 : 1);
            flags[i] = (byte) (c & ~Grid.KIND);
        }
        label(false);
        for (int i = 0; i < CELLS; i++) if (kind[i] == 2 && sizes[label[i]] < MIN_PATCH) kind[i] = 3;
        // How far everything is from new chunks. Unseen chunks are not a border: we don't know.
        int head = 0, tail = 0;
        for (int i = 0; i < CELLS; i++) {
            room[i] = (byte) (kind[i] == 1 ? 0 : 12);
            if (kind[i] == 1) queue[tail++] = i;
        }
        while (head < tail) {
            int c = queue[head++];
            if (room[c] >= 11) break;
            for (int d = 0; d < 8; d++) {
                int n = step(c, d);
                if (n >= 0 && room[n] > room[c] + 1) { room[n] = (byte) (room[c] + 1); queue[tail++] = n; }
            }
        }
        Arrays.fill(done, false);
    }

    private static int step(int i, int d) {
        int x = i % N + DX[d], z = i / N + DZ[d];
        return x < 0 || z < 0 || x >= N || z >= N ? -1 : z * N + x;
    }

    /** Numbers the connected pieces of trail, or only the parts of them we have not followed. */
    private void label(boolean onlyFresh) {
        Arrays.fill(label, 0);
        labels = 0;
        for (int s = 0; s < CELLS; s++) {
            if (kind[s] != 2 || label[s] != 0 || onlyFresh && !fresh(s)) continue;
            if (++labels >= sizes.length) sizes = Arrays.copyOf(sizes, sizes.length * 2);
            int head = 0, tail = 0;
            queue[tail++] = s;
            label[s] = labels;
            while (head < tail) {
                int c = queue[head++];
                for (int d = 0; d < 8; d++) {
                    int n = step(c, d);
                    if (n >= 0 && kind[n] == 2 && label[n] == 0 && (!onlyFresh || fresh(n))) { label[n] = labels; queue[tail++] = n; }
                }
            }
            sizes[labels] = tail;
        }
    }

    /** Trail cells within a distance of a cell. */
    int count(int x, int z, int radius) {
        int n = 0;
        for (int dz = -radius; dz <= radius; dz++) for (int dx = -radius; dx <= radius; dx++) {
            if (dx * dx + dz * dz <= radius * radius + 1 && trail(at(x + dx, z + dz))) n++;
        }
        return n;
    }

    /** Share of the cells within a distance that have been received. */
    double known(int x, int z, int radius) {
        int n = 0, all = 0;
        for (int dz = -radius; dz <= radius; dz++) for (int dx = -radius; dx <= radius; dx++) {
            if (dx * dx + dz * dz > radius * radius + 1) continue;
            all++;
            int i = at(x + dx, z + dz);
            if (i >= 0 && kind[i] != 0) n++;
        }
        return n / (double) all;
    }

    /** The trail cell nearest to a point in chunks, or -1. With `reachedOnly`, only cells the last search got to. */
    int nearest(double px, double pz, double within, boolean reachedOnly) {
        int best = -1;
        double min = within * within;
        for (int i = 0; i < CELLS; i++) {
            if (kind[i] != 2 || reachedOnly && !done[i]) continue;
            double dx = x(i) + .5 - px, dz = z(i) + .5 - pz, d = dx * dx + dz * dz;
            if (d < min) { min = d; best = i; }
        }
        return best;
    }

    /** Finds the cheapest way from a cell to everything connected to it, preferring the middle of the trail. */
    void search(int from) {
        Arrays.fill(done, false);
        Arrays.fill(cost, Float.MAX_VALUE);
        heapSize = 0;
        cost[from] = 0;
        parent[from] = -1;
        hole[from] = 0;
        push(0, from);
        while (heapSize > 0) {
            int c = pop();
            if (done[c]) continue;
            done[c] = true;
            for (int d = 0; d < 8; d++) {
                int n = step(c, d);
                if (n < 0 || done[n] || kind[n] == 0) continue;
                float s;
                int h = 0;
                if (kind[n] == 2) {
                    int r = room[n];
                    s = 1 + 4f / (r * r);
                } else {
                    h = hole[c] + 1;
                    if (h > MAX_HOLE) continue;
                    s = 8;
                }
                if (d >= 4) s *= 1.4142f;
                float v = cost[c] + s;
                if (v < cost[n]) { cost[n] = v; parent[n] = c; hole[n] = (byte) h; push(v, n); }
            }
        }
    }

    float cost(int i) { return cost[i]; }

    private void push(float v, int cell) {
        if (heapSize == heap.length) heap = Arrays.copyOf(heap, heapSize * 2);
        long e = (long) (v * 1000) << 20 | cell;
        int i = heapSize++;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (heap[p] <= e) break;
            heap[i] = heap[p];
            i = p;
        }
        heap[i] = e;
    }

    private int pop() {
        long top = heap[0], e = heap[--heapSize];
        int i = 0;
        while (true) {
            int c = 2 * i + 1;
            if (c >= heapSize) break;
            if (c + 1 < heapSize && heap[c + 1] < heap[c]) c++;
            if (heap[c] >= e) break;
            heap[i] = heap[c];
            i = c;
        }
        heap[i] = e;
        return (int) (top & 0xfffff);
    }

    /** The way found by the last search, from its start to a cell. */
    List<Integer> path(int to) {
        List<Integer> l = new ArrayList<>();
        for (int i = to; i >= 0; i = parent[i]) l.add(i);
        java.util.Collections.reverse(l);
        return l;
    }

    boolean touchesUnseen(int i) {
        for (int d = 0; d < 8; d++) {
            int n = step(i, d);
            if (n < 0 ? (grid.get(x(i) + DX[d], z(i) + DZ[d]) & Grid.KIND) == 0 : kind[n] == 0) return true;
        }
        return false;
    }

    /**
     * Where the trail found by the last search goes on into the unseen.
     * @param edges  only at the edge of an explored area, not in the middle of it
     * @param previous the goal so far or -1; along the side of an area it is kept, so we don't turn back and forth
     * @param lx     a point (in chunks) and direction; an exit as wide as an explored area is left along this line
     */
    List<Exit> exits(double lx, double lz, double dirX, double dirZ, boolean edges, int previous) { return exits(lx, lz, dirX, dirZ, edges, previous, false); }

    /** @param broad on a trail wider than we can see: straight on, but not too close to its sides */
    List<Exit> exits(double lx, double lz, double dirX, double dirZ, boolean edges, int previous, boolean broad) {
        edgesOnly = edges;
        List<Exit> out = new ArrayList<>();
        Arrays.fill(mark, false);
        for (int s = 0; s < CELLS; s++) {
            if (!open(s) || mark[s]) continue;
            int head = 0, tail = 0;
            queue[tail++] = s;
            mark[s] = true;
            long sx = 0, sz = 0;
            int edge = 0, x0 = N, x1 = 0, z0 = N, z1 = 0;
            while (head < tail) {
                int c = queue[head++], x = c % N, z = c / N;
                sx += x;
                sz += z;
                x0 = Math.min(x0, x); x1 = Math.max(x1, x); z0 = Math.min(z0, z); z1 = Math.max(z1, z);
                if (room[c] <= 1) edge++;
                for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                    int nx = x + dx, nz = z + dz;
                    if (nx < 0 || nz < 0 || nx >= N || nz >= N) continue;
                    int n = nz * N + nx;
                    if (!mark[n] && open(n)) { mark[n] = true; queue[tail++] = n; }
                }
            }
            double mx = sx / (double) tail, mz = sz / (double) tail;
            boolean wide = !broad && Math.hypot(x1 - x0, z1 - z0) > 13;
            int goal = -1, far = queue[0];
            double best = Double.MAX_VALUE;
            for (int q = 0; q < tail; q++) {
                int c = queue[q];
                double v;
                if (broad) {
                    double dx = x(c) + .5 - lx, dz = z(c) + .5 - lz;
                    v = Math.toDegrees(Math.abs(Math.atan2(dx * dirZ - dz * dirX, dx * dirX + dz * dirZ))) / 10 + 2 * Math.max(0, SIDE - room[c]);
                }
                else if (!wide) v = Math.hypot(c % N - mx, c / N - mz) - 0.3 * Math.min(room[c], 4);
                else {
                    double dx = x(c) + .5 - lx, dz = z(c) + .5 - lz, along = dx * dirX + dz * dirZ;
                    v = along > 0 ? Math.abs(dx * dirZ - dz * dirX) - 0.1 * along : 100 + cost[c] * 0.5 + (room[c] <= 1 ? 0 : 10);
                }
                if (v < best) { best = v; goal = c; }
                if (cost[c] > cost[far]) far = c;
            }
            if (wide && previous >= 0 && (edges || best >= 100)) {
                double min = 3.1;
                for (int q = 0; q < tail; q++) {
                    double d = Math.hypot(queue[q] % N - previous % N, queue[q] / N - previous / N);
                    if (d < min) { min = d; goal = queue[q]; best = 0; }
                }
            }
            // Unseen chunks along the side of a trail rather than along an explored area: go to the far end of them.
            if (wide && best >= 100 && inside(goal) <= 110 && inside(far) <= STRIP) { wide = false; goal = far; }
            int cells = tail;
            // Exploring from the exit inwards: a trail fills few cells, an explored area many.
            boolean strip = broad || !wide && edge > 0 && inside(goal) <= STRIP;
            double length = 0, unvisited = 0;
            boolean tailEnd = true;
            int holes = 0;
            int i = goal, back = goal;
            for (int p = parent[i]; p >= 0; i = p, p = parent[i]) {
                double l = Math.hypot(i % N - p % N, i / N - p / N);
                length += l;
                if (kind[i] != 2) holes++;
                if (visited(i)) tailEnd = false;
                if (tailEnd) unvisited += l;
                if (length <= 6) back = p;
            }
            double ox = goal % N - back % N, oz = goal / N - back / N, l = Math.hypot(ox, oz);
            if (l > 0) { ox /= l; oz /= l; }
            // Beside an explored area a few unseen chunks easily look like a trail.
            if (strip && edges) strip = unvisited >= 3 && (between(goal, ox, oz, 2, 2) || between(goal, ox, oz, 4, 2));
            out.add(new Exit(goal, cells, strip, edge > 0, length, unvisited, holes, ox, oz));
        }
        return out;
    }

    /** Is it still a trail a few chunks before the exit, and not the corner of an explored area? */
    boolean narrow(Exit e) {
        return between(e.goal(), e.ox(), e.oz(), 0, 0) && between(e.goal(), e.ox(), e.oz(), 5, 1);
    }

    /** Nothing as big as an explored area on the way to the exit. */
    boolean slim(Exit e) {
        List<Integer> p = path(e.goal());
        for (int back = 4; back <= 12; back += 4) if (inside(p.get(Math.max(0, p.size() - 1 - back))) >= 165) return false;
        return true;
    }

    /** A bit after where the way to an exit leaves what we followed. */
    int leaves(Exit e) {
        List<Integer> p = path(e.goal());
        int at = p.size() - 1;
        while (at > 0 && !visited(p.get(at))) at--;
        return p.get(Math.min(p.size() - 1, at + 7));
    }

    /** Trail cells around a cell that we have not followed. */
    int fresh(int from, int radius) {
        int n = 0, fx = from % N, fz = from / N;
        for (int dz = -radius; dz <= radius; dz++) for (int dx = -radius; dx <= radius; dx++) {
            int x = fx + dx, z = fz + dz;
            if (x >= 0 && z >= 0 && x < N && z < N && kind[z * N + x] == 2 && !visited(z * N + x)) n++;
        }
        return n;
    }

    /** Does a trail up to 25 chunks wide lead to the exit? One side of it is enough, since we may not see the other. */
    boolean broadBranch(Exit e) {
        return e.cells() >= 6 && fresh(e.goal(), 7) >= 40 && (between(e.goal(), e.ox(), e.oz(), 4, 1, 52, 26) || between(e.goal(), e.ox(), e.oz(), 7, 1, 52, 26));
    }

    /** How wide the trail is here: the shortest way across it from new chunks to new chunks, or 99 when we don't see both sides. */
    double width(double px, double pz) {
        double min = 99;
        for (int k = 0; k < 8; k++) {
            double dx = Math.cos(k * Math.PI / 8), dz = Math.sin(k * Math.PI / 8), a = side(px, pz, dx, dz, 16);
            if (a < 16) {
                double b = side(px, pz, -dx, -dz, 16);
                if (b < 16) min = Math.min(min, a + b);
            }
        }
        return min;
    }

    /** A few chunks in a thin line, never three wide: not enough to call it a trail. Our own old edge leaves such crumbs. */
    boolean thin(Piece p) {
        if (p.cells() >= 40) return false;
        for (int c : cells(p)) {
            int n = 0;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if (trail(at(x(c) + dx, z(c) + dz))) n++;
            if (n >= 8) return false;
        }
        return true;
    }

    /** The cells of a piece found by pieces(). */
    int[] cells(Piece p) {
        int l = label[p.nearest()];
        return java.util.stream.IntStream.range(0, CELLS).filter(i -> label[i] == l).toArray();
    }

    /** Chunks to the first new one in a direction, or the limit when there is none or it goes on unseen. */
    double side(double px, double pz, double dx, double dz, double limit) {
        for (double s = .5; s < limit; s += .5) {
            int i = at((int) Math.floor(px + dx * s), (int) Math.floor(pz + dz * s));
            if (i < 0 || kind[i] == 0) return limit;
            if (kind[i] == 1) return s;
        }
        return limit;
    }

    /** Is the trail at most 10 chunks wide some chunks before a cell, with new chunks on this many sides? */
    private boolean between(int cell, double ox, double oz, int back, int sides) { return between(cell, ox, oz, back, sides, 20, 12); }

    private boolean between(int cell, double ox, double oz, int back, int sides, int most, double reach) {
        double cx = x(cell) + .5 - ox * back, cz = z(cell) + .5 - oz * back;
        int run = 0;
        for (int side = -1; side <= 1; side += 2) for (double s = side < 0 ? 0 : .5; s < reach; s += .5) {
            int i = at((int) Math.floor(cx - oz * s * side), (int) Math.floor(cz + ox * s * side));
            if (!trail(i)) { if (!unseen(i)) sides--; break; }
            run++;
        }
        return run <= most && sides <= 0;
    }

    /** Are there new chunks close by on two opposite sides, as there are beside a trail? */
    boolean flanked(double px, double pz) {
        for (int k = 0; k < 8; k++) {
            double dx = Math.cos(k * Math.PI / 8), dz = Math.sin(k * Math.PI / 8);
            if (hitsNew(px, pz, dx, dz) && hitsNew(px, pz, -dx, -dz)) return true;
        }
        return false;
    }

    private boolean hitsNew(double px, double pz, double dx, double dz) {
        for (double s = .5; s < 7.5; s += .5) {
            int i = at((int) Math.floor(px + dx * s), (int) Math.floor(pz + dz * s));
            if (i < 0 || kind[i] == 0) return false;
            if (kind[i] == 1) return true;
        }
        return false;
    }

    /** Trail we know further than we look here goes on there too. */
    static boolean border(int i) { return i % N == 0 || i % N == N - 1 || i < N || i >= CELLS - N; }

    private boolean edgesOnly;
    private boolean open(int i) { return frontier(i, false) && (!edgesOnly || room[i] <= 2); }

    private boolean frontier(int i, boolean flanks) {
        return kind[i] == 2 && done[i] && (flanks ? (flags[i] & (Grid.BACK | Grid.DEAD)) == 0 : fresh(i)) && (touchesUnseen(i) || !flanks && border(i));
    }

    /** Trail cells within 8 steps of a cell. */
    private int inside(int from) {
        int n = 0, fx = from % N, fz = from / N;
        for (int dz = -8; dz <= 8; dz++) for (int dx = -8; dx <= 8; dx++) {
            int x = fx + dx, z = fz + dz;
            if (x >= 0 && z >= 0 && x < N && z < N && dx * dx + dz * dz <= 65 && kind[z * N + x] == 2) n++;
        }
        return n;
    }

    /** The unseen chunks next to the trail that lie most ahead of a point, or -1. Also where it was already followed. */
    int flank(double px, double pz, double dirX, double dirZ, double within) {
        int best = -1;
        double max = -1e9;
        for (int i = 0; i < CELLS; i++) {
            if (!frontier(i, true)) continue;
            double dx = x(i) + .5 - px, dz = z(i) + .5 - pz;
            if (dx * dx + dz * dz > within * within) continue;
            double v = dx * dirX + dz * dirZ - .5 * Math.abs(dx * dirZ - dz * dirX);
            if (v > max) { max = v; best = i; }
        }
        return best;
    }

    /** The middle of old chunks near a point that we never followed and that border on unseen ones, however few, or null. */
    double[] crumbs(double px, double pz, double within) {
        double sx = 0, sz = 0;
        int n = 0;
        for (int i = 0; i < CELLS; i++) {
            if (kind[i] < 2 || !fresh(i) || !touchesUnseen(i)) continue;
            double dx = x(i) + .5 - px, dz = z(i) + .5 - pz;
            if (dx * dx + dz * dz > within * within) continue;
            sx += x(i) + .5;
            sz += z(i) + .5;
            n++;
        }
        return n == 0 ? null : new double[]{sx / n, sz / n};
    }

    /** What lies behind the start and hangs on to the way we came from belongs to it too. */
    void spreadBack(double px, double pz, double dirX, double dirZ, double within) {
        int head = 0, tail = 0;
        for (int i = 0; i < CELLS; i++) if (kind[i] == 2 && (flags[i] & Grid.BACK) != 0) queue[tail++] = i;
        while (head < tail) {
            int c = queue[head++];
            for (int d = 0; d < 8; d++) {
                int n = step(c, d);
                if (n < 0 || kind[n] != 2 || (flags[n] & Grid.BACK) != 0) continue;
                double dx = x(n) + .5 - px, dz = z(n) + .5 - pz;
                if (dx * dirX + dz * dirZ > 0 || dx * dx + dz * dz > within * within) continue;
                flags[n] |= Grid.BACK;
                grid.flag(x(n), z(n), Grid.BACK);
                queue[tail++] = n;
            }
        }
    }

    /** The far end of trail we can see completely but have not followed, or -1. */
    int tail(double maxVisited) { return tail(maxVisited, 0, 0, 0, 0); }

    /** The same, but with a direction only what lies that way from a place. */
    int tail(double maxVisited, double x, double z, double dx, double dz) {
        int best = -1;
        float far = 0;
        for (int i = 0; i < CELLS; i++) {
            if (kind[i] != 2 || !done[i] || !fresh(i) || cost[i] <= far) continue;
            double tx = x(i) + .5 - x, tz = z(i) + .5 - z;
            if ((dx != 0 || dz != 0) && tx * dx + tz * dz < .8 * Math.hypot(tx, tz)) continue;
            int old = 0, left = 0;
            for (int p = i; p >= 0; p = parent[p]) if (visited(p)) old++; else left++;
            if (old <= maxVisited && left >= 3) { far = cost[i]; best = i; }
        }
        return best;
    }

    /** Marks the part of the trail lying behind as where we came from. Returns false if there is nothing ahead. */
    boolean splitBack(int from, double hx, double hz) {
        boolean[] behind = new boolean[CELLS];
        int ahead = 0;
        boolean open = false;
        for (int i = 0; i < CELLS; i++) {
            if (!done[i] || kind[i] != 2) continue;
            int root = i;
            while (parent[root] >= 0 && Math.max(Math.abs(root % N - from % N), Math.abs(root / N - from / N)) > 5) root = parent[root];
            behind[i] = (root % N - from % N) * hx + (root / N - from / N) * hz < 0;
            if (!behind[i] && Math.max(Math.abs(i % N - from % N), Math.abs(i / N - from / N)) > 4) ahead++;
            if (!behind[i] && touchesUnseen(i)) open = true;
        }
        if (ahead < 6 && !open) return false;
        for (int i = 0; i < CELLS; i++) if (behind[i]) { grid.flag(x(i), z(i), Grid.BACK); flags[i] |= Grid.BACK; }
        return true;
    }

    /** Pieces of trail we have not followed, seen from a point in chunks. */
    List<Piece> pieces(double px, double pz, int minCells) {
        label(true);
        int[] near = new int[labels + 1];
        double[] min = new double[labels + 1];
        boolean[] open = new boolean[labels + 1], joined = new boolean[labels + 1];
        int[][] box = new int[labels + 1][];
        Arrays.fill(min, Double.MAX_VALUE);
        for (int i = 0; i < CELLS; i++) {
            int l = label[i];
            if (l == 0) continue;
            double d = Math.hypot(x(i) + .5 - px, z(i) + .5 - pz);
            if (d < min[l]) { min[l] = d; near[l] = i; }
            if (!open[l] && (border(i) || touchesUnseen(i))) open[l] = true;
            int x = i % N, z = i / N;
            if (box[l] == null) box[l] = new int[]{x, x, z, z};
            else { int[] b = box[l]; b[0] = Math.min(b[0], x); b[1] = Math.max(b[1], x); b[2] = Math.min(b[2], z); b[3] = Math.max(b[3], z); }
            for (int d8 = 0; d8 < 8 && !joined[l]; d8++) {
                int n = step(i, d8);
                if (n >= 0 && kind[n] == 2 && !fresh(n)) joined[l] = true;
            }
        }
        List<Piece> out = new ArrayList<>();
        for (int l = 1; l <= labels; l++) {
            int extent = Math.max(box[l][1] - box[l][0], box[l][3] - box[l][2]) + 1;
            // What hangs on to the trail we followed and is completely known leads nowhere.
            if (sizes[l] >= minCells && extent >= 4 && (open[l] || !joined[l])) out.add(new Piece(near[l], min[l], sizes[l]));
        }
        return out;
    }
}
