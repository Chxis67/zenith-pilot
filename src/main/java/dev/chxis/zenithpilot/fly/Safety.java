package dev.chxis.zenithpilot.fly;

/** Decides when to log out. Knows nothing about the game, so it can be tested. */
final class Safety {
    /** Low health from the start only counts once it gets this much lower, so the account can eat and heal after a start. */
    private static final float WORSE = 1;

    /** The height only counts once it has been this far above, so a take-off or a climb isn't stopped. */
    static final int ABOVE = 40;
    /** Kept free below the height it is told to fly at. */
    private static final int MARGIN = 60;

    private boolean seenHealthy, seenHigh;
    private float first = -1;

    void reset() {
        seenHealthy = seenHigh = false;
        first = -1;
    }

    /** It is low on purpose, so the height counts again once it is back up. */
    void low() { seenHigh = false; }

    /**
     * @param limit    height to log out below, or 0
     * @param flyAbove height it is told to stay above
     * @return why to log out, or null
     */
    String checkHeight(double y, int limit, int flyAbove, boolean flying) {
        int lowest = Math.min(limit, flyAbove - MARGIN);
        if (!flying || limit <= 0) seenHigh = false;
        else if (y > lowest + ABOVE) seenHigh = true;
        else if (seenHigh && y < lowest) return "it sank to Y " + Math.round(y);
        return null;
    }

    /** @param distance to the nearest stranger, or infinity
     *  @param limit    0 turns it off */
    static boolean strangerNear(double distance, int limit) { return limit > 0 && distance < limit; }

    /** @return why to log out, or null */
    String check(float health, int healthLimit, boolean totemUsed, int goodElytras, int fewestElytras, boolean flying) {
        if (totemUsed) return "a totem was used";
        if (first < 0) first = health;
        if (health > healthLimit) seenHealthy = true;
        else if (healthLimit > 0 && (seenHealthy || health <= first - WORSE)) return "health was " + Math.round(health);
        if (flying && goodElytras < fewestElytras) return goodElytras == 0 ? "every elytra is used up" : "only " + goodElytras + " good elytras left";
        return null;
    }
}
