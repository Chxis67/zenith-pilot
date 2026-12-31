package dev.chxis.zenithpilot.ground;

/** Out of a lake of lava that has no shore right beside it: up to the top, and along it to the nearest one. */
public final class Swim {
    private static final int FAR = 28, UP = 16, AGAIN = 20;

    /** Blocks between two looks. Less than that means something is in the way. */
    private static final double MOVED = 0.2;

    private Cell shore;
    private int since = AGAIN;
    /** Where it swims while there is no shore in sight, and where it was at the last look. */
    private float heading = Float.NaN;
    private double lastX = Double.NaN, lastZ;

    public Act tick(Game g) {
        if (++since >= AGAIN || shore != null && !Walk.standable(g, shore)) {
            since = 0;
            shore = find(g);
            if (Float.isNaN(heading)) heading = g.yaw();
            else if (Math.hypot(g.x() - lastX, g.z() - lastZ) < MOVED) heading += 90;
            lastX = g.x();
            lastZ = g.z();
        }
        // The seas are wide, and staying in one place never ends.
        if (shore == null) return new Act(heading, 0, true, true, false, null);
        return new Act((float) Math.toDegrees(Math.atan2(-(shore.middleX() - g.x()), shore.middleZ() - g.z())), 0, true, true, false, null);
    }

    private static Cell find(Game g) {
        Cell feet = Cell.at(g.x(), g.y() + 0.01, g.z()), best = null;
        double least = Double.POSITIVE_INFINITY;
        for (int dx = -FAR; dx <= FAR; dx++) for (int dz = -FAR; dz <= FAR; dz++) {
            double d = Math.hypot(dx, dz);
            if (d >= least || d > FAR) continue;
            for (int dy = -1; dy <= UP; dy++) {
                Cell c = feet.add(dx, dy, dz);
                if (!Walk.standable(g, c) || !beside(g, c)) continue;
                double cost = d + wall(g, feet, c);
                if (cost >= least) continue;
                least = cost;
                best = c;
            }
        }
        return best;
    }

    /** Low enough above the lava to climb out there. */
    private static boolean beside(Blocks b, Cell c) {
        for (Side s : Side.FLAT) if (b.at(c.to(s).up(-1)) == Kind.LAVA && b.at(c.to(s)).free()) return true;
        return false;
    }

    /** It swims straight, so something in the way costs more than a detour to another shore. */
    private static double wall(Game g, Cell feet, Cell to) {
        int steps = (int) Math.ceil(Math.hypot(to.x() - feet.x(), to.z() - feet.z())), hits = 0;
        for (int i = 1; i < steps; i++) {
            Cell c = Cell.at(g.x() + (to.middleX() - g.x()) * i / steps, to.y() - 1, g.z() + (to.middleZ() - g.z()) * i / steps);
            if (g.at(c) != Kind.LAVA && !g.at(c).free()) hits++;
        }
        return 4 * hits;
    }
}
