package dev.chxis.zenithpilot.ground;

import java.util.Comparator;
import java.util.List;

/**
 * Which of the places in the nether it may go down to, by the monsters around. The land itself is up to {@link NetherSites} and
 * {@link SkySites}, and highways to the trip.
 */
public final class Choice {
    /** Blocks. A monster this near is waiting there, whether it sees the place or not. A wither digs through to it, and an angry enderman comes from this far. */
    static final double WAITS = 24, WITHER = 100, FOLLOWS = 64;
    /** Blocks that a ghast may come nearer until the portal stands. Once it is in reach, that is given up again. */
    static final double DRIFTS = 16;
    /** Ticks without a good place after which the least bad one will do, and the same when something runs out. */
    public static final int LONG = 2400, SHORT = 600;

    public enum Mob { WITHER, GHAST, BLAZE, OTHER, ANGRY }
    public record Near(Mob what, double x, double y, double z) {
        double from(Cell c) { return Math.hypot(Math.hypot(x - c.middleX(), z - c.middleZ()), y - c.y()); }
    }
    /** Whether nothing is in between. */
    public interface Sight { boolean from(Near m, Cell place); }

    private Choice() { }

    /** 0 is good. The more and the nearer they are, the worse, and with a wither it is never good enough. */
    public static double risk(Cell c, List<Near> all, Sight sight) {
        double sum = 0;
        for (Near m : all) {
            double far = m.from(c), shoots = m.what == Mob.GHAST ? Danger.SHOOTS + DRIFTS : m.what == Mob.BLAZE ? Danger.BLAZE : 0;
            if (m.what == Mob.WITHER) {
                if (far < WITHER) return Double.POSITIVE_INFINITY;
            } else if (far < WAITS) sum += 2 - far / WAITS;
            else if (m.what == Mob.ANGRY && far < FOLLOWS) sum += 2 - far / FOLLOWS;
            else if (far < shoots && sight.from(m, c)) sum += 2 - far / shoots;
        }
        return sum;
    }

    /** @param late whether it has looked for so long that a bad one will do */
    public static boolean may(Cell c, List<Near> all, Sight sight, boolean late) { return risk(c, all, sight) <= (late ? Double.MAX_VALUE : 0); }

    /** The good ones in their order. When it is late and there are none, only the least bad one. */
    public static List<Cell> of(List<Cell> places, List<Near> all, Sight sight, boolean late) {
        var good = places.stream().filter(c -> may(c, all, sight, false)).toList();
        if (!good.isEmpty() || !late) return good;
        return places.stream().filter(c -> may(c, all, sight, true)).min(Comparator.comparingDouble(c -> risk(c, all, sight))).map(List::of).orElse(List.of());
    }
}
