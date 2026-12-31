package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Where it comes out in the nether there is always some room, but the way out of there can be too tight to fly. This measures
 * that once, and says whether it flies as usual, digs to a wide place close by, or goes back and builds elsewhere.
 */
public final class Hollow {
    // The limits. They come from one hollow it flew round in for three and a half minutes, one large cave that even
    // the ways two blocks wide didn't lead out of, and 42 other places that it got away from in 8 to 15 seconds. Every arrival is logged with these
    // numbers, so that they can be put right.
    /** Blocks across that count as wide, and how wide the way there has to be. */
    static final int ROOM = 7, WAY = 3;
    /** From this many blocks to the next wide place on it is narrow, and with no more than so many free blocks of height it is low. */
    static final int NARROW = 13, LOW = 4;
    /** The longest tunnel, and the longest that is better than just trying to fly. */
    static final int LONG = 12, SHORT = 4;
    /** So far from where it came out it has got away, and that may take so many ticks. */
    static final int AWAY = 30, TIME = 300;
    /** A wide place only counts when something as wide as {@link #WAY} gets this far away from there. */
    static final int GONE = 60;
    /** What it can just squeeze through. When not even that gets this far, it is shut in. With more room than this it isn't. */
    static final int LEAST = 2, OUT = 100, HUGE = 60_000;
    /** How often it goes back because of this in one trip. */
    public static final int BACKS = 2;

    /** Free blocks to stand in at the end of a tunnel, for the jump, and how far below that the wide place may begin. */
    private static final int JUMP = 4, BELOW = 3;
    /** Half as wide as what it looks at. */
    private static final int R = 34, N = 2 * R + 1;
    private static final int AROUND = 8, BESIDE = 4;
    private static final double DIG = 3, SLOW = 12;

    public enum Do { FLY, DIG, BACK }

    /** What only the game knows about a block. */
    public interface Facts {
        /** Of a fortress, a bastion or a base. */
        boolean built(Cell c);
        /** Takes much longer to dig than netherrack. */
        boolean slow(Cell c);
    }

    /**
     * @param way  the places it stands in one after the other, the first beside the portal
     * @param dug  steps of it that need digging
     * @param blocks to dig, with those above the end
     */
    public record Way(List<Cell> way, int dug, int blocks) {
        public Cell start() { return way.getFirst(); }
        public Cell end() { return way.getLast(); }
    }

    /**
     * @param high  free blocks above each other where it is highest
     * @param steps blocks to the next wide place from where it goes on, or -1 without one
     * @param shut  whether nothing leads out that is wide enough to fly through
     * @param way   to a wide place, or null
     * @param out   where to take off on that side of the portal, or null when there is no room for it
     */
    public record View(int high, int steps, boolean shut, Way way, Cell out) {
        /** The side that leads on goes before one that is only wide enough, and that before a hollow. */
        private boolean better(View o) {
            if ((out == null) != (o.out == null)) return out != null;
            if (shut != o.shut) return !shut;
            if (narrow() != o.narrow()) return !narrow();
            return steps >= 0 && o.steps < 0 || steps >= 0 && steps < o.steps || steps == o.steps && high > o.high;
        }

        public boolean narrow() { return steps < 0 || steps >= NARROW; }
        public boolean low() { return high <= LOW; }

        /** @param stuck whether it has tried to fly out already */
        public Do next(boolean stuck) {
            if (!stuck && !narrow()) return Do.FLY;
            if (stuck || low() || shut) return way != null ? Do.DIG : Do.BACK;
            return way != null && way.dug <= SHORT ? Do.DIG : Do.FLY;
        }

        @Override public String toString() {
            return high + " blocks high, " + (shut ? "shut in" : steps < 0 ? "no way to a wide place" : steps + " blocks to a wide place") + ", " + (way == null ? "no tunnel" : "tunnel " + way.dug + " long with " + way.blocks + " blocks");
        }
    }

    /** How the flight out of there goes. */
    public static final class Watch {
        private final Cell from;
        private int ticks;
        private boolean hit;

        public Watch(Cell from) { this.from = from; }
        public Cell from() { return from; }
        /** It flew into a wall. */
        public void hit() { hit = true; }
        /** Once per tick in the air. */
        public void tick() { ticks++; }
        public boolean away(double x, double y, double z) { return Math.hypot(Math.hypot(x - from.middleX(), z - from.middleZ()), y - from.y()) >= AWAY; }
        public boolean stuck() { return hit || ticks >= TIME; }
        public String why() { return hit ? "it flew into a wall" : "it didn't get out in " + TIME / 20 + " s"; }
    }

    private final Blocks b;
    private final Facts facts;
    private final Cell at;
    /** Free blocks in the box from the lowest corner up to each place. */
    private final int[] sums = new int[(N + 1) * (N + 1) * (N + 1)];
    private boolean loaded = true;
    /** Whether something gets away from there, as far as that is known, by its width. */
    private final Map<Integer, Map<Cell, Boolean>> leads = new HashMap<>();

    private Hollow(Blocks b, Facts facts, Cell at) {
        this.b = b;
        this.facts = facts;
        this.at = at;
        for (int y = 1; y <= N; y++) for (int z = 1; z <= N; z++) for (int x = 1, row = 0; x <= N; x++) {
            Kind k = b.at(at.x() + x - 1 - R, at.y() + y - 1 - R, at.z() + z - 1 - R);
            if (k == Kind.UNKNOWN) loaded = false;
            if (k == Kind.AIR || k == Kind.PLANT) row++;
            sums[sum(x, y, z)] = row + sums[sum(x, y - 1, z)] + sums[sum(x, y, z - 1)] - sums[sum(x, y - 1, z - 1)];
        }
    }

    /**
     * @param feet where it stands, mostly in the portal
     * @param digs whether it could dig
     * @param late whether it has waited long enough for the land around
     * @return null when that isn't here yet and would matter
     */
    public static View look(Blocks b, Facts facts, Cell feet, boolean digs, boolean late) {
        var h = new Hollow(b, facts, feet);
        View best = null;
        for (Cell c : Walk.exits(b, feet)) {
            View v = h.side(c);
            if (best == null || v.better(best)) best = v;
        }
        // Closed in. Whoever opens it looks again then.
        if (best == null) return new View(0, -1, true, null, null);
        if (!h.loaded && !late && best.narrow()) return null;
        return new View(best.high, best.steps, best.shut, digs ? h.dig() : null, best.out);
    }

    private static int sum(int x, int y, int z) { return (y * (N + 1) + z) * (N + 1) + x; }
    private static int cell(int x, int y, int z) { return (y * N + z) * N + x; }

    /** Whether a cube with this lowest corner is free. Counted from the corner of the box. */
    private boolean cube(int x, int y, int z, int w) {
        if (x < 0 || y < 0 || z < 0 || x + w > N || y + w > N || z + w > N) return false;
        int X = x + w, Y = y + w, Z = z + w;
        return sums[sum(X, Y, Z)] - sums[sum(x, Y, Z)] - sums[sum(X, y, Z)] - sums[sum(X, Y, z)] + sums[sum(x, y, Z)] + sums[sum(x, Y, z)] + sums[sum(X, y, z)] - sums[sum(x, y, z)] == w * w * w;
    }

    /** One side of the portal by itself. The frame can stand between a pocket and the way out. */
    private View side(Cell exit) {
        int x = exit.x() - at.x() + R, y = exit.y() - at.y() + R, z = exit.z() - at.z() + R;
        boolean[] seen = new boolean[N * N * N];
        var next = new ArrayDeque<int[]>();
        near(seen, next, x, y, z);
        int high = 0;
        while (!next.isEmpty()) {
            int[] p = next.remove();
            if (p[1] == y) {
                int n = 1;
                while (cube(p[0], y + n, p[2], 1)) n++;
                high = Math.max(high, n);
            }
            for (Side s : Side.values()) near(seen, next, p[0] + s.x, p[1] + s.y, p[2] + s.z);
        }
        int steps = steps(seen, x, y, z);
        return new View(high, steps, steps < 0 && shut(seen, x, y, z), null, Arrival.start(b, exit));
    }

    private void near(boolean[] seen, ArrayDeque<int[]> next, int x, int y, int z) {
        if (Math.abs(x - R) > AROUND || Math.abs(z - R) > AROUND || Math.abs(y - R) > AROUND || !cube(x, y, z, 1) || seen[cell(x, y, z)]) return;
        seen[cell(x, y, z)] = true;
        next.add(new int[]{x, y, z});
    }

    /** Blocks that something as wide as {@link #WAY} moves from beside the portal to the middle of a wide place. */
    private int steps(boolean[] seen, int x, int y, int z) {
        int[] far = new int[N * N * N];
        var next = new ArrayDeque<int[]>();
        for (int dx = -BESIDE; dx <= BESIDE; dx++) for (int dz = -BESIDE; dz <= BESIDE; dz++) for (int dy = 0; dy < 4; dy++) if (in(seen, x + dx, y + dy, z + dz)) go(far, next, x + dx, y + dy, z + dz, 1);
        int in = (ROOM - WAY) / 2;
        while (!next.isEmpty()) {
            int[] p = next.remove();
            int d = far[cell(p[0], p[1], p[2])];
            if (cube(p[0] - in, p[1] - in, p[2] - in, ROOM) && leads(p[0], p[1], p[2], WAY, GONE)) return d - 1;
            for (Side s : Side.values()) go(far, next, p[0] + s.x, p[1] + s.y, p[2] + s.z, d + 1);
        }
        return -1;
    }

    private static boolean in(boolean[] seen, int x, int y, int z) { return x >= 0 && y >= 0 && z >= 0 && x < N && y < N && z < N && seen[cell(x, y, z)]; }

    private void go(int[] far, ArrayDeque<int[]> next, int x, int y, int z, int d) {
        if (!cube(x, y, z, WAY) || far[cell(x, y, z)] != 0) return;
        far[cell(x, y, z)] = d;
        next.add(new int[]{x, y, z});
    }

    // ---- the tunnel ----

    private record Open(Cell c, Open from, double cost, int dug, int blocks) { }

    /** The easiest way with something to dig that ends beside a wide place, where there is room to jump. */
    private Way dig() {
        PriorityQueue<Open> open = new PriorityQueue<>((p, q) -> Double.compare(p.cost, q.cost));
        Map<Cell, Integer> done = new HashMap<>();
        for (Cell c : Walk.exits(b, at)) if (safe(c) && safe(c.up(1))) open.add(new Open(c, null, 0, 0, 0));
        while (!open.isEmpty()) {
            Open o = open.remove();
            // The same place again only with less dug so far, which may get further.
            if (done.getOrDefault(o.c, Integer.MAX_VALUE) <= o.dug) continue;
            done.put(o.c, o.dug);
            int more = o.from == null ? -1 : end(o.c);
            if (more >= 0) {
                List<Cell> all = new ArrayList<>();
                for (Open p = o; p != null; p = p.from) all.add(p.c);
                Collections.reverse(all);
                return new Way(List.copyOf(all), o.dug, o.blocks + more);
            }
            for (Side s : Side.FLAT) for (int up = -1; up <= 1; up++) {
                Cell to = o.c.to(s).up(up);
                if (Math.abs(to.x() - at.x()) > R - ROOM || Math.abs(to.z() - at.z()) > R - ROOM || Math.abs(to.y() - at.y()) > R - ROOM || !Walk.holds(b, to.up(-1))) continue;
                int blocks = 0;
                double cost = 1;
                boolean ok = true;
                for (Cell c : cells(o.c, to)) {
                    if (!safe(c) || !free(c) && !digs(c)) {
                        ok = false;
                        break;
                    }
                    if (free(c)) continue;
                    blocks++;
                    cost += facts.slow(c) ? SLOW : DIG;
                }
                int dug = o.dug + (blocks > 0 ? 1 : 0);
                if (ok && dug <= LONG) open.add(new Open(to, o, o.cost + cost, dug, o.blocks + blocks));
            }
        }
        return null;
    }

    /** What has to be free for this step, in the order in which it is dug. */
    static List<Cell> cells(Cell from, Cell to) {
        return to.y() > from.y() ? List.of(from.up(2), to.up(1), to) : to.y() < from.y() ? List.of(to.up(2), to.up(1), to) : List.of(to.up(1), to);
    }

    /** What has to be free at the end, for the jump. */
    static List<Cell> above(Cell end) { return List.of(end.up(2), end.up(JUMP - 1)); }

    /** Blocks to dig above it so that it can take off from there, or -1 when it can't. */
    private int end(Cell c) {
        int n = 0;
        for (Cell a : above(c)) {
            if (!safe(a) || !free(a) && !digs(a)) return -1;
            if (!free(a)) n++;
        }
        int x = c.x() - at.x() + R, y = c.y() - at.y() + R, z = c.z() - at.z() + R, half = ROOM / 2;
        for (Side s : Side.FLAT) for (int up = 0; up <= BELOW; up++) {
            int rx = s.x > 0 ? x + 1 : s.x < 0 ? x - ROOM : x - half, rz = s.z > 0 ? z + 1 : s.z < 0 ? z - ROOM : z - half;
            if (cube(rx, y - up, rz, ROOM) && leads(rx + (ROOM - WAY) / 2, y - up + (ROOM - WAY) / 2, rz + (ROOM - WAY) / 2, WAY, GONE)) return n;
        }
        return -1;
    }

    private boolean shut(boolean[] seen, int x, int y, int z) {
        for (int dx = -BESIDE; dx <= BESIDE; dx++) for (int dz = -BESIDE; dz <= BESIDE; dz++) for (int dy = 0; dy < 4; dy++)
            if (in(seen, x + dx, y + dy, z + dz) && cube(x + dx, y + dy, z + dz, LEAST) && leads(x + dx, y + dy, z + dz, LEAST, OUT)) return false;
        return true;
    }

    /** From this corner in the box. It looks further than that, first in the direction it is already furthest in. */
    private boolean leads(int x, int y, int z, int wide, int gone) {
        var known = leads.computeIfAbsent(wide, w -> new HashMap<>());
        Cell from = at.add(x - R, y - R, z - R);
        Boolean before = known.get(from);
        if (before != null) return before;
        PriorityQueue<Cell> next = new PriorityQueue<>((p, q) -> Double.compare(far(q), far(p)));
        List<Cell> all = new ArrayList<>();
        Map<Cell, Boolean> seen = new HashMap<>();
        next.add(from);
        seen.put(from, true);
        boolean out = false;
        while (!next.isEmpty() && !out) {
            Cell c = next.remove();
            all.add(c);
            before = known.get(c);
            if (out = before != null ? before : far(c) >= gone || all.size() >= HUGE) break;
            for (Side s : Side.values()) {
                Cell to = c.to(s);
                if (seen.containsKey(to)) continue;
                seen.put(to, true);
                Kind k = room(to, wide);
                // Whatever comes there is not known yet.
                if (k == Kind.UNKNOWN) out = true;
                if (k == Kind.AIR) next.add(to);
            }
        }
        for (Cell c : all) known.put(c, out);
        return out;
    }

    private double far(Cell c) { return Math.hypot(c.x() - at.x(), c.z() - at.z()); }

    /** Air when something that wide fits there. */
    private Kind room(Cell c, int wide) {
        for (int dy = 0; dy < wide; dy++) for (int dx = 0; dx < wide; dx++) for (int dz = 0; dz < wide; dz++) {
            Kind k = b.at(c.x() + dx, c.y() + dy, c.z() + dz);
            if (k != Kind.AIR && k != Kind.PLANT) return k == Kind.UNKNOWN ? k : Kind.GROUND;
        }
        return Kind.AIR;
    }

    private boolean free(Cell c) { return free(b, c); }
    private boolean digs(Cell c) { return digs(b, c) && !facts.built(c); }
    private boolean safe(Cell c) {
        if (!safe(b, c)) return false;
        for (Side s : Side.values()) if (facts.built(c.to(s))) return false;
        return true;
    }

    static boolean free(Blocks b, Cell c) { return b.at(c) == Kind.AIR || b.at(c) == Kind.PLANT; }

    static boolean digs(Blocks b, Cell c) {
        Kind k = b.at(c);
        return k == Kind.GROUND || k == Kind.BLOCK || k == Kind.LOW || k == Kind.SCRAP || DigUp.loose(k);
    }

    /** Neither the block nor what touches it burns, flows, isn't loaded, or falls with something on top. */
    static boolean safe(Blocks b, Cell c) {
        if (!calm(b, c)) return false;
        for (Side s : Side.values()) if (!calm(b, c.to(s))) return false;
        return true;
    }

    private static boolean calm(Blocks b, Cell c) {
        Kind k = b.at(c);
        return !hot(k) && k != Kind.UNKNOWN && (!DigUp.loose(k) || b.at(c.up(1)) == Kind.AIR || b.at(c.up(1)) == Kind.PLANT);
    }

    static boolean hot(Kind k) { return k == Kind.LAVA || k == Kind.WATER || k == Kind.FIRE; }

    // ---- landing again ----

    /** Where it could land to get back on foot to where it came out, the nearest first. */
    public static List<Cell> floors(Blocks b, Cell from) {
        List<Cell> all = new ArrayList<>();
        for (Cell c : Walk.around(b, List.of(from), 12)) {
            boolean good = true;
            for (int dx = -1; dx <= 1 && good; dx++) for (int dz = -1; dz <= 1 && good; dz++) {
                good = b.at(c.add(dx, -1, dz)).firm();
                for (int up = 0; up < 3 && good; up++) good = b.at(c.add(dx, up, dz)).free();
            }
            for (int dx = -2; dx <= 2 && good; dx++) for (int dz = -2; dz <= 2 && good; dz++) for (int dy = -1; dy <= 2 && good; dy++) good = !hot(b.at(c.add(dx, dy, dz)));
            if (good) all.add(c);
        }
        return all;
    }
}
