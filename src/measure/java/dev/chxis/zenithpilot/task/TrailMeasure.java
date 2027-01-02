package dev.chxis.zenithpilot.task;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.measure.Measure;
import dev.chxis.zenithpilot.measure.Numbers;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Follows made-up trails of old chunks. How far it came is judged by where the trail really is, never by what the plugin says of it. */
public final class TrailMeasure implements Measure.Part {
    /** Chunks from the middle of a trail that still count as being on it. */
    private static final double ON = 6;

    @Override public void measure(Numbers into, boolean quick) {
        into.measure("Long trail", quick ? 40 : 200, new String[][]{{"Long trail: how much it followed", Numbers.SHARE, "+"}, {"Long trail: blocks flown for each block of it", "", "-"}}, TrailMeasure::along);
        into.measure("Crossing", quick ? 60 : 300, new String[][]{{"Crossing: stays on its own trail", Numbers.SHARE, "+"}}, TrailMeasure::crossing);
        into.measure("Split", quick ? 30 : 100, new String[][]{{"Split: goes straight into one arm", Numbers.SHARE, "+"}, {"Split: comes back for the other arm", Numbers.SHARE, "+"}}, TrailMeasure::split);
    }

    /** All in chunks. */
    private static final class World {
        final Set<Long> old = new HashSet<>();
        Air air;
        private long time;

        void line(double x1, double z1, double x2, double z2, double half, Random holes) {
            double dx = x2 - x1, dz = z2 - z1, length = Math.hypot(dx, dz);
            for (int z = (int) (Math.min(z1, z2) - half - 1); z <= Math.max(z1, z2) + half; z++) for (int x = (int) (Math.min(x1, x2) - half - 1); x <= Math.max(x1, x2) + half; x++) {
                double t = Math.clamp(((x + 0.5 - x1) * dx + (z + 0.5 - z1) * dz) / (length * length), 0, 1);
                if (Math.hypot(x + 0.5 - x1 - t * dx, z + 0.5 - z1 - t * dz) <= half && holes.nextInt(20) > 0) old.add(key(x, z));
            }
        }

        /** From a place in a direction in degrees. */
        void ray(double x, double z, double degrees, double from, double to, Random holes) {
            double dx = Math.cos(Math.toRadians(degrees)), dz = Math.sin(Math.toRadians(degrees));
            line(x + dx * from, z + dz * from, x + dx * to, z + dz * to, 2.5 + holes.nextInt(3) * 0.5, holes);
        }

        void start(double x, double z, double yaw, int view) {
            air = new Air(x * 16, z * 16, yaw);
            air.view = view;
            air.course = new TrailFlight(null, (float) yaw, (cx, cz) -> !air.saw(cx, cz) ? Age.UNKNOWN : old.contains(key(cx, cz)) ? Age.OLD : Age.NEW,
                (cx, cz) -> Math.max(Math.abs(cx - (int) Math.floor(air.x / 16)), Math.abs(cz - (int) Math.floor(air.z / 16))) <= air.view, () -> time, () -> true);
        }

        void tick() {
            time += 50;
            air.tick();
        }

        double far(double x, double z) { return Math.hypot(air.x / 16 - x, air.z / 16 - z); }
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** A winding trail of 400 to 800 chunks with gaps, missing chunks and other trails across it. */
    private static double[] along(long seed) {
        Random r = new Random(seed);
        World w = new World();
        double x = 0, z = 0, heading = 0;
        int length = 400 + r.nextInt(400);
        List<double[]> middle = new ArrayList<>();
        while (middle.size() < length) {
            int piece = 25 + r.nextInt(90), gap = middle.size() > 50 && r.nextInt(3) == 0 ? 4 + r.nextInt(16) : 0;
            double dx = Math.cos(heading), dz = Math.sin(heading);
            w.line(x + dx * gap, z + dz * gap, x + dx * piece, z + dz * piece, 2.5 + r.nextInt(3) * 0.5, r);
            for (int i = 0; i < piece; i++) middle.add(new double[]{x + dx * i, z + dz * i});
            if (middle.size() > 100 && r.nextInt(3) == 0) {
                double across = Math.toDegrees(heading) + (r.nextBoolean() ? 1 : -1) * (40 + r.nextInt(51));
                w.ray(x + dx * piece / 2, z + dz * piece / 2, across, -250, 250, r);
            }
            x += dx * piece;
            z += dz * piece;
            heading = Math.clamp(heading + Math.toRadians(r.nextInt(101) - 50), -1.2, 1.2);
        }
        w.start(3, 0, -90, 6 + r.nextInt(4));
        boolean[] been = new boolean[middle.size()];
        int followed = 0, last = 0;
        for (int t = 0; t < middle.size() * 16 / Air.SPEED * 3; t++) {
            w.tick();
            // Half a second is less than a chunk.
            if (t % 10 == 0) for (int i = 0; i < been.length; i++) {
                if (been[i] || w.far(middle.get(i)[0], middle.get(i)[1]) > ON) continue;
                been[i] = true;
                followed++;
                last = t;
            }
            if (been[been.length - 1]) break;
        }
        return new double[]{100.0 * followed / been.length, followed == 0 ? Double.NaN : last * Air.SPEED / (followed * 16)};
    }

    /** It comes from the west, and ours goes straight on or bends where one or two others go through. */
    private static double[] crossing(long seed) {
        Random r = new Random(seed);
        World w = new World();
        int own = r.nextBoolean() ? 0 : (r.nextBoolean() ? 1 : -1) * (20 + r.nextInt(50));
        // Now and then ours isn't there for some chunks right at the crossing.
        int gap = r.nextInt(3) == 0 ? 3 + r.nextInt(6) : 0;
        w.ray(0, 0, 180, gap, 220, r);
        w.ray(0, 0, own, gap, 220, r);
        for (int i = 1 + r.nextInt(2); i > 0; i--) {
            int other;
            do other = r.nextInt(180); while (apart(other, 0) < 25 || apart(other, own) < 25);
            w.ray(own == 0 ? r.nextInt(30) : r.nextInt(6), 0, other, -220, 220, r);
        }
        w.start(-150, 0, -90, 6 + r.nextInt(4));
        boolean in = false;
        for (int t = 0; t < 8000; t++) {
            w.tick();
            double far = w.far(0, 0);
            in |= far < 20;
            if (in && far > 100) return new double[]{w.far(Math.cos(Math.toRadians(own)) * 100, Math.sin(Math.toRadians(own)) * 100) < 12 ? 100 : 0};
        }
        return new double[]{0};
    }

    /** Degrees between two lines without a direction. */
    private static double apart(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 180)); }

    /** Two arms of 150 chunks that both end. */
    private static double[] split(long seed) {
        Random r = new Random(seed);
        World w = new World();
        int one = 20 + r.nextInt(50), other = r.nextInt(3) == 0 ? 0 : -20 - r.nextInt(50), end = 150;
        double[][] ends = new double[2][];
        w.ray(0, 0, 180, 0, 220, r);
        for (int i = 0; i < 2; i++) {
            double degrees = i == 0 ? one : other;
            w.ray(0, 0, degrees, 0, end, r);
            ends[i] = new double[]{Math.cos(Math.toRadians(degrees)) * end, Math.sin(Math.toRadians(degrees)) * end};
        }
        w.start(-150, 0, -90, 6 + r.nextInt(4));
        boolean in = false, straight = true;
        boolean[] been = new boolean[2];
        for (int t = 0; t < 20_000 && !(been[0] && been[1]); t++) {
            w.tick();
            in |= w.far(0, 0) < 20;
            if (!been[0] && !been[1]) straight &= !in || w.air.x / 16 > -40;
            for (int i = 0; i < 2; i++) been[i] |= w.far(ends[i][0], ends[i][1]) < 12;
        }
        return new double[]{straight && (been[0] || been[1]) ? 100 : 0, been[0] && been[1] ? 100 : 0};
    }
}
