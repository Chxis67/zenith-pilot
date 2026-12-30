package dev.chxis.zenithpilot.ground;

import java.util.List;

/** The way down onto one place. It looks again when it is close, takes another one if it has to, or says to climb away. */
public final class Descent {
    public enum Step { DOWN, UP, LANDED }

    /** From here on the place is seen well enough to look again, and down to here it can still go somewhere else. */
    private static final int LOOK_FROM = 70, LOOK_TO = 32, LOOK_EVERY = 5;
    /** It has to get there well before it is down, and over land that has been looked at. */
    private static final int OTHER = 28, OTHER_SPARE = 12;
    /** Lower than this it lands anyway: what is wrong down there is less bad than a rocket next to the ground. */
    private static final int NO_WAY_BACK = 8;
    /** Started this low, there is no room for being choosy. */
    static final int LOW = 40;
    private static final int LONGEST = 2400;

    private Cell site;
    private final boolean choosy;
    private int ticks;
    private String why = "";

    /** @param choosy false for a landing that has to be, wherever it is dry */
    public Descent(Cell site, boolean choosy) {
        this.site = site;
        this.choosy = choosy;
    }

    /** For coming back in the middle of a landing: whatever is dry right below, or null. */
    public static Descent low(Blocks b, double x, double y, double z) {
        Cell c = Site.below(b, x, y, z, 24, 2, p -> Site.wrong(b, p, List.of()) == null);
        if (c == null) c = Site.below(b, x, y, z, 24, 2, p -> Site.dry(b, p));
        return c == null ? null : new Descent(c, false);
    }

    /** Whether there is too little below for looking around. */
    public static boolean isLow(Blocks b, double x, double y, double z) {
        Cell c = Site.surface(b, (int) Math.floor(x), (int) Math.floor(z));
        return c != null && y - c.y() < LOW;
    }

    public Cell site() { return site; }
    public String why() { return why; }

    /** @param danger something else that makes it a bad idea, such as a player, or null */
    public Step tick(Blocks b, double x, double y, double z, boolean onGround, List<Site.Thing> mobs, String danger) {
        if (onGround) return Step.LANDED;
        double height = y - site.y();
        if (++ticks > LONGEST) return up("it took too long");
        if (!choosy || height < NO_WAY_BACK) return Step.DOWN;
        if (danger != null) return up(danger);
        if (ticks % LOOK_EVERY != 0 || height > LOOK_FROM) return Step.DOWN;
        String wrong = Site.wrong(b, site, mobs);
        if (wrong == null) return Step.DOWN;
        Cell other = height < LOOK_TO ? null : Site.below(b, x, y, z, (int) Math.min(OTHER, height - OTHER_SPARE), OTHER_SPARE, c -> Site.wrong(b, c, mobs) == null);
        if (other == null) return up("the place turned out bad: " + wrong);
        site = other;
        return Step.DOWN;
    }

    private Step up(String why) {
        this.why = why;
        return Step.UP;
    }

    public Lander.Look look(double x, double y, double z, double vx, double vy, double vz, float yaw, float pitch) {
        return Lander.look(site.middleX() - x, site.middleZ() - z, y - site.y(), vx, vy, vz, yaw, pitch);
    }
}
