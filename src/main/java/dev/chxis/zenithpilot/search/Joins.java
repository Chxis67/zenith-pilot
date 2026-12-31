package dev.chxis.zenithpilot.search;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds which ways out could be the two ends of the same trail, with only unseen land between them. How well they fit is
 * the logarithm of how much more likely this is for one trail than for two that have nothing to do with each other.
 */
final class Joins {
    /** Chunks of unseen land between them, at most. */
    static final int FAR = 250;
    /** Unseen chunks ahead before a flight is the outermost one there. Lanes further apart than this hardly say anything about each other. */
    private static final int OUTERMOST = 130;
    /** How straight a trail stays from one flight to the next, in radians, and how much one turns that does turn. */
    private static final double STRAIGHT = Math.toRadians(5), TURNED = Math.toRadians(30), TURNS = 0.25;
    /** Chunks between two flights beside each other, about. */
    private static final double LANE = 80;
    private static final int AROUND = 256;
    /** Seen chunks it may touch on the way, where a flight saw a little more than beside it. If the trail were there, that would be the other end. */
    private static final int MOST_SEEN = 3;

    /** The way out of a crossing on one side. */
    record End(Crossing at, int side) {
        End other() { return new End(at, 1 - side); }
        double x() { return at.endX(side); }
        double z() { return at.endZ(side); }
    }

    /** @param offA how far the way there is from the direction seen at a, in radians */
    record Join(End a, End b, double offA, double offB, double fit) { }

    private Joins() { }

    /** @param near all crossings that lie close enough to be the other end, with this one among them. A join comes from one of its two ends only */
    static void of(Crossing one, List<Crossing> near, Land land, List<Join> into) {
        int around = 0;
        for (Crossing other : near) if (Math.hypot(other.x() - one.x(), other.z() - one.z()) < AROUND) around++;
        double beside = Math.max(1, around) * LANE / (Math.PI * AROUND * AROUND);
        for (Crossing other : near) {
            if (other.x() < one.x() || other.x() == one.x() && other.z() <= one.z()) continue;
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) if (one.open(i) && other.open(j)) {
                Join join = join(new End(one, i), new End(other, j), beside, land);
                if (join != null) into.add(join);
            }
        }
    }

    /** @param beside how many other trails there are for each chunk along a flight */
    private static Join join(End a, End b, double beside, Land land) {
        double x = b.x() - a.x(), z = b.z() - a.z(), far = Math.hypot(x, z);
        if (far > FAR || far < 4) return null;
        double offA = angle(x, z, a.at().outX(a.side()), a.at().outZ(a.side())), offB = angle(-x, -z, b.at().outX(b.side()), b.at().outZ(b.side()));
        if (offA > Math.PI / 2 || offB > Math.PI / 2) return null;
        double fit = Math.log(chance(offA, wide(a)) / far / beside) + Math.log(chance(offB, wide(b)) * Math.PI);
        if (Math.abs(a.at().wide() - b.at().wide()) > 4) fit -= Math.log(2);
        return fit > 0 && clear(land, a.x(), a.z(), x / far, z / far, a.at().wide(), far - b.at().wide()) ? new Join(a, b, offA, offB, fit) : null;
    }

    /** Whether nothing was ever seen where a trail goes on from here. */
    static boolean isOutermost(End end, Land land) {
        Crossing c = end.at();
        return c.open(end.side()) && clear(land, end.x(), end.z(), c.outX(end.side()), c.outZ(end.side()), c.wide(), OUTERMOST);
    }

    private static double wide(End end) { return Math.hypot(STRAIGHT, end.at().slack() / 1.5); }

    /** How likely a trail goes on this far from the direction we saw, for each radian. */
    static double chance(double off, double wide) { return (1 - TURNS) * normal(off, wide) + TURNS * normal(off, Math.hypot(wide, TURNED)); }

    private static double normal(double off, double wide) { return Math.exp(-off * off / 2 / wide / wide) / Math.sqrt(2 * Math.PI) / wide; }

    static double angle(double x, double z, double dx, double dz) { return Math.abs(Math.atan2(x * dz - z * dx, x * dx + z * dz)); }

    private static boolean clear(Land land, double x, double z, double dx, double dz, double from, double to) {
        int seen = 0;
        for (double s = from; s <= to; s++) {
            byte cell = land.at((int) Math.round(x + dx * s) - land.left, (int) Math.round(z + dz * s) - land.top);
            if (cell == Land.ANCIENT || cell != Land.UNSEEN && ++seen > MOST_SEEN) return false;
        }
        return true;
    }
}
