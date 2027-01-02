package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import dev.chxis.zenithpilot.core.WorldMap.Seen;
import dev.chxis.zenithpilot.task.Legs.Shape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Plans a pattern around land that is already searched. One look at the map, used once, and never on the bot's thread.
 *
 * <p>The lines stay where they are and keep their order. Each one is there for the land half a gap to both sides.
 * <ul>
 * <li>A lane is flown from the first to the last place beside which a chunk was never seen, straight over what is known in between.
 *     Then it flies on until it is level with where the next lane with something left begins, and goes over to that one. So
 *     all turns are square, as always.
 * <li>A spiral can't turn earlier. It goes straight to the next place with something left when that is {@link #CLEAR} blocks shorter.
 * </ul>
 * A box is cut in two where a wide piece of known land lies in the middle and that is clearly shorter. When nothing of this is shorter
 * than all lanes, it flies all lanes, exactly as without this.
 *
 * <p>What the map can't tell yet counts as never seen. So the worst that can happen is flying too much.
 */
final class Skip {
    /** Blocks it flies past the last chunk, because land comes a little late. */
    private static final int MARGIN = 32;
    /** It begins to turn about that many blocks before the end of a lane. */
    private static final int TURN = 64;
    /** Getting onto a line again takes about 300 blocks more than the straight way. */
    static final int CLEAR = 1000;
    /** What one look reads at most, which is a box of 72,000 blocks each way. */
    private static final int SQUARES = 20_000;
    /** How far ahead it looks for the next piece, and how many blocks ahead it plans when there is no end. */
    private static final int LEGS = 400, AHEAD = 200_000;
    private static final int POINTS = 400;
    /** A box is cut at most so often, where known land is this many gaps wide, and when that saves this many blocks. */
    private static final int CUTS = 3, WIDE = 4, CUT = 5000;
    /** Places tried for one cut. */
    private static final int EDGES = 8;
    private static final int[] NOTHING = new int[32];

    /** Where something is left beside a line: along the lanes, or from the start of a side. */
    private record Left(double from, double to) { }

    /**
     * What to do on one leg.
     * @param leg   the one it is for
     * @param end   where it ends, along the lanes or from the start of a side
     * @param next  the lane or side to go to then, or -1 when nothing is left
     * @param turned whether lanes are turned from there on
     * @param entry blocks along the next side at which to begin with it, or NaN to go there as always
     */
    record Plan(long leg, double end, long next, boolean turned, double entry) {
        boolean jumps() { return !Double.isNaN(entry); }
    }

    /**
     * @param leg     the one it begins on
     * @param plan    for that leg, or null when it's only the way to the next lane
     * @param corners from the end of this leg on
     * @param after   blocks after this leg, or infinite
     * @param lanes   after this one
     * @param round   for a spiral: blocks after this leg until this round is done, and the next one. Otherwise NaN
     * @param goal    a round number of blocks that a spiral will have searched to every side, and the blocks after this leg until then
     * @param saved   the share of the way that is left out, in what it looked at
     * @param looked  lanes or sides of the whole pattern that it looked at
     * @param unread  squares of the map that couldn't be read yet
     */
    record Route(long leg, Plan plan, List<Vec2> corners, double after, long lanes, double[] round, double[] goal, double saved, long looked, int unread) { }

    private final Seen land;
    private final Map<Long, Optional<Left>> known = new HashMap<>();
    private final Map<Long, int[]> squares = new HashMap<>();
    private int unread;
    /** The square that was asked for last. */
    private int[] near;
    private int nearX, nearZ;

    Skip(Seen land) { this.land = land; }

    int unread() { return unread; }

    /**
     * A box as it is best begun from there. Flown as always when nothing is shorter. Where a wide piece of known land lies between
     * two others, it is cut in two, so that they are searched one after the other.
     * @return null when all of it is known
     */
    Legs start(Box box, Vec2 from, int gap) {
        Legs always = Legs.box(box, from, gap), one = always.copy();
        always.skip(true, 0);
        always.plain(true);
        one.skip(true, 0);
        if (!begin(one)) return null;
        double least = blocks(always);
        Legs best = always;
        double blocks = blocks(one);
        if (blocks < least) {
            best = one;
            least = blocks;
        }
        List<Box> parts = new ArrayList<>(List.of(box));
        for (int i = 0; i < CUTS; i++) {
            List<Box> next = cut(box, parts, from, gap, least);
            if (next == null) break;
            parts = next;
            best = parts(box, parts, from, gap);
            least = blocks(best);
        }
        return best;
    }

    /** One of the parts cut in two, where that is best. Null when it isn't clearly shorter. */
    private List<Box> cut(Box box, List<Box> parts, Vec2 from, int gap, double now) {
        List<Box> best = null;
        double least = now - Math.max(CUT, now * 0.05);
        for (Box one : parts) for (int at : edges(one, from, gap)) {
            boolean alongX = one.width() >= one.depth();
            List<Box> next = new ArrayList<>(parts);
            next.remove(one);
            next.add(alongX ? new Box(one.left(), one.top(), at - 1, one.bottom()) : new Box(one.left(), one.top(), one.right(), at - 1));
            next.add(alongX ? new Box(at, one.top(), one.right(), one.bottom()) : new Box(one.left(), at, one.right(), one.bottom()));
            Legs l = parts(box, next, from, gap);
            double blocks = l == null ? Double.MAX_VALUE : blocks(l);
            if (blocks >= least) continue;
            least = blocks;
            best = next;
        }
        return best;
    }

    /** Where wide known land begins or ends in the middle of most lanes. */
    private List<Integer> edges(Box box, Vec2 from, int gap) {
        boolean alongX = box.width() >= box.depth();
        int length = alongX ? box.width() : box.depth(), deep = alongX ? box.depth() : box.width(), lanes = Math.ceilDiv(deep, gap), wide = WIDE * gap;
        int[] votes = new int[length + 1];
        for (int lane = 0; lane < lanes; lane++) {
            int run = 0;
            for (int a = 0; a <= length; a++) {
                boolean known = a < length;
                for (int i = lane * gap; known && i < Math.min(deep, (lane + 1) * gap); i++) known = alongX ? has(box.left() + a, box.top() + i) : has(box.left() + i, box.top() + a);
                if (known) run++;
                else {
                    // What begins or ends at the edge of the box is no cut.
                    if (run >= wide && a - run > 0 && a < length) {
                        votes[a - run]++;
                        votes[a]++;
                    }
                    run = 0;
                }
            }
        }
        // Edges close to each other count as one.
        List<Integer> best = new ArrayList<>();
        int[] near = new int[length + 1];
        for (int a = 0; a <= length; a++) for (int i = Math.max(0, a - gap / 2); i <= Math.min(length, a + gap / 2); i++) near[a] += votes[i];
        while (best.size() < EDGES) {
            int most = 0;
            for (int a = 0; a <= length; a++) if (votes[a] > 0 && near[a] > near[most]) most = a;
            if (near[most] == 0) break;
            best.add((alongX ? box.left() : box.top()) + most);
            for (int i = Math.max(0, most - gap); i <= Math.min(length, most + gap); i++) near[i] = votes[i] = 0;
        }
        return best;
    }

    private boolean has(int x, int z) {
        if (near == null || x >> 5 != nearX || z >> 5 != nearZ) near = square(nearX = x >> 5, nearZ = z >> 5);
        return (near[z & 31] >> (x & 31) & 1) != 0;
    }

    private Legs parts(Box whole, List<Box> parts, Vec2 from, int gap) { return begun(Legs.parts(whole, parts, from, gap)); }

    /** That part, or the next one where something is left, or null. */
    Legs begun(Legs part) {
        for (Legs l = part; l != null; l = l.part(l.start())) {
            known.clear();
            if (begin(l)) return l;
        }
        return null;
    }

    /** What comes after a part of a box, or null. */
    Legs after(Legs part) { return begun(part.part(part.end())); }

    private double blocks(Legs box) {
        known.clear();
        Route r = route(box, 0);
        return box.start().distance(r.corners.getFirst()) + r.after;
    }

    /** Goes to the first lane of a box with something left. False when there is none, and then nothing changes. */
    boolean begin(Legs box) {
        Legs l = box.copy();
        while (left(l) == null) {
            if (l.last()) return false;
            l.step();
            l.step();
        }
        Left is = left(l);
        double at = box.along(0);
        boolean first = Math.abs(is.from - at) <= Math.abs(is.to - at);
        box.begin(l.leg(), first ? 1 : -1, first ? is.from : is.to);
        return true;
    }

    /** What to do on this leg, from there on. Null on the way from one lane to the next. */
    Plan plan(Legs l, double progress) {
        if (l.shape() == Shape.SPIRAL) return side(l, progress);
        return l.turning() ? null : lane(l, l.along(Math.max(0, progress)));
    }

    private Plan lane(Legs l, double at) {
        if (l.plain()) return new Plan(l.leg(), l.direction() > 0 ? l.far() : l.near(), l.last() ? -1 : l.leg() + 2, l.turned(), Double.NaN);
        Legs n = l.copy();
        Left is = left(l), then = null;
        long next = -1;
        for (int i = 0; then == null && !n.last() && (i < LEGS || n.shape() == Shape.BOX); i++) {
            n.step();
            n.step();
            then = left(n);
            next = n.leg();
        }
        // Without an end something always comes, and there it looks again.
        if (then == null && !n.last()) then = new Left(n.near(), n.far());
        int way = l.direction();
        double end = is == null ? at : way > 0 ? Math.max(at, is.to) : Math.min(at, is.from);
        if (then == null) return new Plan(l.leg(), end, -1, l.turned(), Double.NaN);
        // What is left of the next one may all lie further on, and then it goes on the same way there.
        double close = way > 0 ? then.from : then.to, far = way > 0 ? then.to : then.from;
        if ((close - end) * way >= 0) return new Plan(l.leg(), close, next, Legs.turnedFor(next, way), Double.NaN);
        return new Plan(l.leg(), way > 0 ? Math.max(end, far) : Math.min(end, far), next, Legs.turnedFor(next, -way), Double.NaN);
    }

    private Plan side(Legs l, double progress) {
        Left is = left(l), then = null;
        double at = Math.max(0, progress), end = Math.min(l.length(), is == null ? at : Math.max(at, is.to)), way = l.length() - end;
        Legs n = l.copy();
        for (int i = 0; i < LEGS; i++) {
            n.step();
            then = left(n);
            if (then != null) break;
            way += n.length();
        }
        double entry = then == null ? n.length() : then.from;
        if (then != null) way += entry;
        boolean jump = way - l.point(end).distance(n.point(entry)) > CLEAR;
        return jump ? new Plan(l.leg(), end, n.leg(), false, entry) : new Plan(l.leg(), l.length(), l.leg() + 1, false, Double.NaN);
    }

    /** The whole way from there on, or as far ahead as it looks. */
    Route route(Legs now, double progress) {
        Legs l = now.copy(), whole = now.copy();
        boolean spiral = l.shape() == Shape.SPIRAL, box = l.shape() == Shape.BOX, first = true;
        double sum = 0, before = Double.NaN, at = progress, goal = spiral ? l.goal() : Double.NaN, goalIn = Double.NaN;
        double[] round = {Double.NaN, Double.NaN};
        long lanes = 0, side = l.leg(), rounds = side / 4;
        Plan plan = null;
        List<Vec2> corners = new ArrayList<>();
        while (true) {
            Plan p = plan(l, at);
            if (first) plan = p;
            double left = p != null && p.jumps() ? p.end - at : 0;
            if (p != null && !spiral) l.trim(p.end);
            corners.add(p != null && p.jumps() ? l.point(p.end) : l.end());
            sum += p != null && p.jumps() ? left : l.left(at);
            if (first) before = sum;
            first = false;
            if (p != null && p.next < 0) {
                Legs part = after(l);
                if (part == null) break;
                sum += l.end().distance(part.start());
                corners.add(part.start());
                l = part;
                at = 0;
                lanes++;
                continue;
            }
            if (!box && sum > AHEAD) break;
            if (p == null) l.next();
            else if (!spiral) l.over(p.next, p.turned);
            else if (p.jumps()) {
                Vec2 from = l.point(p.end);
                l.jump(p.next, 0);
                sum += from.distance(l.point(p.entry));
                corners.add(l.point(p.entry));
            } else l.next();
            at = p != null && p.jumps() ? p.entry : 0;
            if (spiral || p == null) lanes++;
            if (spiral) {
                // The sum is up to where this side begins, which is close enough.
                for (int i = 0; i < 2; i++) if (Double.isNaN(round[i]) && l.leg() / 4 > rounds + i) round[i] = sum - before - (i == 0 ? 0 : round[0]);
                if (Double.isNaN(goalIn) && l.reach() >= goal) goalIn = sum - before;
            }
        }
        long looked = (spiral ? l.leg() - side : (l.leg() - side) / 2) + 1;
        double natural = whole(whole, progress, l.leg(), box), saved = natural <= 0 ? 0 : Math.max(0, 1 - sum / natural);
        // Beyond that it goes on as if nothing was known there.
        for (int i = 0; !box && i < 100_000 && (corners.size() < POINTS || spiral && (Double.isNaN(goalIn) || Double.isNaN(round[1]))); i++) {
            l.next();
            if (corners.size() < POINTS) corners.add(l.end());
            if (!spiral) continue;
            for (int k = 0; k < 2; k++) if (Double.isNaN(round[k]) && l.leg() / 4 > rounds + k) round[k] = sum - before - (k == 0 ? 0 : round[0]);
            if (Double.isNaN(goalIn) && l.reach() >= goal) goalIn = sum - before;
            sum += l.length();
        }
        return new Route(now.leg(), plan, corners, box ? sum - before : Double.POSITIVE_INFINITY, lanes, round, new double[]{goal, goalIn}, saved, looked, unread);
    }

    /** Blocks without leaving anything out, up to the end of that leg, or to the end of the box. */
    private static double whole(Legs l, double progress, long to, boolean box) {
        double sum = -Math.max(0, progress);
        if (l.shape() != Shape.SPIRAL && !l.turning()) l.trim(l.direction() > 0 ? l.far() : l.near());
        for (; box ? !l.last() : l.leg() < to; l.step()) sum += l.length();
        return sum + l.length();
    }

    /** What is left beside a line, or null. */
    private Left left(Legs l) { return known.computeIfAbsent(l.leg(), k -> Optional.ofNullable(look(l))).orElse(null); }

    private Left look(Legs l) {
        if (l.shape() == Shape.SPIRAL) {
            double half = l.gap() * 8.0, length = l.length();
            return look(l.start(), l.end(), length, -half, length + half, -half, half, 0, length, 0);
        }
        double half = l.laneGap() * 8.0, s = l.beside();
        boolean box = l.shape() == Shape.BOX;
        Vec2 from = l.place(0, s), to = l.place(1000, s), side = l.place(0, s + 1000);
        // Across grows to the right of the lanes or to the left, and a box ends there.
        boolean right = (side.x() - from.x()) * (to.z() - from.z()) - (side.z() - from.z()) * (to.x() - from.x()) < 0;
        double c1 = box ? Math.max(-half, -s) : -half, c2 = box ? Math.min(half, l.boxDepth() - s) : half;
        return look(from, to, 1000, box ? 0 : l.near() - half, box ? l.boxLength() : l.far() + half, right ? c1 : -c2, right ? c2 : -c1, l.near(), l.far(), box ? l.laneGap() : 0);
    }

    /**
     * @param a1     the land along the line, counted from its start, to a2
     * @param c1     the land across it, to the right of it, to c2
     * @param near   where the line may begin, and far where it may end
     * @param corner the gap in chunks for a box, or 0. Which of its corners a flight sees depends on where it turns, so for those it goes
     *               a little further out than near and far
     */
    private Left look(Vec2 start, Vec2 end, double length, double a1, double a2, double c1, double c2, double near, double far, int corner) {
        double ux = (end.x() - start.x()) / length, uz = (end.z() - start.z()) / length, vx = -uz, vz = ux;
        // Half a chunk as seen along the line. It's the same across it. A hair less, or the next chunk counts as well.
        double half = 8 * (Math.abs(ux) + Math.abs(uz)), edge = half - 0.01;
        double west = Double.MAX_VALUE, north = west, east = -west, south = -west;
        for (double a : new double[]{a1, a2}) for (double c : new double[]{c1, c2}) {
            double x = start.x() + ux * a + vx * c, z = start.z() + uz * a + vz * c;
            west = Math.min(west, x);
            east = Math.max(east, x);
            north = Math.min(north, z);
            south = Math.max(south, z);
        }
        int x1 = chunk(west), x2 = chunk(east), z1 = chunk(north), z2 = chunk(south);
        double from = Double.POSITIVE_INFINITY, to = Double.NEGATIVE_INFINITY, first = from, last = to;
        for (int sz = z1 >> 5; sz <= z2 >> 5; sz++) for (int sx = x1 >> 5; sx <= x2 >> 5; sx++) {
            int[] rows = square(sx, sz);
            int left = Math.max(x1 - (sx << 5), 0), right = Math.min(x2 - (sx << 5), 31), mask = -1 << left & -1 >>> 31 - right;
            for (int row = Math.max(z1 - (sz << 5), 0); row <= Math.min(z2 - (sz << 5), 31); row++) {
                for (int bits = ~rows[row] & mask; bits != 0; bits &= bits - 1) {
                    double dx = ((sx << 5) + Integer.numberOfTrailingZeros(bits)) * 16 + 8 - start.x(), dz = ((sz << 5) + row) * 16 + 8 - start.z();
                    double a = dx * ux + dz * uz, c = dx * vx + dz * vz;
                    if (a + edge <= a1 || a - edge >= a2 || c + edge <= c1 || c - edge >= c2) continue;
                    from = Math.min(from, a - half);
                    to = Math.max(to, a + half);
                    if (corner == 0) continue;
                    if (a < near) first = Math.min(first, a + sees(corner, Math.abs(c)) - TURN);
                    if (a > far) last = Math.max(last, a - sees(corner, Math.abs(c)) + TURN);
                }
            }
        }
        if (to < from) return null;
        return new Left(Math.min(first, Math.clamp(from - MARGIN, near, far)), Math.max(last, Math.clamp(to + MARGIN, near, far)));
    }

    private static int chunk(double v) { return (int) Math.floor(v / 16); }

    /**
     * Blocks ahead that a chunk so far to the side is still seen. The server cuts the corners of what it sends, and the gap is
     * never wider than what is seen, or the land in between was left out anyway.
     */
    private static double sees(int gap, double beside) {
        int view = gap / 2 - 1, x = Math.max(0, (int) Math.ceil(beside / 16) - 2), square = view * view - x * x;
        return square <= 0 ? 0 : (Math.ceil(Math.sqrt(square)) - 1 + 2) * 16 - 8;
    }

    private int[] square(int x, int z) {
        long at = (long) x << 32 | z & 0xffffffffL;
        int[] rows = squares.get(at);
        if (rows != null) return rows;
        rows = squares.size() < SQUARES ? land.square(x, z) : NOTHING;
        if (rows == null) {
            unread++;
            rows = NOTHING;
        }
        squares.put(at, rows);
        return rows;
    }
}
