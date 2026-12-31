package dev.chxis.zenithpilot.nether;

import java.util.Arrays;

/**
 * Flies through where it is too narrow for Steer, which only looks for the next direction and turns back in front of each
 * bend. Here a whole row of directions is tried, a few ticks each, and the row that gets furthest along the way wins. It
 * counts on a rocket pushing all the time: with one we turn within two or three blocks, and without we would need ten.
 */
final class Bends {
    /** Ticks for each direction, how many of them, and how many rows go on to the next one. */
    private static final int HOLD = 3, DEEP = 8, KEPT = 14, TICKS = HOLD * DEEP;
    private static final double[] AHEAD = {1.5, 3, 5.5};
    private static final double[][] TURNED = {{0, 0}, {30, 0}, {-30, 0}, {0, 20}, {0, -20}};
    private static final int LOOKS = AHEAD.length * TURNED.length + 1, ALL = KEPT * LOOKS;
    private static final double[] MARGINS = {0.2, 0.02};
    /** Blocks it has to get further, and ticks a row kept from before still has to have. */
    private static final double WORTH = 6;
    private static final int LEFT = 9, AFTER = 9;

    private static final class Row {
        final Glide at = new Glide();
        final float[] yaw = new float[DEEP], pitch = new float[DEEP];
        int on;
        double got;

        void set(Row o) {
            at.set(o.at);
            System.arraycopy(o.yaw, 0, yaw, 0, DEEP);
            System.arraycopy(o.pitch, 0, pitch, 0, DEEP);
            on = o.on;
            got = o.got;
        }
    }

    private final Land land;
    private final Glide a = new Glide();
    private final Glide.Look look = new Glide.Look();
    private Row[] rows = rows(), next = rows();
    private final Row best = new Row();
    private int bestAt = TICKS;
    private double[][] way;
    private double[] along = new double[0];

    /** Where to look, when it found something. */
    float yaw, pitch;

    Bends(Land land) { this.land = land; }

    private static Row[] rows() {
        Row[] r = new Row[ALL];
        for (int i = 0; i < ALL; i++) r[i] = new Row();
        return r;
    }

    void forget() { bestAt = TICKS; }

    /**
     * @param pushedFor ticks the rocket burning now surely lasts
     * @param comesIn   ticks until the next one pushes
     */
    boolean find(Glide now, double[][] way, int at, int pushedFor, int comesIn) {
        this.way = way;
        if (along.length < way.length) along = new double[way.length * 2];
        along[0] = 0;
        for (int i = 1; i < way.length; i++) along[i] = along[i - 1] + distance(way[i - 1], way[i][0], way[i][1], way[i][2]);
        if (bestAt < TICKS && !still(now, pushedFor, comesIn)) bestAt = TICKS;
        if (bestAt % HOLD == 0 && (search(now, at, pushedFor, comesIn, MARGINS[0]) || bestAt > TICKS - LEFT && search(now, at, pushedFor, comesIn, MARGINS[1]))) bestAt = 0;
        if (bestAt >= TICKS) return false;
        yaw = best.yaw[bestAt / HOLD];
        pitch = best.pitch[bestAt / HOLD];
        bestAt++;
        return true;
    }

    /** Whether the row from before still works from where we really are. */
    private boolean still(Glide now, int pushedFor, int comesIn) {
        a.set(now);
        for (int t = bestAt; t < TICKS; t++) if (!step(a, look.at(best.yaw[t / HOLD], best.pitch[t / HOLD]), t - bestAt, pushedFor, comesIn, 0)) return false;
        return true;
    }

    private boolean step(Glide g, Glide.Look look, int t, int pushedFor, int comesIn, double margin) {
        double x = g.x, y = g.y, z = g.z;
        g.step(look);
        if (!land.clear(x, y, z, g.x, g.y, g.z, margin)) return false;
        if (t < pushedFor || t >= comesIn) g.push(look);
        return true;
    }

    private boolean search(Glide now, int at, int pushedFor, int comesIn, double margin) {
        rows[0].at.set(now);
        rows[0].on = at;
        double from = got(rows[0]);
        int n = 1;
        for (int deep = 0; deep < DEEP; deep++) {
            int found = 0;
            for (int i = 0; i < n; i++) for (int k = 0; k < LOOKS; k++) {
                Row r = next[found];
                r.set(rows[i]);
                aim(r, k);
                r.yaw[deep] = look.yaw;
                r.pitch[deep] = look.pitch;
                boolean free = true;
                for (int t = 0; t < HOLD && free; t++) free = step(r.at, look, deep * HOLD + t, pushedFor, comesIn, margin);
                if (!free) continue;
                r.got = got(r);
                found++;
            }
            if (found == 0) return false;
            n = keep(found);
        }
        for (int i = 0; i < n && rows[i].got >= from + WORTH; i++) if (goesOn(rows[i], pushedFor, comesIn)) {
            best.set(rows[i]);
            return true;
        }
        return false;
    }

    /** Whether one can fly on from its end. Later nothing better may be found, and then it is flown to the end. */
    private boolean goesOn(Row r, int pushedFor, int comesIn) {
        for (int k = LOOKS - 1; k >= 0; k--) {
            aim(r, k);
            a.set(r.at);
            boolean free = true;
            for (int t = 0; t < AFTER && free; t++) free = step(a, look, TICKS + t, pushedFor, comesIn, 0);
            if (free) return true;
        }
        return false;
    }

    private void aim(Row r, int k) {
        if (k == LOOKS - 1) {
            // Back, to brake.
            look.at(r.at.yaw() + 180, 0);
            return;
        }
        int i = r.on;
        double ahead = AHEAD[k / TURNED.length];
        while (i < way.length - 1 && distance(way[i], r.at.x, r.at.y, r.at.z) < ahead) i++;
        double x = way[i][0] - r.at.x, y = way[i][1] - r.at.y, z = way[i][2] - r.at.z;
        double[] turned = TURNED[k % TURNED.length];
        look.at(Math.toDegrees(Math.atan2(-x, z)) + turned[0], Math.max(-88, Math.min(88, -Math.toDegrees(Math.atan2(y, Math.sqrt(x * x + z * z))) + turned[1])));
    }

    /** How far along the way it is. */
    private double got(Row r) {
        double d = distance(way[r.on], r.at.x, r.at.y, r.at.z);
        for (int i = r.on + 1; i < Math.min(way.length, r.on + 5); i++) {
            double o = distance(way[i], r.at.x, r.at.y, r.at.z);
            if (o > d) continue;
            d = o;
            r.on = i;
        }
        return along[r.on] - d;
    }

    /** The best ones, but none that is about where a better one is and flies the same way. */
    private int keep(int found) {
        Arrays.sort(next, 0, found, (p, q) -> Double.compare(q.got, p.got));
        int n = 0;
        for (int i = 0; i < found && n < KEPT; i++) {
            Row r = next[i];
            boolean same = false;
            for (int k = 0; k < n && !same; k++) {
                Glide o = rows[k].at, g = r.at;
                same = Math.abs(o.x - g.x) + Math.abs(o.y - g.y) + Math.abs(o.z - g.z) < 0.7 && Math.abs(o.vx - g.vx) + Math.abs(o.vy - g.vy) + Math.abs(o.vz - g.vz) < 0.7;
            }
            if (same) continue;
            Row old = rows[n];
            rows[n++] = r;
            next[i] = old;
        }
        return n;
    }

    private static double distance(double[] p, double x, double y, double z) {
        double dx = p[0] - x, dy = p[1] - y, dz = p[2] - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
