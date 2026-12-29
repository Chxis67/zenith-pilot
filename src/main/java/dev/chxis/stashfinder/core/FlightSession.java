package dev.chxis.stashfinder.core;

/** What happened since StashFinder was turned on: distance, finds and elytra use. Client thread only. */
public final class FlightSession {
    /** Faster than any elytra, so it was a teleport. */
    private static final double MAX_STEP = 20;
    /** A larger drop in one tick is another elytra, not wear. */
    private static final int MAX_WEAR = 5;
    /** Wear needed before the time left can be estimated. Unbreaking makes it random, so fewer points say little. */
    private static final int MIN_WEAR = 20;

    /** @param ticks time spent gliding */
    public record Summary(double distance, long ticks, int stashes, int bases, int elytrasUsed) {
        /** Too short a flight isn't worth a message. */
        public boolean worthSending() { return ticks >= 2 * 60 * 20; }
        public int finds() { return stashes + bases; }
    }

    private boolean active;
    private double distance;
    private long ticks;
    private int stashes, bases, elytrasUsed;
    private long wear;
    private Vec2 lastPosition;
    private int lastRemaining, lastGood;

    public boolean isActive() { return active; }

    public void start() {
        active = true;
        distance = 0;
        ticks = wear = 0;
        stashes = bases = elytrasUsed = 0;
        pause();
    }

    /** The numbers stay readable afterwards. */
    public void end() { active = false; }

    /** Call when not gliding, so what happens on the ground isn't counted as flying. */
    public void pause() {
        lastPosition = null;
        lastRemaining = lastGood = -1;
    }

    /**
     * Call every tick while gliding.
     *
     * @param remaining durability left on the worn elytra, or -1 when a chestplate is on to save it
     * @param good      elytras above the limit, including the worn one
     */
    public void glide(Vec2 position, int remaining, int good) {
        ticks++;
        if (lastPosition != null) {
            double step = position.distance(lastPosition);
            if (step <= MAX_STEP) distance += step;
        }
        int lost = lastRemaining - remaining;
        if (remaining >= 0 && lastRemaining >= 0 && lost > 0 && lost <= MAX_WEAR) wear += lost;
        if (lastGood > good) elytrasUsed += lastGood - good;
        lastPosition = position;
        if (remaining >= 0) lastRemaining = remaining;
        lastGood = good;
    }

    public void hit(StashHit.Kind kind) {
        if (kind == StashHit.Kind.BASE) bases++;
        else stashes++;
    }

    public Summary summary() { return new Summary(distance, ticks, stashes, bases, elytrasUsed); }

    /**
     * @param points durability that can still be used
     * @return seconds of flight left at the wear seen so far, or -1 while too little is known
     */
    public long secondsLeft(double points) {
        return wear < MIN_WEAR ? -1 : (long) (points * ticks / wear / 20);
    }

    /** e.g. "2 h 5 min" or "40 s". */
    public static String duration(long seconds) {
        if (seconds < 60) return seconds + " s";
        long minutes = seconds / 60;
        return minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min";
    }
}
