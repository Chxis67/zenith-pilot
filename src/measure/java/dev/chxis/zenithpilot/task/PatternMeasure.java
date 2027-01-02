package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.flight.Box;
import dev.chxis.zenithpilot.measure.Measure;
import dev.chxis.zenithpilot.measure.Numbers;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Spirals, lanes and boxes of random sizes. In every second one something throws it far away once. What it saw is counted here, not asked of the plugin. */
public final class PatternMeasure implements Measure.Part {
    /** Which chunks have to be seen. */
    private interface Area { boolean has(int x, int z); }

    @Override public void measure(Numbers into, boolean quick) {
        int seeds = quick ? 60 : 200;
        into.measure("Spiral", seeds, names("Spiral"), PatternMeasure::spiral);
        into.measure("Lanes", seeds, names("Lanes"), PatternMeasure::lanes);
        into.measure("Box", seeds, names("Box"), PatternMeasure::box);
    }

    private static String[][] names(String kind) { return new String[][]{{kind + ": holes in the land it searched", Numbers.SHARE, "-"}, {kind + ": blocks flown for each chunk", "", "-"}}; }

    private static double[] spiral(long seed) {
        Random r = new Random(seed);
        Air air = air(r);
        int gap = 2 * air.view - 1, out = 30 + r.nextInt(30), cx = (int) Math.floor(air.x / 16), cz = (int) Math.floor(air.z / 16);
        double shortest = Math.pow(2 * out * 16, 2) / (gap * 16);
        return fly(air, Legs.spiral(air.at(), 90 * r.nextInt(4), gap), air.at(), false, r, shortest, cx - out, cz - out, cx + out, cz + out, (x, z) -> true);
    }

    private static double[] lanes(long seed) {
        Random r = new Random(seed);
        Air air = air(r);
        int gap = 2 * air.view - 1, count = 3 + r.nextInt(6), far = 100 + r.nextInt(200);
        double yaw = r.nextInt(3) == 0 ? r.nextInt(360) : 90 * r.nextInt(4), sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw)), startX = air.x, startZ = air.z;
        int cx = (int) Math.floor(startX / 16), cz = (int) Math.floor(startZ / 16), most = far + count * gap;
        // The first lane is in the middle of what it sees, and the others go to the right. The ends are left out, because it turns there.
        Area area = (x, z) -> {
            double dx = x + 0.5 - startX / 16, dz = z + 0.5 - startZ / 16, along = -sin * dx + cos * dz, right = -cos * dx - sin * dz;
            return along > gap && along < far - gap && right > -gap / 2.0 + 1 && right < (count - 0.5) * gap - 1;
        };
        return fly(air, Legs.lanes(air.at(), yaw, gap, far * 16), air.at(), false, r, count * (far + gap) * 16.0, cx - most, cz - most, cx + most, cz + most, area);
    }

    private static double[] box(long seed) {
        Random r = new Random(seed);
        Air air = air(r);
        int gap = 2 * air.view - 1, left = (int) (air.x / 16) - 150 + r.nextInt(200), top = (int) (air.z / 16) - 150 + r.nextInt(200), wide = 10 + r.nextInt(100), deep = 10 + r.nextInt(80);
        Legs legs = Legs.box(Box.of(left, top, left + wide, top + deep), air.at(), gap);
        return fly(air, legs, legs.start(), true, r, (wide + gap) * (deep + gap) * 16.0 / gap + 5000, left, top, left + wide, top + deep, (x, z) -> true);
    }

    private static Air air(Random r) {
        Air air = new Air(r.nextInt(20_000) - 10_000, r.nextInt(20_000) - 10_000, r.nextInt(360));
        air.view = 4 + r.nextInt(5);
        return air;
    }

    /** Returns the share of the area that it never saw, and blocks flown for each chunk until the last one that it saw there. */
    private static double[] fly(Air air, Legs legs, Vec2 spot, boolean arriving, Random r, double shortest, int left, int top, int right, int bottom, Area area) {
        PatternFlight flight = new PatternFlight(legs, spot, arriving, () -> 30);
        air.course = flight;
        boolean thrown = r.nextBoolean();
        int most = (int) ((shortest * 1.5 + 12_000) / Air.SPEED), throwAt = thrown ? (int) (shortest / Air.SPEED * (0.1 + 0.7 * r.nextDouble())) : -1;
        Set<Long> missing = new HashSet<>();
        for (int z = top; z <= bottom; z++) for (int x = left; x <= right; x++) if (area.has(x, z)) missing.add(key(x, z));
        int all = missing.size(), last = 0;
        for (int t = 0; t <= most && !flight.isDone() && !missing.isEmpty(); t++) {
            if (t == throwAt) {
                air.x += r.nextInt(6000) - 3000;
                air.z += r.nextInt(6000) - 3000;
            }
            air.tick();
            int cx = (int) Math.floor(air.x / 16), cz = (int) Math.floor(air.z / 16);
            for (int z = cz - air.view; z <= cz + air.view; z++) for (int x = cx - air.view; x <= cx + air.view; x++) if (missing.remove(key(x, z))) last = t;
        }
        return new double[]{100.0 * missing.size() / all, last * Air.SPEED / Math.max(1, all - missing.size())};
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
}
