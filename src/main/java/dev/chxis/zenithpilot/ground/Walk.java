package dev.chxis.zenithpilot.ground;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Short ways on foot: a few blocks over open ground, one up or down at a time. */
final class Walk {
    private static final int FAR = 14;
    /** Close enough to the middle of a block for standing on a pillar and for jumping. */
    static final double MIDDLE = 0.12;
    /** How many ticks of the current speed it still slides. */
    private static final double SLIDE = 2.2, SLIDE_IN_AIR = 5;

    private Walk() { }

    static boolean standable(Blocks b, Cell c) {
        return b.at(c.up(-1)).firm() && open(b, c) && open(b, c.up(1));
    }

    /** Not through a portal. */
    private static boolean open(Blocks b, Cell c) {
        Kind k = b.at(c);
        return k == Kind.AIR || k == Kind.PLANT;
    }

    /** The next step on the shortest way, the goal itself when already there, or null. */
    static Cell next(Blocks b, Cell from, Cell goal) {
        if (from.equals(goal)) return goal;
        if (from.distance(goal) > FAR || !standable(b, goal)) return null;
        // Backwards, so that the step before the start is what is wanted.
        Map<Cell, Cell> after = new HashMap<>();
        ArrayDeque<Cell> open = new ArrayDeque<>();
        after.put(goal, goal);
        open.add(goal);
        while (!open.isEmpty()) {
            Cell to = open.remove();
            for (Side s : Side.FLAT) for (int up = -1; up <= 1; up++) {
                Cell c = to.add(s.x, up, s.z);
                if (after.containsKey(c) || c.distance(goal) > FAR || !standable(b, c)) continue;
                if (up < 0 && !open(b, c.up(2)) || up > 0 && !open(b, to.up(2))) continue; // no room for the head on a step
                after.put(c, to);
                if (c.equals(from)) return to;
                open.add(c);
            }
        }
        return null;
    }

    static boolean inMiddle(Game g, Cell c) { return Math.hypot(c.middleX() - g.x(), c.middleZ() - g.z()) < MIDDLE; }

    /** Goes to the middle of a block right next to it, or of the one it is on. */
    static Act to(Game g, Cell c, Cell feet) {
        boolean air = !g.onGround();
        double slide = air ? SLIDE_IN_AIR : SLIDE;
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
        for (Side s : Side.FLAT) if (!b.at(c.to(s).up(-1)).firm()) return true;
        return false;
    }

    static boolean stands(Game g) { return g.y() - Math.floor(g.y() + 0.01) < 0.01 && g.at(feet(g).up(-1)).firm(); }

    /** The block it stands in. On an edge, the one that holds it. */
    static Cell feet(Game g) {
        Cell c = Cell.at(g.x(), g.y() + 0.01, g.z());
        if (g.at(c.up(-1)).firm() || !g.onGround()) return c;
        Cell best = c;
        double nearest = 1; // a bit more than an edge holds, because it only falls in the next tick
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Cell n = c.add(dx, 0, dz);
            double d = Math.max(Math.abs(n.middleX() - g.x()), Math.abs(n.middleZ() - g.z()));
            if (d < nearest && g.at(n.up(-1)).firm()) {
                nearest = d;
                best = n;
            }
        }
        return best;
    }
}
