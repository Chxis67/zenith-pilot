package dev.chxis.zenithpilot.fly;

/** Decides when to log out. Knows nothing about the game, so it can be tested. */
final class Safety {
    /** Low health from the start only counts once it gets this much lower, so the account can eat and heal after a start. */
    private static final float WORSE = 1;

    private boolean seenHealthy;
    private float first = -1;

    void reset() {
        seenHealthy = false;
        first = -1;
    }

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
