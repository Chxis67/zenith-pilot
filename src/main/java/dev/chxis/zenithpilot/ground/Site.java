package dev.chxis.zenithpilot.ground;

import java.util.List;
import java.util.function.Predicate;

/** Whether a place is good for landing. Only for where there is open sky. */
public final class Site {
    /** A mob, or an old portal. */
    public record Thing(double x, double y, double z) { }

    /** Even this far around. The landing misses by a block at most. */
    private static final int EVEN = 3;
    private static final int LIQUID = 6, OPEN = 15, HIGHER = 6, MOB = 24;
    /** The way down stays above a cone around the place, see {@link Lander}. Nothing may reach into it. */
    private static final int CONE_TO = 144, CONE_STEP = 4;
    private static final double CONE_FOOT = 45, CONE_SLOPE = 0.25, CONE_SPARE = 12;
    /** Before the first mobs come out, and long enough before that to be gone again. */
    private static final int DUSK = 12_500, LIGHT_LEFT = 3600, MORNING = 23_500, DAY = 24_000;

    private Site() { }

    /** @param time of the day, 0 to 23999, or negative when the sun stands still */
    public static boolean day(long time, boolean thunder) {
        long t = Math.abs(time) % DAY;
        return !thunder && (t < DUSK - LIGHT_LEFT || t >= MORNING || time < 0 && t < DUSK);
    }

    /** Whether it is time to be gone again. */
    public static boolean dusk(long time, boolean thunder) {
        long t = Math.abs(time) % DAY;
        return thunder || t >= DUSK && t < MORNING;
    }

    /** The first free place above the ground, or null when that isn't known. */
    public static Cell surface(Blocks b, int x, int z) {
        int y = b.top(x, z);
        if (y == Integer.MIN_VALUE) return null;
        while (b.at(x, y - 1, z) == Kind.PLANT) y--;
        return new Cell(x, y, z);
    }

    private static boolean natural(Blocks b, Cell ground) {
        Kind k = b.at(ground);
        return k == Kind.GROUND || k == Kind.SAND && b.at(ground.up(-1)).firm();
    }

    /**
     * @param feet a {@link #surface}
     * @return why it can't land there, or null
     */
    public static String wrong(Blocks b, Cell feet, List<Thing> mobs) {
        String why = ground(b, feet, mobs);
        return why != null ? why : around(b, feet);
    }

    /** The ground itself. Most places are ruled out here, by the first few blocks. */
    static String ground(Blocks b, Cell feet, List<Thing> mobs) {
        if (!natural(b, feet.up(-1))) return "no natural ground";
        for (int dx = -EVEN; dx <= EVEN; dx++) for (int dz = -EVEN; dz <= EVEN; dz++) {
            Cell c = surface(b, feet.x() + dx, feet.z() + dz);
            if (c == null) return "not loaded";
            if (Math.abs(c.y() - feet.y()) > 1 || !natural(b, c.up(-1))) return "not even";
        }
        if (!row(b, feet)) return "not level";
        for (int dx = -LIQUID; dx <= LIQUID; dx++) for (int dz = -LIQUID; dz <= LIQUID; dz++) {
            Cell c = surface(b, feet.x() + dx, feet.z() + dz);
            if (c == null) return "not loaded";
            Kind k = b.at(c.up(-1));
            if (k == Kind.LAVA || k == Kind.WATER || k == Kind.FIRE || k == Kind.HARM || k == Kind.ICE) return "water, lava or ice";
        }
        for (Thing m : mobs) if (Math.hypot(Math.hypot(m.x - feet.x(), m.z - feet.z()), m.y - feet.y()) < MOB) return "a mob";
        return null;
    }

    /** What stands around it, which takes thousands of looks. */
    static String around(Blocks b, Cell feet) {
        for (int dx = -OPEN; dx <= OPEN; dx++) for (int dz = -OPEN; dz <= OPEN; dz++) {
            int top = b.top(feet.x() + dx, feet.z() + dz);
            if (top == Integer.MIN_VALUE) return "not loaded";
            if (top > feet.y() + HIGHER) return "something high";
        }
        return cone(b, feet) ? null : "a mountain";
    }

    /** Four in a row at the same height, through the middle. */
    private static boolean row(Blocks b, Cell feet) {
        for (int along = 0; along < 2; along++) {
            int n = 0;
            for (int d = -EVEN; d <= EVEN; d++) {
                Cell c = surface(b, feet.x() + (along == 0 ? d : 0), feet.z() + (along == 0 ? 0 : d));
                n = c != null && c.y() == feet.y() ? n + 1 : 0;
                if (n == 4) return true;
            }
        }
        return false;
    }

    private static boolean cone(Blocks b, Cell feet) {
        for (int dx = -CONE_TO; dx <= CONE_TO; dx += CONE_STEP) for (int dz = -CONE_TO; dz <= CONE_TO; dz += CONE_STEP) {
            // Land that isn't here yet is higher than nothing we know, but it is also further away than most ways down.
            if (b.top(feet.x() + dx, feet.z() + dz) > feet.y() + CONE_FOOT + CONE_SLOPE * Math.hypot(dx, dz) - CONE_SPARE) return false;
        }
        return true;
    }

    /** For when there is no time to be choosy: dry, harmless and with a bit of room. */
    public static boolean dry(Blocks b, Cell feet) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Cell c = surface(b, feet.x() + dx, feet.z() + dz);
            if (c == null || Math.abs(c.y() - feet.y()) > 1 || !b.at(c.up(-1)).firm()) return false;
        }
        return true;
    }

    /** The nearest one straight below, going outwards. */
    public static Cell below(Blocks b, double x, double y, double z, int reach, int room, Predicate<Cell> good) {
        int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
        for (int r = 0; r <= reach; r += r < 8 ? 1 : 2) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            Cell c = surface(b, cx + dx, cz + dz);
            if (c != null && y - c.y() > room && good.test(c)) return c;
        }
        return null;
    }
}
