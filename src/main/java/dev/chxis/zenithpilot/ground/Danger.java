package dev.chxis.zenithpilot.ground;

/** When to leave the ground by logging out. That is safer than running or flying off, and it can come back and go on. */
public final class Danger {
    private static final double CREEPER = 10, ARCHER = 20, OTHER = 8;
    private static final int FROZEN = 1200, LONGEST = 12_000;
    /** Ghasts, and blazes up to 48. Too common for leaving because of them. */
    public static final double SHOOTS = 64, BLAZE = 48;
    /** A wither digs through to someone this near. Further away it only counts when it is in sight, up to the second one. */
    public static final double WITHER = 40;
    private static final double WITHER_SEEN = 100;
    /** Closer than this it doesn't get away before they hurt it. */
    private static final double CREEPER_BACK = 5, OTHER_BACK = 3;
    /** Minutes to stay away. Mobs stay where they were, because nothing moves there without a player. So it has to do something else then. */
    private static final int MOB = 5, FROZEN_MINUTES = 5;
    private static final int MORNING = 23_500, DAY = 24_000, TICKS_PER_MINUTE = 1200;

    /**
     * @param creeper,archer,other blocks to the nearest one that can see us, or infinity
     * @param silent               ticks without anything from the server
     * @param time                 of the day
     */
    public record Seen(double creeper, double archer, double other, double wither, int silent, long time, boolean thunder, boolean sky) {
        Seen(double creeper, double archer, double other, int silent, long time, boolean thunder, boolean sky) { this(creeper, archer, other, Double.POSITIVE_INFINITY, silent, time, thunder, sky); }
        /** Only those. */
        Seen monsters() { return new Seen(creeper, archer, other, wither, 0, 0, false, false); }
    }

    /** @param minutes to stay away, or 0 for until someone starts it again */
    public record Out(String why, int minutes, boolean mob) { }

    private Danger() { }

    /** @param ticks it has been working in one place, or -1 when it only stands there */
    public static Out check(Seen s, int ticks) { return check(s, ticks, false); }

    /** @param back it has come back to where they were, and is about to leave in another way */
    public static Out check(Seen s, int ticks, boolean back) {
        if (s.wither < (back ? WITHER : WITHER_SEEN)) return new Out("a wither is near", MOB, true);
        if (s.creeper < (back ? CREEPER_BACK : CREEPER)) return new Out("a creeper came close", MOB, true);
        if (s.archer < ARCHER && !back) return new Out("a skeleton or another archer came close", MOB, true);
        if (s.other < (back ? OTHER_BACK : OTHER)) return new Out("a monster came close", MOB, true);
        if (s.silent > FROZEN) return new Out("the server didn't answer for a minute", FROZEN_MINUTES, false);
        if (s.sky && Site.dusk(s.time, s.thunder)) return new Out("it got dark", s.thunder ? 10 : (int) ((MORNING - s.time % DAY + DAY) % DAY / TICKS_PER_MINUTE) + 2, false);
        if (ticks > LONGEST) return new Out("the work took more than ten minutes", 0, false);
        return null;
    }
}
