package dev.chxis.zenithpilot.fly;

/**
 * Decides when saving the elytra has to rest. Being moved back is no reason by itself, since that also happens with the
 * elytra worn normally. It rests when the saving fails, or when it gets us moved back clearly more often than without it.
 */
final class SaverWatch {
    static final int MINUTE = 1200;
    /** Moves back closer together than this are one burst. */
    static final int GAP = 40;
    /** One burst this long with the chestplate on: wear the elytra until it is over. */
    static final int STORM = 200, STORM_REST = 300;
    /**
     * Every failure doubles the rest, until it has worked for a while again. Resting is what wears the elytra, so it stays
     * short. After this many in a row something is really broken, and trying all the time would only get us moved back.
     */
    static final int FIRST_REST = 100, SHORT_REST = 800, BROKEN = 10, LONGEST_REST = 10 * MINUTE, WORKS = MINUTE;
    /**
     * With this many bursts within the time, see how it goes without the saving. That wears the elytra a lot, and being
     * moved back only costs some distance, so this is for extremes: 2b2t has had about 5 in that time in a bad hour.
     */
    static final int TRIAL = 5 * MINUTE, MANY = 30, COMPARE = MINUTE, NOT_AGAIN = 12 * 60 * MINUTE;
    /** An elytra worn normally loses about 18 a minute. */
    static final int WEAR_MOST = 5, WEAR_STEP = 5;

    private int rest, failures, sinceFailure, pulls, bursts;
    private int sincePull = GAP, burst;
    private boolean plate, comparing;
    private int onTicks, onBursts, offTicks, offBursts, notAgain;
    private int left = -1, wear, wearTicks;
    private String news;

    void reset() {
        rest = failures = sinceFailure = burst = 0;
        sincePull = GAP;
        plate = comparing = false;
        onTicks = onBursts = offTicks = offBursts = notAgain = 0;
        left = -1;
        wear = wearTicks = 0;
        news = null;
    }

    boolean resting() { return rest > 0; }
    /** Ticks it still rests. */
    int rest() { return rest; }
    int pulls() { return pulls; }
    int bursts() { return bursts; }

    /** Why it rests, once after each time it starts to. */
    String news() {
        String n = news;
        news = null;
        return n;
    }

    /** The server moved us back. */
    void pulled() {
        pulls++;
        if (sincePull >= GAP) {
            bursts++;
            burst = 0;
            if (plate) onBursts++;
            else if (comparing) offBursts++;
        }
        sincePull = 0;
    }

    /** The saving doesn't work right now. */
    void failed(String why) {
        if (rest > 0 && !comparing) return;
        comparing = false;
        rest(failures < BROKEN ? Math.min(SHORT_REST, FIRST_REST << failures) : LONGEST_REST, why);
        failures++;
        sinceFailure = 0;
    }

    /**
     * Once per tick in the air.
     * @param on   whether the chestplate is on
     * @param uses what the elytra in use has left, or -1
     */
    void tick(boolean on, int uses) {
        boolean stayed = on && plate;
        plate = on;
        if (rest > 0 && --rest == 0 && comparing) compared();
        if (notAgain > 0) notAgain--;
        if (sincePull < GAP) {
            sincePull++;
            burst = on ? burst + 1 : 0;
        }
        if (on && ++sinceFailure > WORKS) failures = 0;
        wear(stayed, uses);
        if (comparing) offTicks++;
        else if (on) onTicks++;
        if (rest > 0) return;
        if (burst > STORM) {
            burst = 0;
            rest(STORM_REST, "The server has been moving the account back for " + STORM / 20 + " seconds");
        } else if (onTicks >= TRIAL) {
            if (onBursts >= MANY && notAgain == 0) {
                comparing = true;
                rest(COMPARE, "The server moves the account back often, and this shows whether that is because of the chestplate");
            } else onTicks = onBursts = 0;
        }
    }

    private void wear(boolean stayed, int uses) {
        int lost = left - uses;
        if (stayed && uses >= 0 && lost > 0 && lost <= WEAR_STEP) wear += lost;
        left = uses;
        if (stayed && ++wearTicks > MINUTE) wear = wearTicks = 0;
        if (wear < WEAR_MOST) return;
        wear = wearTicks = 0;
        failed("The elytra wears out although the chestplate is on");
    }

    private void compared() {
        comparing = false;
        // As many as there would have been in the same time without it.
        double expected = (double) offBursts * onTicks / Math.max(1, offTicks);
        if (onBursts > 2 * expected) rest(LONGEST_REST, "The server moves the account back more often with the chestplate on");
        else notAgain = NOT_AGAIN;
        onTicks = onBursts = offTicks = offBursts = 0;
    }

    private void rest(int ticks, String why) {
        rest = ticks;
        news = why;
    }
}
