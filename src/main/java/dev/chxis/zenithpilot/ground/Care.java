package dev.chxis.zenithpilot.ground;

/** Chooses what to eat or drink on the ground, or to leave. */
public final class Care {
    public enum Do { NOTHING, FOOD, APPLE, ENCHANTED, FIRE_POTION, OUT }

    /**
     * @param extra     health from golden apples on top of the normal one
     * @param food      0 to 20
     * @param hurting   it lost health in the last seconds
     * @param fireproof fire resistance is on
     */
    public record Body(float health, float extra, int food, boolean burning, boolean inLava, boolean falling, boolean hurting, boolean fireproof) { }

    public record Carried(int food, int apples, int enchanted, int firePotions) { }

    /** Below 18 food no health comes back by itself. */
    private static final int HEALING_FOOD = 18;
    private static final float HURT = 14, BAD = 10;
    /** Apples start to heal at once, so give one this many ticks before the next. */
    private static final int APPLE_WAIT = 100;

    private Care() { }

    /**
     * @param outAt      health to leave at, or 0
     * @param sinceApple ticks since the last apple
     */
    public static Do choose(Body b, Carried c, int outAt, int sinceApple) {
        // Leaving doesn't put out the fire, and it would come back in the lava.
        if (b.inLava && !b.fireproof) return c.enchanted > 0 ? Do.ENCHANTED : c.firePotions > 0 ? Do.FIRE_POTION : b.extra <= 0 && c.apples > 0 ? Do.APPLE : Do.OUT;
        // A meal takes longer than the next hits.
        if (b.health <= outAt && b.hurting && !b.falling) return Do.OUT;
        boolean fresh = sinceApple < APPLE_WAIT;
        if (b.health <= BAD || b.burning && !b.fireproof) {
            if (b.extra <= 0 && !fresh) {
                if (c.enchanted > 0 && b.health <= BAD) return Do.ENCHANTED;
                if (c.apples > 0) return Do.APPLE;
                if (c.enchanted > 0) return Do.ENCHANTED;
            }
            if (b.burning && !b.fireproof && c.firePotions > 0) return Do.FIRE_POTION;
        } else if (b.health <= HURT && b.extra <= 0 && !fresh && c.apples > 0) return Do.APPLE;
        return b.food < HEALING_FOOD && c.food > 0 ? Do.FOOD : Do.NOTHING;
    }

    /** Before going through a portal: something that helps against lava and fire on the other side. */
    public static Do before(Body b, Carried c) {
        if (b.fireproof) return Do.NOTHING;
        return c.enchanted > 0 ? Do.ENCHANTED : c.firePotions > 0 ? Do.FIRE_POTION : Do.OUT;
    }
}
