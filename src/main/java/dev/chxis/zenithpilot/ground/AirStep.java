package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.List;

/**
 * From the glide onto one block of obsidian that it puts into the empty air. It never leaves the glide for that: it turns on
 * the spot, which sinks only 3 blocks a second and stays above one column, and puts the block well below its feet. The answer
 * is here before it gets down there. Without a block it simply sinks past the place, and tries again one block lower.
 */
public final class AirStep {
    public enum State { COMING, STANDS, FAILED }

    /** Slow, and above the column: from then on it stays so. */
    private static final double SLOW = 0.25, ABOVE = 0.6;
    private static final int CALM = 5;
    /** Blocks it sinks in a tick then. */
    private static final double SINK = 0.15;
    /** Blocks above the place at which it goes aside when there still is no answer. That is just enough to get past it. */
    private static final double ASIDE = 1.35;
    /** Between the feet and the top of the place when it clicks, at most. It reaches 4.5 blocks to the middle, and the eyes of someone gliding are 0.4 up. */
    private static final double HIGHEST = 2.75, REACH = 3.55;
    /** Ticks for an answer on top of the way there and back. */
    private static final int SERVER = 3;
    /** The block itself comes before the answer to the click, and this much later at most. */
    private static final int AFTER = 2;
    private static final int GO_ASIDE = 14, ELSEWHERE = 4;
    /** What {@link Lander} takes for the last blocks: level and in tight turns. */
    private static final double LAST = 5;
    /** Degrees in a tick, and how many ticks ahead it looks. */
    private static final double TURN = 45, AHEAD = 6;

    private final int tries, pace, lowest;
    private final boolean side;
    private final double start;
    private int highest = Integer.MAX_VALUE;
    /** The block may not be higher than this. */
    AirStep notAbove(int y) {
        highest = y;
        return this;
    }
    /** What it puts there. */
    AirStep of(Stuff what) {
        with = what;
        return this;
    }
    private Stuff with = Stuff.OBSIDIAN;
    private double x, z;
    private final List<Cell> clicked = new ArrayList<>();
    private final LastBlock last = new LastBlock();
    private Cell place;
    private int sequence, answered, since = 1000, calm, aside, used;
    private boolean refused;
    private float away;
    /** Where it looked before it looked at the place it clicked at, for one tick. */
    private Lander.Look before;
    private State state = State.COMING;
    private String why = "";

    /**
     * @param over   the column it comes down in, and the height from which on it goes slowly
     * @param lowest it gives up before a block would be lower than this
     * @param tries  clicks until it gives up
     * @param pace   ticks from one click to the next, at least
     * @param side   whether it clicks at a side without looking, which is known to work on 2b2t. Otherwise it looks at the top of the place and
     *               clicks there, like the game would. An anti-cheat may count clicks at what nobody can see, and refuse after some.
     */
    public AirStep(Cell over, int lowest, int tries, int pace, boolean side) {
        this.side = side;
        x = over.middleX();
        z = over.middleZ();
        start = over.y();
        this.lowest = lowest;
        this.tries = tries;
        this.pace = pace;
    }

    public State state() { return state; }
    /** The middle of the column it comes down in. */
    double x() { return x; }
    double z() { return z; }
    public String why() { return why; }
    /** The block it stands on. */
    public Cell block() { return place; }
    /** How often it has clicked. */
    public int clicks() { return used; }
    /** Whether the server has answered every click, and always with no. */
    public boolean refused() { return refused; }

    /** Once per tick in the air, before the account moves. */
    public Lander.Look tick(Sky g) {
        since++;
        if (g.onGround() && stands(g)) {
            state = State.STANDS;
            return still(g);
        }
        g.hold(with);
        Cell caught = last.tick(g);
        if (caught != null) {
            clicked.add(caught);
            used++;
        }

        Cell there = there(g);
        if (there != null) return down(g, there.middleX(), there.middleZ(), LAST);
        if (state == State.FAILED) return still(g);
        if (aside > 0) return aside(g);
        double high = g.y() - start;
        if (used == 0 && high > 0) return down(g, x, z, high + LAST);
        if (g.y() - (highest == lowest ? needed(g) : HIGHEST) - 1 < lowest) return failed(g, "it got too low");

        if (waiting(g)) {
            // Whether something is there now, nobody knows. So it doesn't go there.
            if (g.y() - place.y() - 1 < ASIDE) return leave(g);
        } else if (used >= tries) {
            // It answers in turn, so with the last one all are answered.
            refused = g.answered(sequence) && clicked.stream().noneMatch(c -> g.at(c).firm());
            return failed(g, "the server took none of " + used + " blocks in the air");
        } else {
            boolean slow = g.gliding() && Math.hypot(g.vx(), g.vz()) < SLOW && g.vy() > -SLOW && Math.hypot(x - g.x(), z - g.z()) < ABOVE;
            calm = slow ? calm + 1 : 0;
            if (calm >= CALM && since >= pace && click(g) && !side) {
                before = new Lander.Look(g.yaw(), g.pitch());
                return at(g, place);
            }
        }
        return down(g, x, z, LAST);
    }

    private static Lander.Look still(Game g) { return new Lander.Look(g.yaw(), Math.clamp(g.pitch(), -20, 20)); }

    private Lander.Look down(Sky g, double x, double z, double height) {
        // Up again at once, or it would dive toward a block that may not be there.
        float pitch = before == null ? g.pitch() : before.pitch();
        before = null;
        Lander.Look usual = Lander.look(x - g.x(), z - g.z(), height, g.vx(), g.vy(), g.vz(), g.yaw(), pitch);
        if (height > LAST) return usual;
        // Each tick pushes a little the way it looks. So it looks to where that is needed, and hardly moves at all in the end.
        double want = Math.toDegrees(Math.atan2(-(x - g.x() - AHEAD * g.vx()), z - g.z() - AHEAD * g.vz()));
        return new Lander.Look(g.yaw() + (float) Math.clamp(Math.IEEEremainder(want - g.yaw(), 360), -TURN, TURN), usual.pitch());
    }

    private Lander.Look failed(Game g, String text) {
        state = State.FAILED;
        why = text;
        return still(g);
    }

    // ---- the block ----

    /** Room for the answer, before it would have to go aside. */
    private static double needed(Sky g) { return Math.min(HIGHEST, ASIDE + 0.1 + SINK * (g.answerTicks() + SERVER)); }

    /** Where it looks to see the top of that, once it has moved. For one tick that hardly changes the glide. */
    private static Lander.Look at(Sky g, Cell c) {
        double dx = c.middleX() - g.x() - g.vx(), dz = c.middleZ() - g.z() - g.vz(), flat = Math.hypot(dx, dz);
        float yaw = flat < 0.05 ? g.yaw() : g.yaw() + (float) Math.IEEEremainder(Math.toDegrees(Math.atan2(-dx, dz)) - g.yaw(), 360);
        return new Lander.Look(yaw, (float) Math.min(89, Math.toDegrees(Math.atan2(g.eye() + g.vy() - c.y() - 1, flat))));
    }

    /** @return whether it has */
    private boolean click(Sky g) {
        Cell c = new Cell((int) Math.floor(x), (int) Math.floor(g.y() - needed(g)) - 1, (int) Math.floor(z));
        if (c.y() > highest || g.y() - c.y() - 1 > REACH || !g.hold(with)) return false;
        if (g.at(c) != Kind.AIR || Reach.overlaps(c, g.x(), g.y(), g.z())) return false;
        g.putInAir(c, side ? against(g.vx(), g.vz()) : Side.UP, false);
        sequence = g.sequence();
        place = c;
        clicked.add(c);
        since = answered = 0;
        used++;
        return true;
    }

    /** The side that looks back to where it came from. */
    static Side against(double vx, double vz) { return Math.abs(vx) > Math.abs(vz) ? vx > 0 ? Side.WEST : Side.EAST : vz > 0 ? Side.NORTH : Side.SOUTH; }

    /** Whether there is no answer yet to the last click. */
    private boolean waiting(Sky g) {
        if (place == null || answered > AFTER) return false;
        if (g.answered(sequence)) answered++;
        return true;
    }

    /** The highest of ours that the server has put there and that it can still get down to, or null. */
    private Cell there(Sky g) {
        Cell best = null;
        for (Cell c : clicked) {
            double over = g.y() - c.y() - 1;
            if (!g.at(c).firm() || over < -0.01 || best != null && best.y() > c.y()) continue;
            if (Math.hypot(c.middleX() - g.x(), c.middleZ() - g.z()) < ABOVE + over) best = c;
        }
        return best;
    }

    private boolean stands(Sky g) {
        for (Cell c : clicked) {
            if (Math.abs(g.y() - c.y() - 1) > 0.01 || !g.at(c).firm() || Math.max(Math.abs(c.middleX() - g.x()), Math.abs(c.middleZ() - g.z())) > 0.8) continue;
            place = c;
            return true;
        }
        return false;
    }

    // ---- when it goes wrong ----

    private Lander.Look leave(Sky g) {
        aside = GO_ASIDE;
        away = (float) Math.toDegrees(Math.atan2(-g.vx(), g.vz()));
        // Its answer will be about a place that is behind it by then.
        answered = AFTER + 1;
        return aside(g);
    }

    private Lander.Look aside(Sky g) {
        if (--aside == 0) {
            double a = Math.toRadians(away);
            x = Math.floor(g.x() - Math.sin(a) * ELSEWHERE) + 0.5;
            z = Math.floor(g.z() + Math.cos(a) * ELSEWHERE) + 0.5;
            calm = 0;
        }
        return new Lander.Look(away, 0);
    }
}
