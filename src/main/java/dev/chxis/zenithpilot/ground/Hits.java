package dev.chxis.zenithpilot.ground;

/**
 * What something has just taken from it, and when that is reason enough to leave. Falling and burning don't count, because
 * leaving doesn't help against those. Knows nothing about the game, so it can be tested.
 */
public final class Hits {
    /** Ticks for which a hit counts, in which the health it took arrives, and after a totem in which the same hit is still told. */
    private static final int COUNTS = 60, TELLS = 5, TOTEM = 10;
    /** Above the limit there is always room for a small one. */
    private static final float SPARE = 2;

    private float last = -1, now, most;
    private int since = COUNTS, sinceTotem = TOTEM, all;

    /** The server tells that something has hit it. The health comes after that, and golden hearts later still. */
    public void hit() {
        if (sinceTotem < TOTEM) return;
        since = 0;
        now = 0;
        all++;
    }

    /** What took the totem is over with it, and only the next one counts. */
    public void totem() {
        sinceTotem = 0;
        since = COUNTS;
        most = now = 0;
    }

    /** Once per tick. @param health with the golden hearts */
    public void tick(float health) {
        float takes = last - health;
        last = health;
        if (sinceTotem < TOTEM) sinceTotem++;
        if (since >= COUNTS) {
            most = 0;
            return;
        }
        if (takes > 0 && since <= TELLS) most = Math.max(most, now += takes);
        since++;
    }

    /** In another world it has another health. */
    public void reset() {
        last = -1;
        since = COUNTS;
        most = now = 0;
    }

    /** Whether something has hit it a moment ago. */
    public boolean any() { return since < COUNTS; }
    /** How often so far, to see whether there was another one. */
    public int all() { return all; }

    /** Whether the next one like that could take it below the limit. @param limit 0 turns it off */
    public boolean enough(float health, int limit) { return enough(health, limit, false); }
    /** @param fights it hits back and eats in between, so only the small room counts */
    public boolean enough(float health, int limit, boolean fights) { return limit > 0 && any() && health <= limit + (fights ? SPARE : Math.max(SPARE, most)); }
}
