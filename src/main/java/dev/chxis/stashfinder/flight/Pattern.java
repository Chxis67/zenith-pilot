package dev.chxis.stashfinder.flight;

import dev.chxis.stashfinder.core.Vec2;

/**
 * An endless flight pattern made of straight legs numbered from 0. Everything is computed from the leg number.
 *
 * @param right spiral: clockwise. Back-and-forth: new lanes go to the right of the first direction.
 */
public record Pattern(Kind kind, Vec2 start, int gapChunks, long laneLength, Heading first, boolean right) {
    public enum Kind { SPIRAL, BACK_AND_FORTH, /** Back and forth over a {@link Box}. */ BOX }

    public double gap() { return gapChunks * 16.0; }

    public Heading heading(long leg) {
        int side = right ? 1 : -1;
        if (kind == Kind.SPIRAL) return first.turned(leg % 4 * side);
        return switch ((int) (leg % 4)) {
            case 0 -> first;
            case 2 -> first.turned(2);
            default -> first.turned(side);
        };
    }

    public double length(long leg) {
        if (kind == Kind.SPIRAL) return gap() * (leg / 2 + 1);
        return leg % 2 == 0 ? laneLength : gap();
    }

    /** Where a leg starts, which is also where the previous one ends. */
    public Vec2 corner(long leg) {
        long lanes = (leg + 1) / 2; // finished legs along the first direction
        long shifts = leg / 2;      // finished legs along the side direction
        double along;
        double sideways;
        if (kind == Kind.SPIRAL) {
            along = alternatingSum(lanes) * gap();
            sideways = alternatingSum(shifts) * gap();
        } else {
            along = lanes % 2 == 1 ? laneLength : 0;
            sideways = shifts * gap();
        }
        Heading side = first.turned(right ? 1 : -1);
        return new Vec2(start.x() + first.dx * along + side.dx * sideways,
                start.z() + first.dz * along + side.dz * sideways);
    }

    /** 1 - 2 + 3 - 4 ... up to n. */
    private static long alternatingSum(long n) { return n % 2 == 1 ? (n + 1) / 2 : -n / 2; }

    /** Blocks along the leg from its start. Negative before it, more than the length after it. */
    public double progress(long leg, Vec2 p) {
        Heading h = heading(leg);
        Vec2 c = corner(leg);
        return (p.x() - c.x()) * h.dx + (p.z() - c.z()) * h.dz;
    }

    /** Blocks of the pattern behind a spot on a leg. */
    double done(long leg, Vec2 spot) {
        double before;
        if (kind == Kind.SPIRAL) {
            double pairs = leg / 2; // two legs of each length: 1, 1, 2, 2, 3, 3 ... gaps
            before = gap() * (pairs * (pairs + 1) + (leg % 2 == 0 ? 0 : pairs + 1));
        } else {
            before = (leg + 1) / 2 * (double) laneLength + leg / 2 * gap();
        }
        return before + Math.max(0, Math.min(length(leg), progress(leg, spot)));
    }

    /** Point on the line of a leg, also beyond its ends. */
    public Vec2 point(long leg, double progress) {
        Heading h = heading(leg);
        Vec2 c = corner(leg);
        return new Vec2(c.x() + h.dx * progress, c.z() + h.dz * progress);
    }
}
