package dev.chxis.zenithpilot.ground;

/** When to leave the ground by logging out. That is safer than running or flying off, and it can come back and go on. */
public final class Danger {
    private static final double CREEPER = 10, ARCHER = 20, OTHER = 8;
    private static final int FROZEN = 1200, LONGEST = 12_000;
    /** Minutes to stay away. Mobs have mostly gone somewhere else by then. */
    private static final int MOB = 5, FROZEN_MINUTES = 5;
    private static final int MORNING = 23_500, DAY = 24_000, TICKS_PER_MINUTE = 1200;

    /**
     * @param creeper,archer,other blocks to the nearest one that can see us, or infinity
     * @param silent               ticks without anything from the server
     * @param time                 of the day
     */
    public record Seen(double creeper, double archer, double other, int silent, long time, boolean thunder, boolean sky) { }

    /** @param minutes to stay away, or 0 for until someone starts it again */
    public record Out(String why, int minutes) { }

    private Danger() { }

    /** @param ticks it has been working in one place, or -1 when it only stands there */
    public static Out check(Seen s, int ticks) {
        if (s.creeper < CREEPER) return new Out("a creeper came close", MOB);
        if (s.archer < ARCHER) return new Out("a skeleton or another archer came close", MOB);
        if (s.other < OTHER) return new Out("a monster came close", MOB);
        if (s.silent > FROZEN) return new Out("the server didn't answer for a minute", FROZEN_MINUTES);
        if (s.sky && Site.dusk(s.time, s.thunder)) return new Out("it got dark", s.thunder ? 10 : (int) ((MORNING - s.time % DAY + DAY) % DAY / TICKS_PER_MINUTE) + 2);
        if (ticks > LONGEST) return new Out("the work took more than ten minutes", 0);
        return null;
    }
}
