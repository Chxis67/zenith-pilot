package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Puts all of a portal that is missing from one place in front of it, without waiting for the answer to a block before the
 * next one. Where nothing is beside a block yet, it clicks on the empty place itself. A server or an anti-cheat that doesn't
 * want that puts nothing there, and then it leaves the rest to the way with corners and steps.
 */
final class Burst {
    enum State { WORKING, DONE, FAILED }

    /** Only the first of a side and of the top have nothing beside them. One of those is the very first, so that its answer is there early. */
    private static final int[][] ORDER = {{0, 3}, {1, 0}, {2, 0}, {0, 2}, {0, 1}, {3, 3}, {3, 2}, {3, 1}, {1, 4}, {2, 4}};
    /** The same for who stands one higher, on a platform in the air: from there a block hides the one below it. */
    private static final int[][] HIGHER = {{0, 1}, {1, 0}, {2, 0}, {0, 2}, {0, 3}, {3, 1}, {3, 2}, {3, 3}, {1, 4}, {2, 4}};
    private static final int REFUSED = 2, LOST = 8;
    /** The blocks come a little after the answer. Without one for longer than this it was lost. */
    private static final int AFTER = 5, NO_ANSWER = 100;
    private static final int NOTHING = 20, LONGEST = 600;
    private static final double AIMED = 0.3;

    private static final class Click {
        final Cell cell;
        final int number;
        final boolean air;
        int waited, late;

        Click(Cell cell, int number, boolean air) {
            this.cell = cell;
            this.number = number;
            this.air = air;
        }
    }

    private record Next(Cell cell, Reach.Spot spot, boolean air) { }

    private final Frame f;
    private final int pace;
    private final List<Click> open = new ArrayList<>();
    /** Whether a block in the air has ever stayed. */
    private boolean air;
    private int since = 100, ticks, nothing, clicks, lost, refusedInAir, refusedBeside;
    private State state = State.WORKING;

    Burst(Frame f, int pace) {
        this.f = f;
        this.pace = pace;
    }

    State state() { return state; }
    /** For another go after this one, with what is known by now. */
    Burst again() {
        Burst b = new Burst(f, pace);
        b.air = air;
        return b;
    }
    int clicks() { return clicks; }
    /** Clicks without an answer. */
    boolean waiting() { return !open.isEmpty(); }

    Act tick(Game g, boolean alive) {
        since++;
        answers(g, alive);
        if (refusedInAir >= REFUSED || refusedBeside >= REFUSED || lost >= LOST || ++ticks > LONGEST) return end(g, State.FAILED);
        Next next = next(g);
        if (next == null) {
            if (!open.isEmpty()) return Act.still(g);
            if (!missing(g)) return end(g, State.DONE);
            return ++nothing > NOTHING ? end(g, State.FAILED) : Act.still(g);
        }
        nothing = 0;
        Act look = aim(g, next);
        if (!g.hold(Stuff.OBSIDIAN) || since < pace || !aimed(g, next, look)) return look;
        g.click(next.spot, next.cell, Kind.OBSIDIAN);
        open.add(new Click(next.cell, g.sequence(), next.air));
        since = 0;
        clicks++;
        // The way to the next one goes out in the same tick.
        next = next(g);
        return next == null ? look : aim(g, next);
    }

    private Act end(Game g, State how) {
        // What is still on its way may change what the other way has to do.
        if (how == State.DONE || open.isEmpty()) state = how;
        return Act.still(g);
    }

    private boolean missing(Game g) {
        for (int[] o : ORDER) if (g.at(f.cell(o)) == Kind.AIR) return true;
        return false;
    }

    private void answers(Game g, boolean alive) {
        for (Iterator<Click> i = open.iterator(); i.hasNext(); ) {
            Click c = i.next();
            boolean answered = g.answered(c.number);
            if (alive) c.waited++;
            if (!answered && c.waited <= NO_ANSWER) continue;
            boolean there = answered && g.at(c.cell) == Kind.OBSIDIAN;
            if (!there && answered && ++c.late <= AFTER) continue;
            i.remove();
            if (there) {
                if (c.air) {
                    air = true;
                    refusedInAir = 0;
                } else refusedBeside = 0;
            } else {
                lost++;
                if (c.air) refusedInAir++;
                else refusedBeside++;
            }
        }
    }

    private boolean open(Cell c) {
        for (Click k : open) if (k.cell.equals(c)) return true;
        return false;
    }

    private Next next(Game g) {
        boolean asked = false;
        for (Click k : open) asked |= k.air && !air;
        for (int[] o : g.y() < f.start().y() + 0.9 ? ORDER : HIGHER) {
            Cell c = f.cell(o);
            if (g.at(c) != Kind.AIR || open(c) || Reach.overlaps(c, g.x(), g.y(), g.z())) continue;
            Reach.Spot beside = Reach.put(g, g.x(), g.eye(), g.z(), c);
            // Until one in the air has stayed, nothing is built on it and no other is tried.
            if (beside != null && !(asked && open(beside.on()))) return new Next(c, beside, false);
            if (beside != null || asked) continue;
            Reach.Spot in = Reach.air(g, g.x(), g.eye(), g.z(), c, f.alongX());
            if (in != null) return new Next(c, in, true);
        }
        return null;
    }

    private static Act aim(Game g, Next n) { return Act.look(n.spot.yaw(g.x(), g.z()), n.spot.pitch(g.x(), g.eye(), g.z())); }

    /** Whether the server already knows us to look there. */
    private static boolean aimed(Game g, Next n, Act look) {
        if (Math.abs(look.pitch() - g.pitch()) > AIMED || Math.abs(Math.IEEEremainder(look.yaw() - g.yaw(), 360)) > AIMED) return false;
        if (n.air) return true;
        var hit = Reach.looking(g, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        return hit != null && hit.on().equals(n.spot.on()) && hit.side() == n.spot.side();
    }
}
