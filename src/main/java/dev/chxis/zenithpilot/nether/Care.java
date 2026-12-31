package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.nether.NetherFlight.Now;
import dev.chxis.zenithpilot.nether.NetherFlight.Use;

/**
 * Keeps the bot fed and alive: what to eat and when, the next totem, and whether it is bad enough to leave. Ordinary food
 * keeps it at full health, a golden apple helps when that is too slow, and what makes it fireproof is only for lava, or for
 * when it is badly hurt and still being hurt.
 */
final class Care {
    /** Ticks eating takes, and how long to wait for the news of it on top of the ping before trying again. */
    static final int EATS = 32, EATS_SURELY = 35, EAT_LATE = 20;
    private static final int FULL = 20, FOOD_KEPT = 18, HURT = 3, HURT_MUCH = 8, BADLY = 8, LAST = 4, STILL_HURT = 60;
    /** Fireproof for less than this isn't worth counting on, and eaten less than this much is worth stopping for. */
    private static final int SOON_OVER = 60, HARDLY_BEGUN = 16;
    /** Below this food heals a health only every 4 seconds. */
    private static final double SATED = 1.5;
    private static final int TOTEM_AGAIN = 6, POP_KNOWN = 10, POPS_APART = 2400, LEAVE_ANYWAY = 600, BACK_IN = 60, NEWS_APART = 5, RECOVER_MOST = 2400;

    private final int totemLimit;
    private Use eating = Use.NOTHING;
    private int since, had, ticks, totemAsked = -99, poppedAt = -9999, hurtAt = -999, recoverSince, lavaAt = -999, sinksUntil, lowSince, inHandAt = -999;
    private double lastHealth = FULL;
    private boolean judged = true;
    /** Why it is going to log out as soon as it is out of danger, or null. */
    String leaving;
    /** Eating until it is well again, and not flying on before. */
    boolean recovering;
    /** Whether this tick is about staying alive, so nothing else may stop the eating. */
    boolean urgent;
    int pops;

    Care(int totemLimit) { this.totemLimit = totemLimit; }

    /** Once per tick, before anything else. */
    void look(Now now) {
        ticks++;
        double health = now.body().health() + now.body().extra();
        if (health < lastHealth - 0.01) hurtAt = ticks;
        if (now.bag().totemInHand()) inHandAt = ticks;
        lastHealth = health;
        if (now.popped()) {
            pops++;
            if (ticks - poppedAt < POPS_APART) leaving = "Two totems went off within two minutes";
            poppedAt = ticks;
            judged = false;
            recover();
            // Whatever it was eating, the totem took the effects of what was eaten before.
            eating = Use.NOTHING;
        }
        // The inventory comes a moment after the news.
        if (!judged && ticks - poppedAt >= POP_KNOWN + now.pingTicks()) {
            judged = true;
            if (leaving == null && now.bag().totems() < totemLimit) leaving = "A totem went off, and only " + now.bag().totems() + " are left";
        }
        if (now.inLava()) {
            if (lavaAt < ticks - 1 && ticks - lavaAt < BACK_IN) sinksUntil = ticks + BACK_IN;
            lavaAt = ticks;
        }
        if (now.inLava() && !urgent) stop();
        if (now.inLava()) recover();
        else if (recovering && (now.body().health() >= FULL - 1 && !now.body().burning() || ticks - recoverSince > RECOVER_MOST)) recovering = false;
    }

    private void recover() {
        if (!recovering) recoverSince = ticks;
        recovering = true;
    }

    /** What to tell when it is time to go, or null. In lava that is the very last thing to do: whoever joins again is still in it. */
    String out(Now now, int healthOut) {
        var body = now.body();
        double health = body.health() + body.extra();
        boolean fire = now.inLava() || body.burning(), proof = body.fireproof() > 0;
        if (fire && !proof && health <= LAST && now.bag().totems() == 0) return "Only " + (int) Math.ceil(body.health()) + " health left" + (now.inLava() ? ", and it is in lava" : ", and it is burning");
        if (leaving != null && (!now.inLava() && (!body.burning() || proof && body.fireproof() < SOON_OVER) || ticks - poppedAt > LEAVE_ANYWAY && ticks - poppedAt < POPS_APART)) return leaving;
        if (fire || recovering && (proof || ticks - poppedAt < LEAVE_ANYWAY)) {
            lowSince = ticks;
            return null;
        }
        if (body.health() > healthOut) lowSince = ticks;
        // The news that a totem went off may come right after that of the health it left us with. One in the hand gives us the time.
        return ticks - lowSince > (ticks - inHandAt <= NEWS_APART ? NEWS_APART : 0) ? "Only " + (int) Math.ceil(body.health()) + " health left" : null;
    }

    /** It came out of lava and fell back in, as when rockets fail. Then nothing but what makes it fireproof helps. */
    boolean sinks() { return ticks < sinksUntil; }

    /** Whether another totem has to go into the hand now. */
    boolean totem(Now now) {
        if (now.bag().totemInHand() || now.bag().totems() == 0 || ticks - totemAsked < now.pingTicks() + TOTEM_AGAIN) return false;
        totemAsked = ticks;
        return true;
    }

    /**
     * What to go on eating or begin with now. The same thing has to be used all the time until it is eaten.
     * @param good whether it is a good moment to begin, with no rocket needed for a while
     */
    Use eat(Now now, boolean good) {
        var bag = now.bag();
        if (eating != Use.NOTHING) {
            since++;
            boolean eaten = has(now, eating) < had, stop = !now.inLava() && !sinks() && eating == Use.ENCHANTED_APPLE && since < HARDLY_BEGUN && !badly(now);
            if (!eaten && !stop && since < EATS + now.pingTicks() + EAT_LATE) return eating;
            eating = Use.NOTHING;
            // The use key has to be let go in between.
            return eating;
        }
        Use use = wanted(now);
        if (use == Use.NOTHING || !urgent && !good) return Use.NOTHING;
        eating = use;
        since = 0;
        had = has(now, use);
        return use;
    }

    /** A rocket is used instead. What wasn't eaten to the end has to be begun again. */
    void stop() { eating = Use.NOTHING; }
    /** Whether what it eats must be done by now, even if we haven't heard of it. */
    boolean done() { return eating == Use.NOTHING || since >= EATS_SURELY; }

    private boolean badly(Now now) {
        return now.body().health() + now.body().extra() <= BADLY && (now.inLava() || now.body().burning() || ticks - hurtAt < STILL_HURT);
    }

    private Use wanted(Now now) {
        var body = now.body();
        var bag = now.bag();
        boolean proof = body.fireproof() > SOON_OVER, fire = now.inLava() || body.burning();
        urgent = (now.inLava() || sinks()) && !proof || badly(now) && (!proof || !fire);
        if (urgent) {
            if (fire && bag.potions() > 0) return Use.FIRE_POTION;
            if (bag.enchanted() > 0) return Use.ENCHANTED_APPLE;
            if (bag.apples() > 0) return Use.GOLDEN_APPLE;
        }
        // Out first, then well again.
        if (now.inLava()) return Use.NOTHING;
        double missing = FULL - body.health();
        boolean hungry = body.food() < FULL && bag.food() > 0;
        // An apple only where food can't do it soon.
        if (missing > HURT_MUCH && body.extra() == 0 && body.saturation() < SATED && bag.apples() > 0) return Use.GOLDEN_APPLE;
        return hungry && (body.food() < FOOD_KEPT || missing > HURT) ? Use.FOOD : Use.NOTHING;
    }

    private static int has(Now now, Use what) {
        return switch (what) {
            case FOOD -> now.bag().food();
            case GOLDEN_APPLE -> now.bag().apples();
            case ENCHANTED_APPLE -> now.bag().enchanted();
            case FIRE_POTION -> now.bag().potions();
            case NOTHING -> 0;
        };
    }
}
