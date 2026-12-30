package dev.chxis.zenithpilot.fly;

/** Decides when to log out. Knows nothing about the game, so it can be tested. */
final class Safety {
    /** Low health from the start only counts once it gets this much lower, so the account can eat and heal after a start. */
    private static final float WORSE = 1;

    /** The height only counts once it has been this far above, so a take-off or a climb isn't stopped. */
    static final int ABOVE = 40;
    /** Kept free below the height it is told to fly at. */
    private static final int MARGIN = 60;

    /** With few rockets it climbs in dips of about 80 blocks. Until it has been all the way up, only a deeper fall counts. */
    static final int DIPS = 150;

    private boolean seenHealthy, seenHigh, wasUp;
    private double highest = Double.NEGATIVE_INFINITY;
    private float first = -1;

    void reset() {
        seenHealthy = false;
        first = -1;
        low();
    }

    /** It is low on purpose, so the height counts again once it is back up. */
    void low() {
        seenHigh = wasUp = false;
        highest = Double.NEGATIVE_INFINITY;
    }

    /**
     * @param limit    height to log out below, or 0
     * @param flyAbove height it is told to stay above
     * @param inDips   whether it climbs with few rockets
     * @return why to log out, or null
     */
    String checkHeight(double y, int limit, int flyAbove, boolean flying, boolean inDips) {
        int lowest = Math.min(limit, flyAbove - MARGIN);
        if (!flying || limit <= 0) low();
        else if (inDips && !wasUp && y < flyAbove) {
            highest = Math.max(highest, y);
            if (highest > lowest + ABOVE && y < lowest && highest - y > DIPS) return "it sank to Y " + Math.round(y);
            return null;
        }
        else if (y > lowest + ABOVE) seenHigh = wasUp = true;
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
