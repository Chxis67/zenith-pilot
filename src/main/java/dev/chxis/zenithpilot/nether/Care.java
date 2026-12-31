package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.nether.NetherFlight.Now;
import dev.chxis.zenithpilot.nether.NetherFlight.Use;

import java.util.Arrays;

/**
 * Keeps the bot fed and alive: what to eat and when, the next totem, and whether it is bad enough to leave. Ordinary food
 * keeps it at full health, a golden apple helps when that is too slow, and what makes it fireproof is only for lava, or for
 * when it is badly hurt and still being hurt.
 */
final class Care {
    /** Ticks eating takes, and how long to wait for the news of it on top of the ping before trying again. */
    static final int EATS = 32, EATS_SURELY = 35, EAT_LATE = 20;
    private static final int FULL = 20, FOOD_KEPT = 18, HURT = 3, HURT_MUCH = 8, LOW = 10, BADLY = 8, LAST = 4, LAST_MEAL = 2, STILL_HURT = 60;
    /** So many times hurt within so many ticks is an effect like that of a wither, which goes on. Then it doesn't wait until it is that bad. */
    private static final int DROPS = 3, DROPS_WITHIN = 100, BADLY_SOON = 12;
    /** How long we burn after lava, and after anything else, and that it takes a health each second. */
    private static final int LAVA_FIRE = 300, FIRE = 160, FIRE_TAKES = 20;
    /** After so many such meals within two minutes eating doesn't solve it. */
    private static final int SAVES = 4, SAVES_WITHIN = 2400;
    /** Fireproof for less than this isn't worth counting on, and eaten less than this much is worth stopping for. */
    private static final int SOON_OVER = 60, HARDLY_BEGUN = 16;
    /** Below this food heals a health only every 4 seconds. */
    private static final double SATED = 1.5;
    private static final int TOTEM_AGAIN = 6, POP_KNOWN = 10, POPS_APART = 2400, LEAVE_ANYWAY = 600, BACK_IN = 60, NEWS_APART = 5, GET_AWAY = 100, RECOVER_MOST = 2400, NO_BETTER = 600;

    private final int totemLimit;
    private Use eating = Use.NOTHING;
    private int since, had, ticks, totemAsked = -99, poppedAt = -9999, hurtAt = -999, recoverSince, betterAt, lavaAt = -999, sinksUntil, inHandAt = -999, burntAt = -999, burnsSince;
    private double lastHealth, lastExtra, lost;
    private final int[] drops = new int[DROPS], saves = new int[SAVES];
    private int dropped, saved;
    private boolean judged = true, gaveUp;
    /** Why it is going to log out as soon as it is out of danger, or null. */
    String leaving;
    /** Eating until it is well again, and not flying on before. */
    boolean recovering;
    /** Whether this tick is about staying alive, so nothing else may stop the eating. */
    boolean urgent;
    int pops;

    Care(int totemLimit) {
        this.totemLimit = totemLimit;
        Arrays.fill(saves, -SAVES_WITHIN - 1);
    }

    /** Once per tick, before anything else. */
    void look(Now now) {
        ticks++;
        double health = now.body().health(), extra = now.body().extra();
        // Health that is low from before, as after a login, isn't something that hurts us now. Neither is what an apple put on top when its time is over.
        if (health < lastHealth - 0.01 || extra > 0 && extra < lastExtra - 0.01) {
            hurtAt = ticks;
            drops[dropped++ % DROPS] = ticks;
            lost = lastHealth + lastExtra - health - extra;
        }
        if (health > lastHealth + 0.01) betterAt = ticks;
        if (now.bag().totemInHand()) inHandAt = ticks;
        lastHealth = health;
        lastExtra = extra;
        if (now.popped()) {
            pops++;
            if (ticks - poppedAt < POPS_APART) leaving = "Two totems went off within two minutes. Something there is very dangerous. Look where it is before you start it again";
            poppedAt = ticks;
            judged = false;
            recover();
            // Whatever it was eating, the totem took the effects of what was eaten before.
            eating = Use.NOTHING;
        }
        // The inventory comes a moment after the news.
        if (!judged && ticks - poppedAt >= POP_KNOWN + now.pingTicks()) {
            judged = true;
            if (leaving == null && now.bag().totems() < totemLimit) leaving = "A totem went off, and only " + now.bag().totems() + " are left. It stays out below " + totemLimit + ". Give it more totems, or set a lower limit, and start it again";
        }
        if (now.inLava()) {
            if (lavaAt < ticks - 1 && ticks - lavaAt < BACK_IN) sinksUntil = ticks + BACK_IN;
            lavaAt = ticks;
        }
        if (now.inLava() && !urgent) stop();
        if (now.inLava() || now.body().burning()) {
            if (burntAt < ticks - 1) burnsSince = ticks;
            burntAt = ticks;
        }
        if (hurtAt == ticks) gaveUp = false;
        if (now.inLava() || now.body().health() <= LOW && !gaveUp) recover();
        else if (recovering && now.body().health() >= FULL - 1 && !now.body().burning()) recovering = false;
        // Nothing to get well with, or no quiet moment for it here, so waiting doesn't help.
        if (recovering && !now.inLava() && !now.body().burning() && (ticks - recoverSince > RECOVER_MOST || health > LOW && ticks - Math.max(recoverSince, betterAt) > NO_BETTER || ticks - poppedAt > LEAVE_ANYWAY && !heals(now))) {
            recovering = false;
            gaveUp = true;
        }
    }

    private void recover() {
        if (!recovering) recoverSince = ticks;
        recovering = true;
    }

    /** What to tell when it is time to go for good, or null. That is only after a totem, and never in lava as long as it can still get out. */
    String out(Now now) {
        var body = now.body();
        boolean proof = body.fireproof() > 0;
        return leaving != null && (!now.inLava() && (!body.burning() || proof && body.fireproof() < SOON_OVER) || ticks - poppedAt > LEAVE_ANYWAY && ticks - poppedAt < POPS_APART) ? leaving : null;
    }

    /**
     * What to tell when it is safer to be away for a while, or null: something hurts us now, and no totem is left. Being low
     * alone is no reason. That heals in the air, and logging out doesn't make it better.
     */
    String away(Now now) {
        var body = now.body();
        double health = body.health() + body.extra();
        if (ticks - hurtAt > STILL_HURT || now.bag().totems() > 0) return null;
        // An effect lasts over a logout, and here is something against it. After a hard hit it is better to be gone.
        boolean apples = now.bag().enchanted() + now.bag().apples() > 0;
        if (apples && (seeps() ? health > LAST_MEAL : goesOn() && health > LAST && ticks - saves[saved % SAVES] > SAVES_WITHIN)) return null;
        String left = "Only " + (int) Math.ceil(body.health()) + " health left";
        // In lava and on fire that is the very last thing to do: whoever joins again is still in it.
        if (now.inLava() || body.burning()) return health <= LAST && body.fireproof() == 0 ? left + (now.inLava() ? ", and it is in lava" : ", and it is burning") : null;
        // The fire is out, so it is over. And the news that a totem went off may come right after that of the health it left us with.
        return ticks - burntAt <= STILL_HURT || ticks - inHandAt <= NEWS_APART || ticks - poppedAt < LEAVE_ANYWAY || body.health() > LOW ? null : left + ", and no totem";
    }

    /** Something just hit us, and it wasn't fire. Then it gets away before it stops to eat. */
    boolean flees() { return ticks - hurtAt < GET_AWAY && ticks - burntAt > STILL_HURT; }

    boolean hurt() { return ticks == hurtAt; }
    /** Whether something hit us just now, and it wasn't an effect or fire. */
    boolean hit() { return hurt() && !seeps() && ticks - burntAt > STILL_HURT; }

    /** Whether it is worth coming back into the fire. */
    boolean canStopFire(Now now) { return now.bag().potions() > 0 || now.bag().enchanted() > 0 || now.bag().apples() > 0; }

    private static boolean heals(Now now) {
        return now.body().food() >= FOOD_KEPT || now.bag().food() > 0 || now.bag().apples() > 0 || now.bag().enchanted() > 0;
    }

    /** After a login nothing hurts us until something does, and it has to begin eating again. */
    void rejoined() {
        lastHealth = lastExtra = 0;
        hurtAt = lavaAt = burntAt = inHandAt = -999;
        sinksUntil = dropped = 0;
        gaveUp = urgent = false;
        eating = Use.NOTHING;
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
            if (better(now)) {
                stop();
                return eating;
            }
            boolean eaten = has(now, eating) < had, stop = !now.inLava() && !sinks() && eating == Use.ENCHANTED_APPLE && since < HARDLY_BEGUN && (!badly(now) || bag.apples() > 0 && now.body().health() + now.body().extra() > LOW);
            if (!eaten && !stop && since < EATS + now.pingTicks() + EAT_LATE) return eating;
            eating = Use.NOTHING;
            // The use key has to be let go in between.
            return eating;
        }
        Use use = wanted(now);
        if (use == Use.NOTHING || !urgent && !good) return Use.NOTHING;
        if (urgent) saves[saved++ % SAVES] = ticks;
        eating = use;
        since = 0;
        had = has(now, use);
        return use;
    }

    /** Whether what it eats has to make way for what saves it. A carrot takes as long as an apple and does nothing against fire. */
    private boolean better(Now now) {
        if (eating != Use.FOOD && (eating != Use.GOLDEN_APPLE || since >= HARDLY_BEGUN) || since >= EATS_SURELY) return false;
        boolean before = urgent;
        Use use = wanted(now);
        boolean better = urgent && use != eating && use != Use.FOOD && use != Use.NOTHING;
        if (!better) urgent = before;
        return better;
    }

    /** A rocket is used instead. What wasn't eaten to the end has to be begun again. */
    void stop() { eating = Use.NOTHING; }
    /** Whether what it eats must be done by now, even if we haven't heard of it. */
    boolean done() { return eating == Use.NOTHING || since >= EATS_SURELY; }

    /** Whether something takes a little again and again, as an effect does. */
    private boolean goesOn() { return dropped >= DROPS && ticks - drops[dropped % DROPS] < DROPS_WITHIN && ticks - burntAt > STILL_HURT; }

    /** What an effect takes: one health at a time, where a hit takes more. It is still there after a login, only eating helps. */
    private boolean seeps() { return lost < 1.1 && ticks - burntAt > STILL_HURT; }

    /** Whether it would eat now if it could. */
    boolean wants(Now now) { return wanted(now) != Use.NOTHING; }

    private boolean badly(Now now) {
        var body = now.body();
        double health = body.health() + body.extra();
        // What the fire will still take is as good as lost. An ordinary apple has to have time to work.
        if (body.burning() && !now.inLava() && health > LOW) return body.fireproof() == 0 && body.extra() == 0 && (health <= BADLY_SOON || health - fireLeft() / FIRE_TAKES < LOW);
        if (body.burning() && body.fireproof() == 0) return true;
        return now.body().health() + now.body().extra() <= (goesOn() ? BADLY_SOON : BADLY) && (now.inLava() || now.body().burning() || ticks - hurtAt < STILL_HURT);
    }

    /** Ticks we will still burn. The game doesn't tell, only how long at most. */
    private double fireLeft() { return Math.max(0, ticks - lavaAt < LAVA_FIRE ? LAVA_FIRE - ticks + lavaAt : FIRE - ticks + burnsSince); }

    private Use wanted(Now now) {
        var body = now.body();
        var bag = now.bag();
        boolean proof = body.fireproof() > SOON_OVER, fire = now.inLava() || body.burning();
        urgent = (now.inLava() || sinks()) && !proof || badly(now) && (!proof || !fire);
        if (urgent) {
            if (fire && bag.potions() > 0) return Use.FIRE_POTION;
            // Not that bad yet, so an ordinary one will do.
            boolean bad = now.inLava() || sinks() || body.health() + body.extra() <= (fire ? LOW : BADLY);
            if (bag.apples() > 0 && (!bad || bag.enchanted() == 0)) return Use.GOLDEN_APPLE;
            if (bag.enchanted() > 0) return Use.ENCHANTED_APPLE;
        }
        // Out first, then well again.
        if (now.inLava()) return Use.NOTHING;
        double missing = FULL - body.health();
        boolean hungry = body.food() < FULL && bag.food() > 0;
        // An apple only where food can't do it soon.
        boolean low = body.health() <= LOW && ticks - poppedAt > LEAVE_ANYWAY;
        if (missing > HURT_MUCH && body.extra() == 0 && (low || body.saturation() < SATED) && bag.apples() > 0) return Use.GOLDEN_APPLE;
        // One of the good ones only when nothing else gets it well again.
        if (low && body.extra() == 0 && body.food() < FOOD_KEPT && bag.food() == 0 && bag.enchanted() > 0) return Use.ENCHANTED_APPLE;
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
