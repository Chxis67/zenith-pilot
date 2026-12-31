package dev.chxis.zenithpilot.ground;

import java.util.List;

/**
 * Digs a {@link Hollow.Way} out, one block after the other, and walks along behind that. Each step is looked at again right
 * before it. When something flows in, it closes that with a block, and then it is over: the way back is still open.
 */
public final class Tunnel {
    public enum State { WORKING, DONE, FAILED }

    private static final int CLOSES = 60;

    private final Hollow.Way way;
    private final Builder builder;
    private final WayOut close;
    private final int pace;
    private int at, closing;
    private Cell open;
    private State state = State.WORKING;
    private String why = "";

    /** @param pace ticks from one block to the next, at least */
    public Tunnel(Hollow.Way way, int pace) {
        this.way = way;
        builder = new Builder(this::next, pace);
        close = new WayOut(pace);
        this.pace = pace;
    }

    public State state() { return state; }
    public String why() { return why; }
    /** It only walks, to a portal. */
    public boolean leadsBack() { return way.room() == null; }
    /** Steps from where it began. */
    public int gone() { return at; }
    /** Nothing is half done, so there is time to eat. */
    public boolean calm() { return open == null && builder.calm(); }
    public void again() { builder.again(); }

    /** Ticks for the answer to a block in the air, and how often it tries each. */
    private static final int ANSWER = 100, TRIES = 7, AFTER = 2, SLOWER = 3;
    private int sequence = -1, waited, tried, since;

    /** Once per tick, before the account moves. */
    public Act tick(Game g, boolean alive) {
        if (state != State.WORKING) return Act.still(g);
        if (open == null) open = flows(g);
        if (open != null) {
            if (!Hollow.hot(g.at(open)) && g.answered(g.sequence())) open = flows(g);
            if (open == null || ++closing > CLOSES || g.has(Stuff.FILLER) == 0) return failed(g, "something ran into the tunnel");
            return close.close(g, open);
        }
        Act lay = lay(g);
        if (lay != null || state == State.FAILED) return lay != null ? lay : Act.still(g);
        Act act = builder.tick(g, alive);
        if (builder.state() == Builder.State.DONE) state = State.DONE;
        return builder.state() == Builder.State.FAILED ? failed(g, builder.why()) : act;
    }

    /** Puts the floor for the next step into the air, or null when that is there. */
    private Act lay(Game g) {
        since++;
        int i = way.way().indexOf(Walk.feet(g));
        if (i < 0 || i + 1 >= way.way().size() || !g.onGround()) return null;
        Cell c = way.way().get(i + 1).up(-1);
        if (!way.put().contains(c)) return null;
        if (g.at(c).firm()) {
            sequence = -1;
            tried = 0;
            return null;
        }
        double dx = c.middleX() - g.x(), dz = c.middleZ() - g.z();
        Act look = new Act((float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(Math.atan2(g.eye() - c.y() - 1, Math.hypot(dx, dz))), false, false, true, null);
        if (sequence >= 0) {
            waited = g.answered(sequence) ? Math.max(waited, ANSWER) + 1 : waited + 1;
            if (waited <= (g.answered(sequence) ? ANSWER + AFTER : ANSWER)) return look;
            sequence = -1;
            if (++tried >= TRIES) return failed(g, "the server takes no block beside it");
        }
        if (!g.hold(Stuff.FILLER)) return since > ANSWER + pace ? failed(g, "it has no blocks for the way to the rock") : look;
        // A server that takes few of them gets asked less and less often.
        if (since < pace + SLOWER * tried * tried) return look;
        // By turns, because some servers take only one of them.
        Side side = tried % 2 == 1 ? Side.UP : AirStep.against(dx, dz);
        g.click(new Reach.Spot(c, side, c.middleX(), c.y() + 0.5, c.middleZ()), null, Kind.OBSIDIAN);
        sequence = g.sequence();
        waited = since = 0;
        return look;
    }

    private Act failed(Game g, String text) {
        state = State.FAILED;
        why = text;
        return Act.still(g);
    }

    /** The nearest place of the tunnel that something has run into, or null. */
    private Cell flows(Game g) {
        Cell best = null;
        for (int i = 0; i < way.way().size(); i++) for (int up = 0; up < 3; up++) {
            Cell c = way.way().get(i).up(up);
            if (Hollow.hot(g.at(c)) && (best == null || far(g, c) < far(g, best))) best = c;
        }
        return best;
    }
    private static double far(Game g, Cell c) { return Math.hypot(Math.hypot(c.middleX() - g.x(), c.middleZ() - g.z()), c.y() + 0.5 - g.eye()); }

    private PortalPlan.Job next(Game g, Cell feet) {
        var all = way.way();
        if (at + 1 < all.size() && feet.equals(all.get(at + 1))) at++;
        if (!feet.equals(all.get(at))) {
            at = all.indexOf(feet);
            if (at < 0) return stuck("it was pushed off its way");
        }
        boolean end = at + 1 == all.size();
        Cell to = end ? null : all.get(at + 1);
        if (!end && !Walk.holds(g, to.up(-1))) return stuck("the floor is gone");
        // Before it breaks through. What it saw from far off may have been filled since then.
        if (at + 2 >= all.size() && !Hollow.wide(g, way)) return stuck("there is no room behind it any more");
        for (Cell c : !end ? Hollow.cells(feet, to) : way.room() == null ? List.<Cell>of() : Hollow.above(feet)) {
            if (!Hollow.safe(g, c)) return stuck("there is something bad beside the next block");
            if (g.at(c) == Kind.AIR) continue;
            if (g.at(c) != Kind.PLANT && !Hollow.digs(g, c)) return stuck("something else is in the way now");
            var spot = Reach.any(g, feet.middleX(), PortalPlan.eyes(g, feet), feet.middleZ(), c);
            if (spot == null) return stuck("it can't see the next block");
            return new PortalPlan.Job(PortalPlan.What.DIG, c, g.at(c) == Kind.PLANT ? null : Stuff.PICKAXE, spot, null);
        }
        return new PortalPlan.Job(end ? PortalPlan.What.DONE : PortalPlan.What.WALK, to, null, null, null);
    }

    private static PortalPlan.Job stuck(String why) { return new PortalPlan.Job(PortalPlan.What.STUCK, null, null, null, why); }
}
