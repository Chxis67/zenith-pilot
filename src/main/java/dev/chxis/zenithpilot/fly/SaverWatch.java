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
    /** Every failure doubles the rest, until it has worked for a while again. Resting is what wears the elytra. */
    static final int FIRST_REST = 100, LONGEST_REST = 10 * MINUTE, WORKS = MINUTE;
    /**
     * With this many bursts within the time, see how it goes without the saving. That wears the elytra a lot, and being
     * moved back only costs some distance, so this is for extremes: 2b2t has had about 5 in that time in a bad hour.
     */
    static final int TRIAL = 5 * MINUTE, MANY = 30, COMPARE = MINUTE, NOT_AGAIN = 12 * 60 * MINUTE;
    /** An elytra worn normally loses about 18 a minute. */
    static final int WEAR_MOST = 5, WEAR_STEP = 5;

    /**
     * When to tell the owner that the saving has stopped working. One bad end says nothing: a lag spike or a move-back makes one,
     * and the next try works. So it takes this many in a row without one whole {@link #WORKS} of chestplate between them, and
     * that for at least {@link #LASTS} in the air. Bad ends are the failures, and storms that were over as soon as the elytra
     * was on: when the server itself is slow, they go on without the chestplate too. Or it takes two comparisons in a row that
     * blame the chestplate, which are at least 16 minutes apart. It is told once, and not again until the chestplate has
     * worked for {@link #WELL} without any of that, also over new connections.
     */
    static final int ENDS = 7, LASTS = 5 * MINUTE, BLAMES = 2, WELL = 10 * MINUTE, CALM = 200;
    private int ends, sinceFirst, good, blames, sincePulled;
    private boolean storm, told;
    private String stopped;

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
        news = stopped = null;
        ends = sinceFirst = good = blames = 0;
        storm = false;
    }

    /** Someone turned the saving on again, so it counts from the start, as after a login. A rest goes on. */
    void tryAgain() {
        failures = sinceFailure = ends = sinceFirst = good = blames = 0;
        told = false;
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

    /** What went wrong last, once when the saving has stopped working. */
    String stopped() {
        String s = stopped;
        stopped = null;
        return s;
    }

    private void badEnd(String why) {
        if (ends++ == 0) sinceFirst = 0;
        good = 0;
        if (ends >= ENDS && sinceFirst >= LASTS) stopped(why);
    }

    private void stopped(String why) {
        if (!told) stopped = why;
        told = true;
    }

    /** The server moved us back. */
    void pulled() {
        pulls++;
        sincePulled = 0;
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
        rest(Math.min(LONGEST_REST, FIRST_REST << Math.min(failures, 10)), why);
        failures++;
        sinceFailure = 0;
        badEnd(why);
    }

    /**
     * Once per tick in the air.
     * @param on   whether the chestplate is on
     * @param uses what the elytra in use has left, or -1
     */
    void tick(boolean on, int uses) {
        boolean stayed = on && plate;
        plate = on;
        sincePulled++;
        sinceFirst++;
        if (on && ++good > WORKS) ends = 0;
        if (good > WELL) told = false;
        if (rest > 0 && --rest == 0) {
            if (storm && sincePulled > CALM) badEnd("The server moved the account back without a break, until the elytra was on");
            storm = false;
            if (comparing) compared();
        }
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
            storm = true;
            rest(STORM_REST, "The server has been moving the account back for " + STORM / 20 + " seconds");
        } else if (onTicks >= TRIAL) {
            if (onBursts >= MANY && notAgain == 0) {
                comparing = true;
                rest(COMPARE, "The server moves the account back often, and this shows whether that is because of the chestplate");
            } else {
                if (onBursts < MANY) blames = 0;
                onTicks = onBursts = 0;
            }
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
        if (onBursts > 2 * expected) {
            String why = "The server moves the account back more often with the chestplate on";
            rest(LONGEST_REST, why);
            good = 0;
            if (++blames >= BLAMES) stopped(why);
        } else {
            notAgain = NOT_AGAIN;
            blames = 0;
        }
        onTicks = onBursts = offTicks = offBursts = 0;
    }

    private void rest(int ticks, String why) {
        rest = ticks;
        news = why;
    }
}
