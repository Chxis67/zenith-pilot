package dev.chxis.zenithpilot.ground;

/** What comes first in each tick on the ground: danger, then the world, then eating, and only then the work. */
public final class Foot {
    public enum What { LEAVE, WAIT, MEAL, FIGHT, WORK }

    /**
     * @param ready    the world around and the health are known
     * @param back     it came back to where a monster made it leave, and is about to do something else
     * @param stands   it stands, or is in lava
     * @param calm     no step is half done
     * @param harmed   it burns, or an effect takes its health, and nothing is near that could do it
     * @param shaken   a totem went off a moment ago
     * @param failed   meals in a row that didn't work
     * @param known    the health is known
     * @param falling  it fell off something. Leaving doesn't help there
     * @param sinceHurt,sinceTotem ticks
     * @param fights  monsters are on it that it can hit back at, and it isn't eating an apple
     * @param settled  it stands where it can fight
     * @param hard     how many of them hit hard
     */
    public record Now(Care.Body body, Care.Carried carried, Danger.Seen seen, int working, boolean ready, Danger.Stay stay, boolean stands, boolean calm, boolean harmed, boolean eating, boolean nether,
                      int outAt, int sinceApple, int fireTicks, boolean shaken, int failed, boolean known, boolean falling, int sinceHurt, int sinceTotem, boolean fights, boolean settled, int hard) { }

    /**
     * @param minutes to stay away, or 0 for until someone starts it again
     * @param mob     whether that is because of a monster
     * @param heals   when there is nothing to eat now, it waits until it is healthy
     */
    public record Next(What what, String why, int minutes, boolean mob, Care.Do meal, boolean heals) { }

    private static final int MEALS_MAX = 3;
    /** Ticks in which the news of a totem comes, with the hit that set it off. */
    private static final int TOTEM_NEWS = 10;
    private static final float FULL = 19.5f;
    private static final Next WAIT = new Next(What.WAIT, "", 0, false, Care.Do.NOTHING, false), WORK = new Next(What.WORK, "", 0, false, Care.Do.NOTHING, false),
        FIGHT = new Next(What.FIGHT, "", 0, false, Care.Do.NOTHING, false);

    private Foot() { }

    public static Next next(Now n) {
        // Before the world is there only monsters count. They don't wait for it.
        var out = Danger.check(n.ready ? n.seen : n.seen.monsters(), n.ready ? n.working : 0, n.stay);
        if (out != null) return new Next(What.LEAVE, out.why(), out.minutes(), out.mob(), Care.Do.NOTHING, false);
        // In every tick, because a step can wait for the server for seconds. After a totem it is weak anyway and heals, but not while something goes on hitting it.
        if (n.known && !n.body.inLava() && !n.falling && !n.harmed && n.body.hurting()) {
            if (n.shaken && n.sinceHurt < n.sinceTotem - TOTEM_NEWS) return new Next(What.LEAVE, "something still hit it after a totem", 0, true, Care.Do.NOTHING, false);
            if (!n.shaken && n.body.health() + n.body.extra() <= n.outAt) return weak(n);
        }
        // The fire of the last login doesn't wait for the world either.
        boolean soon = n.known && (n.harmed && n.body.health() <= n.outAt || Care.saves(n.body, n.carried));
        if (!n.ready && !soon) return n.fights ? FIGHT : WAIT;
        if (n.fights && !(n.stands && n.calm && n.settled)) return FIGHT;
        if (!n.eating && !(n.stands && (n.calm || soon))) return n.ready ? WORK : WAIT;
        var want = n.nether ? Care.nether(n.body, n.carried, n.outAt, n.sinceApple, n.fireTicks, n.harmed) : Care.choose(n.body, n.carried, n.outAt, n.sinceApple, n.harmed);
        // It goes on after a totem, but its health is still low from that, and the next one is in the hand.
        if (want == Care.Do.OUT && n.shaken) want = n.carried.enchanted() > 0 ? Care.Do.ENCHANTED : n.carried.apples() > 0 ? Care.Do.APPLE : Care.Do.NOTHING;
        if (want == Care.Do.OUT || n.failed >= MEALS_MAX && n.body.hurting() && !n.harmed) return weak(n);
        // An apple against those that keep hitting it, and otherwise the sword.
        if (n.fights && !n.eating) want = Care.fighting(n.body, n.carried, want, n.sinceApple, n.hard);
        if (n.fights && want != Care.Do.APPLE && want != Care.Do.ENCHANTED) return FIGHT;
        if (!n.ready && !n.eating && want == Care.Do.NOTHING) return WAIT;
        return new Next(What.MEAL, "", 0, false, want, n.shaken && n.body.health() < FULL);
    }

    private static Next weak(Now n) { return new Next(What.LEAVE, "health was " + Math.round(n.body.health()), 0, true, Care.Do.NOTHING, false); }
}
