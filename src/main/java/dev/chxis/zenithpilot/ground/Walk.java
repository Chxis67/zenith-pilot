package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Short ways on foot: a few blocks over open ground, one up or down at a time. */
public final class Walk {
    /** Farther than what a frame is given up for, or it couldn't get back to one that it still has. */
    private static final int FAR = 20, OUT = 4;
    /** Close enough to the middle of a block for standing on a pillar and for jumping. */
    static final double MIDDLE = 0.12;
    /** How many ticks of the current speed it still slides. */
    private static final double SLIDE = 2.2, SLIDE_IN_AIR = 5, SLIDE_ON_ICE = 9.2;

    private Walk() { }

    static boolean standable(Blocks b, Cell c) { return holds(b, c.up(-1)) && open(b, c) && open(b, c.up(1)); }

    /** Sand and gravel only with something below. Otherwise one change beside them is enough, and they come down with it. */
    static boolean holds(Blocks b, Cell on) { return b.at(on).floor() && (!DigUp.loose(b.at(on)) || b.at(on.up(-1)).full() || b.at(on.up(-1)) == Kind.PART); }

    /** Not through a portal. */
    private static boolean open(Blocks b, Cell c) {
        Kind k = b.at(c);
        return k == Kind.AIR || k == Kind.PLANT;
    }

    /** The next step on the shortest way, the goal itself when already there, or null. */
    static Cell next(Blocks b, Cell from, Cell goal) {
        if (from.equals(goal)) return goal;
        var after = after(b, from, goal, FAR, c -> true);
        return after == null ? null : after.get(from);
    }

    /** All of it, with both ends, or null. */
    static List<Cell> way(Blocks b, Cell from, Cell goal, int far, Predicate<Cell> good) {
        var after = after(b, from, goal, far, good);
        if (after == null) return null;
        List<Cell> all = new ArrayList<>(List.of(from));
        while (!all.getLast().equals(goal)) all.add(after.get(all.getLast()));
        return List.copyOf(all);
    }

    /** What comes after each place on the way to the goal, or null when there is no way. */
    private static Map<Cell, Cell> after(Blocks b, Cell from, Cell goal, int far, Predicate<Cell> good) {
        if (from.distance(goal) > far || !standable(b, goal)) return null;
        // Backwards, so that the step before the start is what is wanted.
        Map<Cell, Cell> after = new HashMap<>();
        ArrayDeque<Cell> open = new ArrayDeque<>();
        after.put(goal, goal);
        open.add(goal);
        if (from.equals(goal)) return after;
        while (!open.isEmpty()) {
            Cell to = open.remove();
            for (Side s : Side.FLAT) for (int up = -1; up <= 1; up++) {
                Cell c = to.add(s.x, up, s.z);
                if (after.containsKey(c) || c.distance(goal) > far || !standable(b, c) || !good.test(c)) continue;
                if (up < 0 && !open(b, c.up(2)) || up > 0 && !open(b, to.up(2))) continue; // no room for the head on a step
                after.put(c, to);
                if (c.equals(from)) return after;
                open.add(c);
            }
        }
        return null;
    }

    /** The place below an edge beside it, for getting down from a frame that something threw it onto, or null. That costs two health at most. */
    static Cell off(Blocks b, Cell feet) {
        for (int down = 2; down <= Frame.HIGH; down++) for (Side s : Side.FLAT) {
            Cell beside = feet.to(s), to = beside.up(-down);
            boolean free = standable(b, to) && open(b, beside.up(1));
            for (int i = 0; i < down && free; i++) free = open(b, beside.up(-i));
            if (free) return to;
        }
        return null;
    }

    /** Where someone in a portal can step to, or the place itself when it isn't one. */
    static List<Cell> exits(Blocks b, Cell feet) {
        if (b.at(feet) != Kind.PORTAL) return standable(b, feet) ? List.of(feet) : List.of();
        List<Cell> all = new ArrayList<>();
        for (int up = 0; up >= -1; up--) for (Side s : Side.FLAT) {
            Cell c = feet.to(s).up(up);
            if (b.at(feet.to(s)) != Kind.PORTAL && standable(b, c) && open(b, c.up(1 - up))) all.add(c);
        }
        // Up only when there is nothing else. On the way back down it slides a bit, so there must be nothing bad behind the portal.
        if (all.isEmpty()) for (Side s : Side.FLAT) {
            Cell c = feet.to(s).up(1);
            if (b.at(feet.to(s)) != Kind.PORTAL && standable(b, c) && b.at(feet.up(2)).free() && !bad(b.at(feet.to(s.opposite())))) all.add(c);
        }
        return all;
    }

    /** Every place that can be walked to, the nearest first. */
    static List<Cell> around(Blocks b, List<Cell> from, int steps) {
        List<Cell> all = new ArrayList<>(from);
        Set<Cell> known = new HashSet<>(from);
        for (int i = 0, end = all.size(); steps > 0 && i < end; steps--, end = all.size()) for (; i < end; i++) {
            Cell c = all.get(i);
            for (Side s : Side.FLAT) for (int up = -1; up <= 1; up++) {
                Cell to = c.add(s.x, up, s.z);
                if (known.contains(to) || to.distance(from.getFirst()) > FAR || !standable(b, to)) continue;
                if (up > 0 && !open(b, c.up(2)) || up < 0 && !open(b, to.up(2))) continue;
                known.add(to);
                all.add(to);
            }
        }
        return all;
    }

    /** How many free blocks hang together around one, up to a number that is enough. */
    static int space(Blocks b, Cell from, int reach, int enough) {
        Set<Cell> known = new HashSet<>();
        ArrayDeque<Cell> next = new ArrayDeque<>();
        if (!b.at(from).free()) return 0;
        known.add(from);
        next.add(from);
        while (!next.isEmpty() && known.size() < enough) {
            Cell c = next.remove();
            for (Side s : Side.values()) {
                Cell to = c.to(s);
                if (Math.abs(to.x() - from.x()) > reach || Math.abs(to.y() - from.y()) > reach || Math.abs(to.z() - from.z()) > reach) continue;
                if (b.at(to).free() && known.add(to)) next.add(to);
            }
        }
        return known.size();
    }

    private static boolean bad(Kind k) { return k == Kind.LAVA || k == Kind.FIRE || k == Kind.WATER; }

    /** Whether it touches something to get out of. Standing on an edge can reach into the next block. */
    public static boolean inTrouble(Game g) {
        for (int i = 0; i < 4; i++) {
            Cell c = Cell.at(g.x() + (i < 2 ? -0.29 : 0.29), g.y() + 0.01, g.z() + (i % 2 == 0 ? -0.29 : 0.29));
            if (bad(g.at(c)) || bad(g.at(c.up(1)))) return true;
        }
        return false;
    }

    /** One tick on the way out of lava, fire or water, to the nearest place that is best away from it, or null when there is none. */
    public static Act out(Game g) {
        Cell feet = at(g, g.x(), g.y(), g.z()), best = null;
        double least = Double.POSITIVE_INFINITY;
        for (int dx = -OUT; dx <= OUT; dx++) for (int dz = -OUT; dz <= OUT; dz++) for (int dy = -1; dy <= 1; dy++) {
            Cell c = feet.add(dx, dy, dz);
            if (!standable(g, c)) continue;
            double cost = Math.hypot(c.middleX() - g.x(), c.middleZ() - g.z()) + Math.abs(dy);
            for (Side s : Side.FLAT) if (bad(g.at(c.to(s)))) cost += 1.5; // it may flow on
            if (cost >= least || !straight(g, feet, c)) continue;
            least = cost;
            best = c;
        }
        if (best == null) return null;
        float yaw = (float) Math.toDegrees(Math.atan2(-(best.middleX() - g.x()), best.middleZ() - g.z()));
        boolean swims = g.at(feet) == Kind.LAVA || g.at(feet) == Kind.WATER;
        return new Act(yaw, 0, true, swims || best.y() > feet.y(), false, null);
    }

    private static boolean straight(Game g, Cell from, Cell to) {
        for (int i = 1; i < 2 * OUT; i++) {
            double t = i / (2.0 * OUT);
            Cell c = Cell.at(g.x() + (to.middleX() - g.x()) * t, Math.max(from.y(), to.y()), g.z() + (to.middleZ() - g.z()) * t);
            for (int up = 0; up < 2; up++) if (!g.at(c.up(up)).free() && !bad(g.at(c.up(up)))) return false;
        }
        return true;
    }

    static boolean inMiddle(Game g, Cell c) { return Math.hypot(c.middleX() - g.x(), c.middleZ() - g.z()) < MIDDLE; }

    /** Goes to the middle of a block right next to it, or of the one it is on. */
    static Act to(Game g, Cell c, Cell feet) {
        boolean air = !g.onGround();
        double slide = air ? SLIDE_IN_AIR : g.at(feet.up(-1)) == Kind.ICE ? SLIDE_ON_ICE : SLIDE;
        double dx = c.middleX() - g.x() - g.vx() * slide, dz = c.middleZ() - g.z() - g.vz() * slide, d = Math.hypot(dx, dz);
        boolean up = c.y() > feet.y() && !air;
        // Straight at it, or a corner could catch on the block beside it.
        if (up && !inLine(g, c, feet)) return to(g, feet, feet);
        if (d < 0.05) return Act.still(g);
        boolean down = c.y() < feet.y();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        // Sneaking doesn't fall off an edge, and is slow enough for stopping in the middle.
        boolean sneak = !air && !up && !down && (d < 0.5 || narrow(g, feet) || narrow(g, c));
        return new Act(yaw, 20, true, up, sneak, null);
    }

    private static boolean inLine(Game g, Cell c, Cell feet) { return (c.x() == feet.x() ? Math.abs(c.middleX() - g.x()) : Math.abs(c.middleZ() - g.z())) < MIDDLE; }

    private static boolean narrow(Blocks b, Cell c) {
        for (Side s : Side.FLAT) if (!b.at(c.to(s).up(-1)).floor()) return true;
        return false;
    }

    public static boolean middle(Game g, Cell c) { return inMiddle(g, c); }

    /** Straight to a block close by, when a hit has pushed it away from there. */
    public static Act back(Game g, Cell to) { return to(g, to, feet(g)); }

    /** The block in which someone's feet are who stands there. On soul sand that is the one above it, although they are a bit lower. */
    public static Cell at(Blocks b, double x, double y, double z) {
        Cell c = Cell.at(x, y + 0.01, z);
        return b.at(c) == Kind.LOW ? c.up(1) : c;
    }

    static boolean stands(Game g) {
        Kind on = g.at(feet(g).up(-1));
        return on == Kind.LOW || on.floor() && g.y() - Math.floor(g.y() + 0.01) < 0.01;
    }

    /** The block it stands in. On an edge, the one that holds it. */
    public static Cell feet(Game g) {
        Cell c = at(g, g.x(), g.y(), g.z());
        // Higher than that it still stands on the edge of soul sand beside it.
        if (g.at(c.up(-1)).floor() && g.y() - c.y() < 0.5 || !g.onGround()) return c;
        Cell best = c;
        double nearest = 1; // a bit more than an edge holds, because it only falls in the next tick
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Cell n = c.add(dx, 0, dz);
            if (g.at(n) == Kind.LOW) n = n.up(1);
            double d = Math.max(Math.abs(n.middleX() - g.x()), Math.abs(n.middleZ() - g.z()));
            if (d < nearest && g.at(n.up(-1)).floor() && g.y() - n.y() < 0.5) {
                nearest = d;
                best = n;
            }
        }
        return best;
    }
}
