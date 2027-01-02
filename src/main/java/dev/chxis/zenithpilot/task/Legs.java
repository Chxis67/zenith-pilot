package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import dev.chxis.stashfinder.flight.Heading;
import dev.chxis.stashfinder.flight.Pattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A pattern of straight legs, worked out one leg at a time so the gap can change underway without leaving holes or
 * starting over. Positions are kept as blocks along the first direction (a) and to its side (s). Saved as JSON.
 *
 * <p>A lane is taken to see half a gap to each side.
 */
final class Legs {
    enum Shape { SPIRAL, LANES, BOX }

    /** Lanes in a box stop this much later than half a gap before the edge, because turning starts before the corner. */
    private static final int TURN = 64;

    private Shape shape;
    private double x, z, yaw;
    private boolean right;
    private int gap;
    private long leg;
    /** The current leg. */
    private double a, s, toA, toS;
    /** Spiral: how far out the last line on each side is, and the gap it was flown with. */
    private double[] out = new double[4];
    private int[] seen = new int[4];
    /** Lanes: where they start and end, and the gap of the last one. */
    private double near, far;
    private int laneGap;
    /** Box: its size along the lanes and across them. */
    private double length, depth;
    /** Box from Chxis Tools: how much closer to the far edge its last lane is than here. */
    private double shifted;
    /** Leaves out what is already searched, as {@link Skip} plans it. Off for everything from before there was that. */
    private boolean skip;
    /** Lanes go the other way round since some were left out. */
    private boolean turned;
    /** Only with skip: lanes or sides begun, and blocks flown before this leg. */
    private long count;
    private double sum;
    /** Only with skip, for a box: blocks after this leg and lanes after this one, as they were when someone looked at the map. -1 before that. */
    private double rest = -1;
    private long more;
    /** Flown as always, because leaving something out doesn't make it shorter. */
    private boolean plain;
    /** A box that is searched in parts: all of it, the parts that come later and those that are done. West, north, east and south in chunks. */
    private int[] whole;
    private List<int[]> later, done;

    private Legs() { }

    private Legs(Shape shape, double x, double z, double yaw, boolean right, int gap) {
        this.shape = shape;
        this.x = x;
        this.z = z;
        this.yaw = yaw;
        this.right = right;
        this.gap = laneGap = gap;
        Arrays.fill(seen, gap);
    }

    static Legs spiral(Vec2 start, double yaw, int gap) {
        Legs l = new Legs(Shape.SPIRAL, start.x(), start.z(), yaw, true, gap);
        l.aim();
        return l;
    }

    static Legs lanes(Vec2 start, double yaw, int gap, double length) {
        Legs l = new Legs(Shape.LANES, start.x(), start.z(), yaw, true, gap);
        l.far = length;
        l.aim();
        return l;
    }

    /** Lanes along the longer side, from the corner closest to the player. */
    static Legs box(Box box, Vec2 player, int gap) {
        double x1 = box.left() * 16.0, x2 = (box.right() + 1) * 16.0, z1 = box.top() * 16.0, z2 = (box.bottom() + 1) * 16.0;
        boolean west = player.x() < (x1 + x2) / 2, north = player.z() < (z1 + z2) / 2, alongX = box.width() >= box.depth();
        double yaw = alongX ? west ? -90 : 90 : north ? 0 : 180;
        Legs l = new Legs(Shape.BOX, west ? x1 : x2, north ? z1 : z2, yaw, alongX == (west == north), gap);
        l.length = Math.max(box.width(), box.depth()) * 16.0;
        l.depth = Math.min(box.width(), box.depth()) * 16.0;
        l.ends();
        l.a = l.near;
        l.s = Math.min(gap * 8.0, l.depth / 2);
        l.aim();
        return l;
    }

    /**
     * A pattern from Chxis Tools at the same leg, with every line where it was.
     *
     * @param box the area for a box, otherwise null
     * @return null when the lines wouldn't be the same
     */
    static Legs of(Pattern p, Box box, long leg) {
        double yaw = switch (p.first()) { case SOUTH -> 0; case WEST -> 90; case NORTH -> 180; case EAST -> -90; };
        Shape shape = switch (p.kind()) { case SPIRAL -> Shape.SPIRAL; case BACK_AND_FORTH -> Shape.LANES; case BOX -> Shape.BOX; };
        Legs l = new Legs(shape, p.start().x(), p.start().z(), yaw, p.right(), p.gapChunks());
        l.far = p.laneLength();
        if (box != null) {
            // The corner it began in is behind the first direction and away from the side the lanes go to.
            Heading first = p.first(), side = p.heading(1);
            l.x = (first.dx + side.dx > 0 ? box.left() : box.right() + 1) * 16.0;
            l.z = (first.dz + side.dz > 0 ? box.top() : box.bottom() + 1) * 16.0;
            l.length = (first.dx != 0 ? box.width() : box.depth()) * 16.0;
            l.depth = (first.dx != 0 ? box.depth() : box.width()) * 16.0;
            l.ends();
            l.a = l.near;
            // Its lanes lie in the middle of the box, as far from one edge as from the other.
            l.s = Math.abs((p.start().x() - l.x) * side.dx + (p.start().z() - l.z) * side.dz);
            l.shifted = l.gap * 8.0 - l.s;
        }
        l.aim();
        if (!l.start().equals(p.start())) return null;
        while (l.leg < leg) if (!l.next()) {
            l.leaveBox();
            l.next();
        }
        return l.start().distance(p.corner(leg)) < 0.01 && l.end().distance(p.corner(leg + 1)) < 0.01 ? l : null;
    }

    private void ends() {
        near = Math.max(0, Math.min(length, gap * 16.0) / 2 - TURN);
        far = length - near;
    }

    /** Where the current leg goes. */
    private void aim() {
        int way = way();
        toA = a;
        toS = s;
        if (shape == Shape.SPIRAL) {
            double line = out[way] + (seen[way] + gap) * 8.0;
            switch (way) {
                case 0 -> toA = line;
                case 1 -> toS = line;
                case 2 -> toA = -line;
                default -> toS = -line;
            }
        } else if (way == 0) toA = far;
        else if (way == 2) toA = near;
        else {
            toS = s + (laneGap + gap) * 8.0;
            // The last lane goes no further out than it has to.
            if (shape == Shape.BOX) toS = Math.min(toS, Math.max(depth - gap * 8.0 + shifted, s + laneGap * 8.0));
        }
        // It may begin right at its end.
        if (skip && shape != Shape.SPIRAL && way % 2 == 0) trim(toA);
    }

    private int way() { return (int) ((leg + (turned ? 2 : 0)) % 4); }

    /** Goes to the next leg. False, and nothing changes, when the box is done. */
    boolean next() {
        if (last()) return false;
        if (skip) {
            if (shape == Shape.SPIRAL || leg % 2 == 1) count++;
            sum += length();
        }
        step();
        return true;
    }

    /** To the next one in the order without anything left out. */
    void step() {
        if (shape == Shape.SPIRAL) {
            int way = (int) (leg % 4);
            out[way] = Math.abs(way % 2 == 0 ? toA : toS);
            seen[way] = gap;
        } else if (leg % 2 == 1) laneGap = gap;
        a = toA;
        s = toS;
        leg++;
        aim();
    }

    /** Whether nothing of the box is left after this leg. */
    boolean last() { return shape == Shape.BOX && leg % 2 == 0 && s + laneGap * 8.0 >= depth - 0.5; }

    /** Goes on with lanes beside the box. */
    void leaveBox() { if (shape == Shape.BOX) shape = Shape.LANES; }

    /** The box is done, and the next lane is the first one beside it. */
    void passBox() {
        if (!skip || last()) {
            leaveBox();
            next();
            sum = 0;
            return;
        }
        Legs l = copy();
        while (!l.last()) l.step();
        over(l.leg + 2, turnedFor(l.leg + 2, -direction()));
        // As without this, what comes beside it counts from there on.
        sum = 0;
    }

    /** The first lane beside a box that was searched in parts, or null for any other. */
    Legs beside(Vec2 from) {
        if (whole == null) return null;
        Legs l = box(box(whole), from, gap);
        while (!l.last()) l.step();
        l.leaveBox();
        l.step();
        l.step();
        l.skip = skip;
        l.count = count + 1;
        return l;
    }

    // Leaving out what is already searched

    boolean skips() { return skip; }

    /** @param flown blocks until now. What was left out already stays left out when it's turned off */
    void skip(boolean on, double flown) {
        if (on == skip) return;
        if (on) {
            count = lane();
            sum = flown;
        }
        skip = on;
        plain = false;
        if (!on && shape != Shape.SPIRAL && leg % 2 == 0) aim();
    }

    /** Which way a lane goes: 1 from where the first one begins, -1 back to there. */
    int direction() { return way() == 0 ? 1 : -1; }
    boolean turned() { return turned; }
    /** Whether lanes have to be turned for this one to go that way. */
    static boolean turnedFor(long lane, int direction) { return direction > 0 != (lane % 4 == 0); }

    double rest() { return rest; }
    long more() { return more; }
    void rest(double blocks, long lanes) {
        rest = blocks;
        more = lanes;
    }

    boolean plain() { return plain; }
    void plain(boolean on) { plain = on; }

    private static Box box(int[] b) { return new Box(b[0], b[1], b[2], b[3]); }
    private static int[] numbers(Box b) { return new int[]{b.left(), b.top(), b.right(), b.bottom()}; }

    /** The box that it searches now, which can be a part of a bigger one. */
    Box area() {
        double[] c = corners(0, 0, length, depth);
        return Box.of((int) Math.round(Math.min(c[0], c[4]) / 16), (int) Math.round(Math.min(c[1], c[5]) / 16), (int) Math.round(Math.max(c[0], c[4]) / 16) - 1, (int) Math.round(Math.max(c[1], c[5]) / 16) - 1);
    }

    /** All of the box, also when this is a part of it. */
    Box all() { return whole == null ? area() : box(whole); }

    /** A box, searched part by part. The first one comes with {@link #part}. */
    static Legs parts(Box whole, List<Box> parts, Vec2 from, int gap) {
        Legs l = box(whole, from, gap);
        l.skip = true;
        // Not a part itself, so nothing is flown with this one.
        l.count = 0;
        l.whole = numbers(whole);
        l.done = List.of();
        l.later = parts.stream().map(Legs::numbers).toList();
        return l.part(from);
    }

    /** The part of the box that begins closest to there, or null when none is left. It counts on from this one. */
    Legs part(Vec2 from) {
        if (later == null || later.isEmpty()) return null;
        int[] next = null;
        Legs l = null;
        for (int[] one : later) {
            Legs n = box(box(one), from, gap);
            if (l != null && n.start().distance(from) >= l.start().distance(from)) continue;
            next = one;
            l = n;
        }
        int[] is = next;
        l.skip = true;
        l.whole = whole;
        l.later = later.stream().filter(o -> o != is).toList();
        l.done = new ArrayList<>(done);
        if (count > 0) l.done.add(numbers(area()));
        l.count = count + 1;
        l.sum = sum;
        l.rest = rest;
        l.more = more;
        return l;
    }

    /** Begins a box with a later lane. */
    void begin(long lane, int direction, double from) {
        while (leg < lane) step();
        turned = turnedFor(lane, direction);
        a = from;
        aim();
    }

    /** This lane ends there, and always a little after its start. */
    void trim(double to) { toA = direction() > 0 ? Math.max(a + 1, to) : Math.min(a - 1, to); }

    /** From the end of this lane straight to another one further on, beside the box when it has no more. */
    void over(long lane, boolean turned) {
        double from = s, at = toA;
        sum += length();
        while (leg < lane - 1) {
            if (last()) leaveBox();
            step();
        }
        this.turned = turned;
        a = toA = at;
        s = from;
    }

    /** A spiral goes on with another side further on. */
    void jump(long side, double flown) {
        sum += flown;
        count++;
        while (leg < side) step();
    }

    /** Blocks along the lanes, and across them from the first one's side. */
    double along(double progress) { return a + direction() * progress; }
    double beside() { return s; }
    double near() { return near; }
    double far() { return far; }
    int laneGap() { return laneGap; }
    double boxLength() { return length; }
    double boxDepth() { return depth; }
    Vec2 place(double along, double across) { return at(along, across); }

    /** The line being flown keeps its place. What comes after it gets the new gap. */
    void setGap(int chunks, double progress) {
        double oldA = toA, oldS = toS;
        gap = chunks;
        shifted = 0;
        if (shape == Shape.BOX) ends();
        aim();
        // Already past the new corner, or the leg turned around.
        if (length() < progress || (toA - a) * (oldA - a) < 0 || length() == 0) {
            toA = oldA;
            toS = oldS;
        }
    }

    Shape shape() { return shape; }
    int gap() { return gap; }
    long leg() { return leg; }
    /** Counted from 1. A spiral's legs are all lanes. */
    long lane() { return skip ? count : shape == Shape.SPIRAL ? leg + 1 : leg / 2 + 1; }
    double length() { return Math.abs(toA - a) + Math.abs(toS - s); }

    Vec2 start() { return at(a, s); }
    Vec2 end() { return at(toA, toS); }

    /** Blocks along the current leg. Negative before it, more than the length after it. */
    double progress(Vec2 p) {
        Vec2 from = start(), to = end();
        double l = length();
        return ((p.x() - from.x()) * (to.x() - from.x()) + (p.z() - from.z()) * (to.z() - from.z())) / l;
    }

    /** A point on the line of the current leg, also beyond its ends. */
    Vec2 point(double progress) {
        double f = progress / length();
        return at(a + (toA - a) * f, s + (toS - s) * f);
    }

    /** Turns the first direction and its side into the world. */
    private Vec2 at(double a, double s) {
        double r = Math.toRadians(yaw), sin = round(Math.sin(r)), cos = round(Math.cos(r)), side = right ? s : -s;
        return new Vec2(x - sin * a - cos * side, z + cos * a - sin * side);
    }

    /** Exactly 0 or 1 for the four main directions. */
    private static double round(double v) { return Math.abs(v - Math.rint(v)) < 1e-9 ? Math.rint(v) : v; }

    /** How much of the box is searched, from 0 to 1. */
    double share(double progress) {
        double lane = laneGap * 16.0, before = s - lane / 2, now = leg % 2 == 0 ? lane * clamp(progress / length()) : lane;
        return clamp((before + now) / depth);
    }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }

    /** Blocks to fly after the current leg. Only a box ends. */
    double after() {
        if (shape != Shape.BOX) return Double.POSITIVE_INFINITY;
        Legs l = copy();
        double sum = 0;
        while (l.next()) sum += l.length();
        return sum;
    }

    /** How many lanes there are. Only a box has a last one. */
    long lanes() {
        if (shape != Shape.BOX) return 0;
        Legs l = copy();
        while (l.next()) { }
        return l.lane();
    }

    /** Lanes flown to their end. */
    long lanesDone() { return shape == Shape.SPIRAL || leg % 2 == 0 ? lane() - 1 : lane(); }
    /** Blocks, or 0 for a spiral, where each is longer than the last. */
    double laneLength() { return shape == Shape.SPIRAL ? 0 : far - near; }
    /** The middle of a spiral, where lanes begin, or a corner of the box. */
    Vec2 origin() { return new Vec2(x, z); }
    /** Blocks left of the current leg. */
    double left(double progress) { return Math.max(0, length() - Math.max(0, progress)); }
    /** On the way from one lane to the next. */
    boolean turning() { return shape != Shape.SPIRAL && leg % 2 == 1; }

    /** Blocks of a lane and the way to the next one, which the last lane of a box doesn't have. */
    double laneAndTurn() { return turning() ? far - near + length() : length() + (last() ? 0 : Math.abs(copyAfter().toS - s)); }

    private Legs copyAfter() {
        Legs l = copy();
        l.next();
        return l;
    }

    /** Blocks after this leg until all four sides of this round are flown. */
    private double restOfRound() {
        double sum = 0;
        for (Legs l = copy(); l.leg % 4 != 3; sum += l.length()) l.next();
        return sum;
    }

    /** Blocks of all four sides of the round that it is on. Each is longer than the one before. */
    double round() {
        int way = (int) (leg % 4);
        double sum = length() + restOfRound();
        // What the third side was before this round is no longer kept once that is flown, but it follows from the gap.
        if (way > 0) sum += out[0] + out[2] - (way == 3 ? seen[2] * 16.0 : 0);
        if (way > 1) sum += out[1] + out[3];
        if (way > 2) sum += out[0] + out[2];
        return sum;
    }

    double roundLeft(double progress) { return left(progress) + restOfRound(); }

    double nextRound() {
        Legs l = copy();
        do l.next(); while (l.leg % 4 != 0);
        return l.round();
    }

    /** How far from the middle a spiral has searched, on the side where that is least. */
    double reach() {
        int side = (int) ((leg + 3) % 4);
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) least = Math.min(least, out[i] + (i == side ? -seen[i] : seen[i]) * 8.0);
        return least;
    }

    /** The next round number of blocks that a spiral will have searched to every side. */
    double goal() {
        double goal = 1000, now = reach();
        for (int i = 0; goal <= now; i++) goal *= i % 3 == 1 ? 2.5 : 2;
        return goal;
    }

    /** The next of 1000, 2000, 5000, 10,000 and so on that a spiral will have searched to every side, and the blocks to fly for that after this leg. */
    double[] further() {
        double goal = goal();
        Legs l = copy();
        double sum = 0;
        for (int i = 0; i < 100_000; i++) {
            l.next();
            if (l.reach() >= goal) return new double[]{goal, sum};
            sum += l.length();
        }
        return new double[]{Double.NaN, Double.NaN};
    }

    /** Blocks flown before this leg, or NaN when the gap has changed underway or it began as a box, because then that isn't kept. */
    double flown() {
        if (skip) return sum;
        if (besideBox()) return Double.NaN;
        Legs l = new Legs(shape, x, z, yaw, right, gap);
        l.far = far;
        l.length = length;
        l.depth = depth;
        l.shifted = shifted;
        if (shape == Shape.BOX) {
            l.ends();
            l.a = l.near;
            l.s = shifted != 0 ? gap * 8.0 - shifted : Math.min(gap * 8.0, depth / 2);
        }
        l.aim();
        double sum = 0;
        while (l.leg < leg) {
            sum += l.length();
            if (!l.next()) return Double.NaN;
        }
        return l.laneGap == laneGap && l.start().distance(start()) < 0.01 && l.end().distance(end()) < 0.01 ? sum : Double.NaN;
    }

    /** About how many blocks of it are flown, also when the gap has changed. Lanes beside a box that is done only count from there on. */
    double flownAbout(double progress) {
        double now = length() - left(progress), lane = far - near;
        if (skip) return sum + now;
        if (besideBox()) return s <= depth ? 0 : (Math.floor((s - depth) / (laneGap * 16.0)) + (turning() ? 1 : 0)) * lane + now;
        double before = flown();
        return Double.isNaN(before) ? chunks(progress) * 16 / gap : before + now;
    }

    /** Whether the other one has the same lines and is not further along them. Only when that is certain. */
    boolean covers(double progress, Legs o, double its) {
        if (shape != o.shape || x != o.x || z != o.z || yaw != o.yaw || right != o.right || gap != o.gap) return false;
        if (near != o.near || far != o.far || length != o.length || depth != o.depth || shifted != o.shifted) return false;
        if (skip != o.skip) return false;
        // Where a lane ends depends on what was known then.
        if (skip) return leg != o.leg ? leg > o.leg && sum >= o.sum : a == o.a && s == o.s && toS == o.toS && turned == o.turned && Arrays.equals(out, o.out) && Arrays.equals(seen, o.seen) && progress >= its;
        if (leg != o.leg) return leg > o.leg && !Double.isNaN(flown()) && !Double.isNaN(o.flown());
        return a == o.a && s == o.s && toA == o.toA && toS == o.toS && laneGap == o.laneGap && Arrays.equals(out, o.out) && Arrays.equals(seen, o.seen) && progress >= its;
    }

    /** Chunks that are searched. */
    double chunks(double progress) {
        if (skip) return flownAbout(progress) / 16 * gap;
        double sum = 0;
        for (double[] p : searched(progress)) sum += Math.hypot(p[2] - p[0], p[3] - p[1]) * Math.hypot(p[4] - p[2], p[5] - p[3]);
        return sum / 256;
    }

    /** Lanes that go on after a box that is done. */
    boolean besideBox() { return shape == Shape.LANES && length > 0; }

    /** The corners of the box as x, z pairs. */
    double[] outline() { return whole == null ? corners(0, 0, length, depth) : corners(whole); }

    private static double[] corners(int[] box) {
        double west = box[0] * 16, north = box[1] * 16, east = (box[2] + 1) * 16, south = (box[3] + 1) * 16;
        return new double[]{west, north, east, north, east, south, west, south};
    }

    /** What is searched so far, each as four corners: everything up to the line being flown, and that line up to here. */
    List<double[]> searched(double progress) {
        List<double[]> l = new ArrayList<>();
        if (done != null) for (int[] one : done) l.add(corners(one));
        int way = way();
        double part = clamp(progress / length()), nowA = a + (toA - a) * part, nowS = s + (toS - s) * part;
        if (shape == Shape.SPIRAL) {
            // The line being flown lies on the side that the leg before this one reached, so that side is only searched up to it.
            int side = (way + 3) % 4;
            double[] to = new double[4];
            for (int i = 0; i < 4; i++) to[i] = out[i] + (i == side ? -seen[i] : seen[i]) * 8.0;
            add(l, -to[2], -to[3], to[0], to[1]);
            double half = seen[side] * 8.0;
            add(l, Math.min(a, nowA) - half, Math.min(s, nowS) - half, Math.max(a, nowA) + half, Math.max(s, nowS) + half);
            return l;
        }
        boolean box = length > 0;
        double lane = laneGap * 16.0, before = s - lane / 2, from = box ? 0 : near - laneGap * 8.0, to = box ? length : far + laneGap * 8.0;
        double end = shape == Shape.BOX ? Math.min(depth, before + lane) : before + lane;
        add(l, from, box ? 0 : -seen[0] * 8.0, to, before);
        if (way % 2 == 1) add(l, from, before, to, end);
        // What is left out at its ends is known already.
        else if (skip) add(l, way == 0 ? from : nowA, before, way == 0 ? nowA : to, end);
        // The same part of the lane as in share, so the two always fit together.
        else if (part > 0) add(l, way == 0 ? from : to - part * (to - from), before, way == 0 ? from + part * (to - from) : to, end);
        return l;
    }

    private void add(List<double[]> to, double a1, double s1, double a2, double s2) { if (a2 > a1 && s2 > s1) to.add(corners(a1, s1, a2, s2)); }

    private double[] corners(double a1, double s1, double a2, double s2) {
        Vec2 p = at(a1, s1), q = at(a2, s1), r = at(a2, s2), t = at(a1, s2);
        return new double[]{p.x(), p.z(), q.x(), q.z(), r.x(), r.z(), t.x(), t.z()};
    }

    /** Chunks across what a spiral has searched. */
    long across() { return Math.round((out[1] + out[3]) / 16) + gap; }

    Legs copy() {
        Legs l = new Legs(shape, x, z, yaw, right, gap);
        l.leg = leg;
        l.a = a; l.s = s; l.toA = toA; l.toS = toS;
        l.out = out.clone();
        l.seen = seen.clone();
        l.near = near; l.far = far; l.laneGap = laneGap; l.length = length; l.depth = depth; l.shifted = shifted;
        l.skip = skip; l.turned = turned; l.count = count; l.sum = sum; l.rest = rest; l.more = more;
        l.plain = plain; l.whole = whole; l.later = later; l.done = done;
        return l;
    }

    private static boolean valid(List<int[]> boxes) { return boxes != null && boxes.stream().allMatch(b -> b != null && b.length == 4); }

    /** Whether this came whole from a file. */
    boolean valid() {
        return shape != null && gap > 0 && laneGap > 0 && leg >= 0 && out != null && out.length == 4 && seen != null && seen.length == 4
                && Double.isFinite(x + z + yaw + a + s + toA + toS + near + far + depth + shifted + sum + rest) && count >= 0 && length() > 0
                && (whole == null || whole.length == 4 && valid(later) && valid(done))
                && (shape != Shape.BOX || depth > 0 && length > 0);
    }
}
