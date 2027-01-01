package dev.chxis.zenithpilot.ground;

/** Chooses what to eat or drink on the ground, or to leave. */
public final class Care {
    public enum Do { NOTHING, FOOD, APPLE, ENCHANTED, FIRE_POTION, OUT }

    /**
     * @param extra     health from golden apples on top of the normal one
     * @param food      0 to 20
     * @param hurting   it lost health in the last seconds
     * @param fireproof fire resistance is on
     * @param fire      health the fire will still take, see {@link Fire}
     */
    public record Body(float health, float extra, int food, boolean burning, boolean inLava, boolean falling, boolean hurting, boolean fireproof, float fire) {
        /** With a fire that has just begun, and not from lava. */
        public Body(float health, float extra, int food, boolean burning, boolean inLava, boolean falling, boolean hurting, boolean fireproof) {
            this(health, extra, food, burning, inLava, falling, hurting, fireproof, burning ? 8 : 0);
        }

        private boolean burns() { return burning && !fireproof; }
    }

    public record Carried(int food, int apples, int enchanted, int firePotions) {
        /** Whether there is an apple for ordinary times. */
        private boolean any() { return apples > 0 || enchanted > KEPT; }
        /** Enchanted ones only when there are no normal ones. */
        private Do apple() { return apples > 0 ? Do.APPLE : Do.ENCHANTED; }
    }

    /** Below 18 food no health comes back by itself. */
    private static final int HEALING_FOOD = 18;
    /** A normal apple helps at the first. An enchanted one is for the second when something goes on hitting it, or the fire takes it there, and otherwise for the third. */
    private static final float HURT = 14, BAD = 10, LOW = 8;
    /** Apples start to heal at once, so give one this many ticks before the next. */
    private static final int APPLE_WAIT = 100;
    /** Ticks of fire resistance to drink again at. */
    private static final int RENEW = 60 * 20;
    private static final float LAST = 5;
    /** Enchanted apples that are never eaten for less than lava or something that keeps hitting it. */
    private static final int KEPT = 2;

    private Care() { }

    /**
     * @param outAt      health to leave at, or 0
     * @param sinceApple ticks since the last apple
     */
    public static Do choose(Body b, Carried c, int outAt, int sinceApple) { return choose(b, c, outAt, sinceApple, b.burns()); }

    /** @param harmed only fire, or an effect, takes its health. That goes on after the next login, so leaving doesn't help */
    static Do choose(Body b, Carried c, int outAt, int sinceApple, boolean harmed) {
        // Leaving doesn't put out the fire, and it would come back in the lava.
        if (b.inLava && !b.fireproof) return c.enchanted > 0 ? Do.ENCHANTED : c.firePotions > 0 ? Do.FIRE_POTION : b.extra <= 0 && c.apples > 0 ? Do.APPLE : Do.OUT;
        // A meal takes longer than the next hits.
        boolean fresh = sinceApple < APPLE_WAIT;
        if (b.health + b.extra <= outAt && b.hurting && !b.falling) {
            if (!harmed) return Do.OUT;
            if (b.burns()) return burning(b, c, sinceApple);
            if (!fresh && c.enchanted + c.apples > 0) return c.enchanted > 0 ? Do.ENCHANTED : Do.APPLE;
            return b.food < 20 && c.food > 0 ? Do.FOOD : Do.NOTHING;
        }
        if (b.burns()) return burning(b, c, sinceApple);
        // The enchanted ones are for lava, and for when something keeps hitting it.
        if (b.health <= BAD && b.hurting && b.extra <= 0 && !fresh && c.enchanted > 0) return Do.ENCHANTED;
        if (!fresh && helps(b, c)) return c.apple();
        return b.food < HEALING_FOOD && c.food > 0 ? Do.FOOD : Do.NOTHING;
    }

    /** Whether an apple is worth it while nothing hits it. Food heals too, so an enchanted one waits until it is low. */
    private static boolean helps(Body b, Carried c) { return b.extra <= 0 && c.any() && b.health <= (c.apples > 0 ? HURT : LOW); }

    /** Food takes as long as an apple and does nothing against fire. An enchanted one puts an end to it, so there is never a second. */
    private static Do burning(Body b, Carried c, int sinceApple) {
        if (c.firePotions > 0) return Do.FIRE_POTION;
        if (saves(b, c)) return Do.ENCHANTED;
        if (c.apples > 0 && sinceApple >= APPLE_WAIT && (b.extra <= 0 || b.health <= LOW)) return Do.APPLE;
        return b.food < 20 && c.food > 0 ? Do.FOOD : Do.NOTHING;
    }

    /** Whether the fire takes so much that only a fire potion or an enchanted apple is enough. Nothing else is more urgent then. */
    static boolean saves(Body b, Carried c) { return b.burns() && c.enchanted + c.firePotions > 0 && b.health + b.extra - b.fire < BAD; }

    /** The same in the nether, where it stays at full health and food, because the next thing there can take all of it. */
    public static Do nether(Body b, Carried c, int outAt, int sinceApple, int fireTicks) { return nether(b, c, outAt, sinceApple, fireTicks, b.burns()); }

    static Do nether(Body b, Carried c, int outAt, int sinceApple, int fireTicks, boolean harmed) {
        Do first = choose(b, c, outAt, sinceApple, harmed);
        // With full food it heals fast, so an apple is only for when that takes too long.
        if (b.food < 20 && c.food > 0 && (first == Do.NOTHING || (first == Do.APPLE || first == Do.ENCHANTED) && b.health > BAD && !b.burning && !b.inLava)) return Do.FOOD;
        return first == Do.NOTHING && fireTicks < RENEW && c.firePotions > 0 ? Do.FIRE_POTION : first;
    }

    /**
     * With monsters on it. A normal apple comes before those that hit hard. An enchanted one only before two of them, before one
     * when it isn't well, or when it gets low.
     * @param hard how many of those there are
     */
    static Do fighting(Body b, Carried c, Do want, int sinceApple, int hard) {
        if (b.burns() || b.inLava) return want;
        boolean low = b.health <= (hard > 0 && !b.hurting ? HURT : BAD);
        if (b.extra <= 0 && sinceApple >= APPLE_WAIT && c.any() && (low || hard > 1 || hard > 0 && c.apples > 0)) return c.apple();
        return want == Do.APPLE || want == Do.ENCHANTED ? Do.NOTHING : want;
    }

    /** In lava, leaving is the very last thing: it would come back in there. A totem does more. */
    public static boolean leavesInLava(Body b, Carried c, boolean totem) {
        return !b.fireproof && b.health <= LAST && !totem && c.enchanted + c.firePotions == 0;
    }

    /** Before going through a portal: a potion if there is one, and otherwise as healthy as it gets. */
    public static Do before(Body b, Carried c) {
        if (!b.fireproof && c.firePotions > 0) return Do.FIRE_POTION;
        if (b.food < 20 && c.food > 0) return Do.FOOD;
        return helps(b, c) ? c.apple() : Do.NOTHING;
    }
}
