package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Closes a finished frame in from the inside, before it is lit, so that no ghast sees who waits in it. A fireball would put the
 * portal out. The other way round, it digs a way out of one that is closed in, for whoever comes back through it.
 */
public final class Cover {
    /** Both columns, in front and behind. A ghast looks for the eyes, so only their row is closed: the other two don't help any more. */
    public static final int CELLS = 4;
    private static final int EYES = 2;
    private static final int TRIES = 2, NO_ANSWER = 60, AFTER = 3, LONGEST = 600;

    private final List<Cell> cells;
    private final Stuff stuff;
    private final Map<Cell, Integer> failed = new HashMap<>();
    private final int most, pace, airPace;
    private int since = 1000, waiting = -1, waited, ticks, refused, put;
    private boolean inAir, done;
    private Cell now;

    /**
     * @param most    blocks it may use
     * @param pace    ticks from one block to the next, at least
     * @param airPace the same when nothing is there to click on
     */
    public Cover(Frame f, int most, int pace, int airPace) { this(around(f), Stuff.HARD, most, pace, airPace); }

    public Cover(List<Cell> cells, Stuff stuff, int most, int pace, int airPace) {
        this.cells = cells;
        this.stuff = stuff;
        this.most = most;
        this.pace = pace;
        this.airPace = airPace;
    }

    private static List<Cell> around(Frame f) {
        List<Cell> all = new ArrayList<>();
        for (int off = -1; off <= 1; off += 2) for (int column = 2; column >= 1; column--) all.add(f.before(column, EYES, off));
        return all;
    }

    /** All that could be closed is closed. It never fails: what stays open only makes it less safe. */
    public boolean done() { return done; }
    /** How many blocks it has put. */
    public int blocks() { return put; }

    /** Once per tick, standing inside the frame where it is lit from. */
    public Act tick(Game g) {
        since++;
        if (done) return Act.still(g);
        if (++ticks > LONGEST) return end(g);
        if (waiting >= 0) {
            waited++;
            boolean answered = g.answered(waiting);
            if (!answered && waited < NO_ANSWER) return Act.still(g);
            if (!answered) return end(g);
            if (g.at(now).firm()) {
                put++;
                refused = 0;
            } else {
                if (waited < AFTER + pace) return Act.still(g);
                failed.merge(now, 1, Integer::sum);
                // One that takes none in the air won't take the next. Building them up from the floor takes too long.
                if (inAir && ++refused >= TRIES) return end(g);
            }
            waiting = -1;
        }
        if (put >= most || g.has(stuff) == 0) return end(g);
        now = null;
        Reach.Spot spot = null;
        for (Cell c : cells) {
            if (g.at(c) != Kind.AIR || failed.getOrDefault(c, 0) >= TRIES || Reach.overlaps(c, g.x(), g.y(), g.z())) continue;
            spot = Reach.put(g, g.x(), g.eye(), g.z(), c);
            now = c;
            break;
        }
        if (now == null) return end(g);
        inAir = spot == null;
        Act look = inAir ? Act.still(g) : Act.look(spot.yaw(g.x(), g.z()), spot.pitch(g.x(), g.eye(), g.z()));
        if (!g.hold(stuff) || since < (inAir ? airPace : pace)) return look;
        if (inAir) g.click(new Reach.Spot(now, facing(g, now), now.middleX(), now.y() + 0.5, now.middleZ()), null, Kind.OBSIDIAN);
        else {
            var hit = Reach.looking(g, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
            if (hit == null || !hit.on().to(hit.side()).equals(now)) return look;
            g.click(hit, now, Kind.OBSIDIAN);
        }
        waiting = g.sequence();
        waited = since = 0;
        return look;
    }

    private static Side facing(Game g, Cell c) {
        double dx = g.x() - c.middleX(), dz = g.z() - c.middleZ();
        return Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Side.EAST : Side.WEST : dz > 0 ? Side.SOUTH : Side.NORTH;
    }

    private Act end(Game g) {
        done = true;
        return Act.still(g);
    }

    // ---- out again ----

    /** Whether someone stands at the bottom of a portal that has been closed in like this. */
    public static boolean shut(Blocks b, Cell feet) { return b.at(feet) == Kind.PORTAL && Walk.exits(b, feet).isEmpty() && way(b, feet) != null; }

    /** What it put at eye height on a side with a floor, or null. The frame may be let into that by one. What is closed further down is somebody else's. */
    private static Cell way(Blocks b, Cell feet) {
        for (Side s : Side.FLAT) {
            Cell c = feet.to(s);
            // Where the portal goes on to one side, the frame is on the other.
            if (b.at(c) == Kind.PORTAL || b.at(feet.to(s.opposite())) == Kind.PORTAL || !b.at(c.up(-1)).floor() && !b.at(c.up(-2)).floor() || beside(b, c)) continue;
            if (b.at(c).free() && b.at(c.up(1)).firm()) return c.up(1);
        }
        return null;
    }

    private static boolean beside(Blocks b, Cell c) {
        for (Side s : Side.values()) for (int up = 0; up < 2; up++) {
            Kind k = b.at(c.up(up).to(s));
            if (k == Kind.LAVA || k == Kind.FIRE) return true;
        }
        return false;
    }

    /** One tick of digging out, or null when there is nothing to dig. */
    public static Act open(Game g) {
        Cell feet = Walk.feet(g), to = shut(g, feet) ? way(g, feet) : null;
        if (to == null) return null;
        return dig(g, to);
    }

    /** One tick of digging that away, or null when it doesn't reach it. */
    public static Act dig(Game g, Cell to) {
        Reach.Spot spot = Reach.any(g, g.x(), g.eye(), g.z(), to);
        if (spot == null) return null;
        Act look = Act.look(spot.yaw(g.x(), g.z()), spot.pitch(g.x(), g.eye(), g.z()));
        if (!g.hold(Stuff.PICKAXE)) return look;
        var hit = Reach.looking(g, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        return hit == null || !hit.on().equals(to) ? look : new Act(look.yaw(), look.pitch(), false, false, false, to);
    }
}
