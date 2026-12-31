package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.nether.NetherFlight.Now;
import dev.chxis.zenithpilot.nether.NetherFlight.Shooter;

import java.util.ArrayList;
import java.util.List;

/** Where it is safe to stand still in the air: not in sight of anything that shoots, and not where something hit us before. */
final class Cover {
    /** Blocks more than they shoot from, as they come nearer and the news of them is late. */
    private static final double SPARE = 5;
    /** A place something hit us in stays bad for so many blocks around and so long. */
    private static final double HIT_NEAR = 24;
    private static final int HIT_LASTS = 12000, HITS_KEPT = 16;
    /** The places it looks at: cells to each side, every so many, and how long one it found is good for. */
    private static final int WIDE = 9, EVERY = 3, HIGH = 2, LOOK_EVERY = 20;
    /** Room around a place to circle in, and what makes a line of sight as thin as an arrow. */
    private static final double ROOM = 2.5, THIN = -0.28;

    /** Closer than this above open lava it doesn't stand when it can go higher, nor this near to its edge. A fireball knocks it in from there. */
    private static final int LOW = 10, KNOCKED = 4;

    private final Land land;
    private final List<double[]> hits = new ArrayList<>();
    private List<Shooter> shooters = List.of();
    private double[] place;
    private int lookedAt = -99;

    Cover(Land land) { this.land = land; }

    void shooters(List<Shooter> all) { shooters = all; }

    /** Something hit us here. */
    void hit(Now now, int ticks) {
        if (hits.size() == HITS_KEPT) hits.removeFirst();
        hits.add(new double[]{now.x(), now.y(), now.z(), ticks + HIT_LASTS});
        lookedAt = -99;
    }

    /** Whether it is low over open lava, or right beside such a place. */
    boolean low(double x, double y, double z) {
        for (int i = 0; i < 5; i++) if (land.overLava(x + (i == 1 ? KNOCKED : i == 2 ? -KNOCKED : 0), y, z + (i == 3 ? KNOCKED : i == 4 ? -KNOCKED : 0), LOW) < LOW) return true;
        return false;
    }

    /** Whether something can shoot at this place, or did. */
    boolean exposed(double x, double y, double z, int ticks) {
        for (double[] h : hits) if (h[3] > ticks && far(h[0], h[1], h[2], x, y, z) < HIT_NEAR) return true;
        return inSight(x, y, z);
    }

    boolean inSight(double x, double y, double z) {
        for (Shooter s : shooters) if (far(s.x(), s.y(), s.z(), x, y, z) < s.range() + SPARE && land.sees(s.x(), s.y(), s.z(), x, y, z, THIN)) return true;
        return false;
    }

    /**
     * A place near by that it gets to in a straight line and where it can wait, best where it can stand still, or null.
     * @param within x, z and how far from there it may be, or null
     */
    double[] place(Now now, int ticks, double[] within) {
        if (ticks - lookedAt < LOOK_EVERY) return place;
        lookedAt = ticks;
        int cx = RouteSearch.cell(now.x()), cy = RouteSearch.cell(now.y()), cz = RouteSearch.cell(now.z());
        double most = Double.NEGATIVE_INFINITY;
        place = null;
        for (int dz = -WIDE; dz <= WIDE; dz += EVERY) for (int dx = -WIDE; dx <= WIDE; dx += EVERY) {
            var c = land.seen(cx + dx >> 2, cz + dz >> 2);
            if (c == null) continue;
            for (int y = 9 + (cy & 1); y < 30; y += HIGH) {
                if ((c.free[(cz + dz & 3) * 4 + (cx + dx & 3)] >>> y & 1) == 0) continue;
                double px = RouteSearch.middle(cx + dx), py = RouteSearch.level(y), pz = RouteSearch.middle(cz + dz);
                if (within != null && Math.hypot(px - within[0], pz - within[1]) > within[2]) continue;
                // Far from whatever shoots, high up, and not far to go.
                double good = py * 0.2 - far(now.x(), now.y(), now.z(), px, py, pz) * 0.3;
                for (Shooter s : shooters) good += Math.min(0, far(s.x(), s.y(), s.z(), px, py, pz) - s.range() - SPARE);
                for (double[] h : hits) if (h[3] > ticks) good += Math.min(0, far(h[0], h[1], h[2], px, py, pz) - HIT_NEAR);
                if (good + 40 <= most || !land.clear(px, py, pz, ROOM) || !land.sees(now.x(), now.y(), now.z(), px, py, pz, 0.2)) continue;
                if (!exposed(px, py, pz, ticks)) good += land.atEdge(px, pz) ? 40 : 20;
                if (low(px, py, pz)) good -= 30;
                if (good <= most) continue;
                most = good;
                place = new double[]{px, py, pz};
            }
        }
        return place;
    }

    private static double far(double ax, double ay, double az, double bx, double by, double bz) {
        double x = ax - bx, y = ay - by, z = az - bz;
        return Math.sqrt(x * x + y * y + z * z);
    }
}
