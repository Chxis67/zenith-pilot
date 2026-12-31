package dev.chxis.zenithpilot.ground;

import java.util.List;
import java.util.stream.Stream;

/**
 * Makes a place beside a portal that has none to step out to. The game puts one on a ledge or into a gap one block wide when it
 * finds nothing better. It digs two blocks away, or puts one in the air to stand on, from inside the portal. When it stands
 * in lava or water, not deeper than one block, one goes in there on either side, and it steps up onto that.
 */
public final class WayOut {
    public enum State { WORKING, DONE, FAILED }

    /** @param floor what is missing to stand on, or null. What only lies there is dug away first */
    record Opening(List<Cell> dig, Cell floor, int cost) { }

    private static final int TRIES = 2, NO_ANSWER = 100, AFTER = 5, LONGEST = 1200;
    /** Digging two blocks away is surer than putting one in the air. */
    private static final int PUT = 3;

    private final int pace;
    private int since, waiting = -1, waited, ticks, refused;
    private State state = State.WORKING;
    private String why = "";
    /** Where magma was. The hole would do to step out, but not to take off from between the rest of it. */
    private Cell hole;
    private Cell putAt;

    /** @param pace ticks from one block to the next, at least */
    public WayOut(int pace) { this.pace = pace; }

    public State state() { return state; }
    public String why() { return why; }

    /** The easiest one, or null when it is beside lava or behind something that can't be dug. */
    static Opening find(Blocks b, Cell feet) {
        if (b.at(feet) != Kind.PORTAL) return null;
        Opening best = null;
        for (Side s : Side.FLAT) {
            Cell out = feet.to(s), head = out.up(1), floor = out.up(-1);
            // To the sides there is the frame, or the rest of the portal.
            if (b.at(out) == Kind.PORTAL || b.at(feet.to(s.opposite())) == Kind.PORTAL) continue;
            List<Cell> dig = Stream.of(head, out).filter(c -> !b.at(c).free()).toList();
            if (!dig.stream().allMatch(c -> digs(b.at(c))) || hot(b, out) || hot(b, head) || b.at(head.up(1)) == Kind.SAND || b.at(head.up(1)) == Kind.GRAVEL) continue;
            Kind on = b.at(floor);
            // Magma burns whoever stands on it. It goes, and a block comes there.
            boolean lies = on == Kind.PLANT || on == Kind.SCRAP || on == Kind.HARM && !hot(b, floor);
            if (!on.floor() && on != Kind.AIR && !lies || on.floor() && !Walk.holds(b, floor)) continue;
            if (lies) dig = Stream.concat(dig.stream(), Stream.of(floor)).toList();
            int cost = dig.size() + (on.floor() ? 0 : PUT);
            if (best == null || cost < best.cost) best = new Opening(dig, on.floor() ? null : floor, cost);
        }
        return best;
    }

    /** Lava or water on one side that a block goes into, or null when that doesn't lead out either. The side behind it first, where it would slide to on the way back. */
    static Cell pave(Blocks b, Cell feet) {
        // The same when it has just gone out, but then only where it can take off from.
        // In lava already, anything dry will do.
        boolean lit = b.at(feet) == Kind.PORTAL, in = b.at(feet) == Kind.LAVA;
        if (!lit && !in && !b.at(feet).free() || !b.at(feet.up(2)).free()) return null;
        for (Side s : Side.FLAT) {
            Cell out = feet.to(s), back = feet.to(s.opposite());
            if (b.at(out) == Kind.PORTAL || b.at(back) == Kind.PORTAL || !pool(b.at(out)) && !b.at(out).firm()) continue;
            if (!lit && !in && (!b.at(out.up(3)).free() || !b.at(out.up(4)).free())) continue;
            if (!b.at(out.up(1)).free() || !b.at(out.up(2)).free() || flows(b, out.up(1)) || flows(b, out.up(2))) continue;
            if (lit && pool(b.at(back))) return back; // nothing slides back into one that is out
            if (pool(b.at(out))) return out;
        }
        return null;
    }

    private static boolean pool(Kind k) { return k == Kind.LAVA || k == Kind.WATER; }

    private static boolean flows(Blocks b, Cell c) {
        for (Side s : Side.values()) if (s != Side.DOWN && (b.at(c.to(s)) == Kind.LAVA || b.at(c.to(s)) == Kind.FIRE || b.at(c.to(s)) == Kind.WATER)) return true;
        return false;
    }

    private static boolean digs(Kind k) { return k == Kind.GROUND || k == Kind.BLOCK || k == Kind.SAND || k == Kind.GRAVEL || k == Kind.LOW || k == Kind.SCRAP; }

    /** Something beside it would run in. */
    private static boolean hot(Blocks b, Cell c) {
        for (Side s : Side.values()) {
            Kind k = s == Side.DOWN ? Kind.AIR : b.at(c.to(s));
            if (k == Kind.LAVA || k == Kind.WATER || k == Kind.FIRE || k == Kind.UNKNOWN) return true;
        }
        return false;
    }

    /** Once per tick, standing in the portal. */
    public Act tick(Game g) {
        since++;
        if (state != State.WORKING) return Act.still(g);
        if (++ticks > LONGEST) return end(g, State.FAILED, "it took too long");
        Cell feet = Walk.feet(g);
        boolean fill = hole != null && g.at(hole).free() && g.has(Stuff.FILLER) > 0, open = !fill && (g.at(feet) == Kind.PORTAL ? !Walk.exits(g, feet).isEmpty() : Arrival.aside(g, feet) != null);
        if (waiting >= 0) {
            waited++;
            if (!g.answered(waiting) && waited < NO_ANSWER || !open && waited < AFTER) return Act.still(g);
            waiting = -1;
            if (!open && !g.at(putAt).full() && ++refused >= TRIES) return end(g, State.FAILED, "the server doesn't take a block in the air");
        }
        if (open) return g.answered(g.sequence()) ? end(g, State.DONE, "") : Act.still(g);
        if (fill) return put(g, hole);
        Opening way = find(g, feet);
        if (way == null) {
            Cell pool = pave(g, feet);
            return pool == null ? end(g, State.FAILED, "nothing beside it can be opened safely") : put(g, pool);
        }
        if (way.dig.isEmpty()) return put(g, way.floor);
        if (g.at(way.dig.getFirst()) == Kind.HARM) hole = way.dig.getFirst();
        return dig(g, way.dig.getFirst());
    }

    /** Puts a block into what has run in there. The answer to the last one comes first. */
    Act close(Game g, Cell c) {
        since++;
        if (waiting >= 0) {
            if (!g.answered(waiting) && ++waited < NO_ANSWER) return Act.still(g);
            waiting = -1;
        }
        return put(g, c);
    }

    private Act end(Game g, State how, String text) {
        state = how;
        why = text;
        return Act.still(g);
    }

    private Act dig(Game g, Cell c) {
        Blocks b = through(g);
        Reach.Spot spot = b.at(c).full() ? Reach.any(b, g.x(), g.eye(), g.z(), c) : middle(g, b, c);
        if (spot == null) return end(g, State.FAILED, "it can't see what to dig");
        if (g.has(Stuff.PICKAXE) == 0) return end(g, State.FAILED, "it has no pickaxe left");
        Act look = Act.look(spot.yaw(g.x(), g.z()), spot.pitch(g.x(), g.eye(), g.z()));
        if (!g.hold(Stuff.PICKAXE)) return look;
        var hit = Reach.looking(b, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        return hit == null || !hit.on().equals(c) ? look : new Act(look.yaw(), look.pitch(), false, false, false, c);
    }

    /** The portal is thin, and it stands in it. It hides nothing, and lava and water are clicked through. */
    private static Blocks through(Blocks b) {
        return new Blocks() {
            @Override public Kind at(int x, int y, int z) { return b.at(x, y, z) == Kind.PORTAL || pool(b.at(x, y, z)) ? Kind.AIR : b.at(x, y, z); }
            @Override public int top(int x, int z) { return b.top(x, z); }
        };
    }

    /** Anywhere else it could look past a fence. */
    private static Reach.Spot middle(Game g, Blocks b, Cell c) {
        double[] m = g.middle(c);
        var hit = Reach.ray(b, g.x(), g.eye(), g.z(), m[0] - g.x(), m[1] - g.eye(), m[2] - g.z());
        return hit == null || !hit.on().equals(c) ? null : new Reach.Spot(c, hit.side(), m[0], m[1], m[2]);
    }

    private Act put(Game g, Cell c) {
        if (c == null) return Act.still(g);
        Blocks b = through(g);
        Reach.Spot spot = Reach.put(b, g.x(), g.eye(), g.z(), c);
        boolean air = spot == null;
        if (air) spot = Reach.air(b, g.x(), g.eye(), g.z(), c, Math.abs(c.middleZ() - g.z()) > Math.abs(c.middleX() - g.x()));
        if (spot == null) return end(g, State.FAILED, "it can't see where to put a block");
        if (g.has(Stuff.FILLER) == 0) return end(g, State.FAILED, "it has no block to spare");
        Act look = Act.look(spot.yaw(g.x(), g.z()), spot.pitch(g.x(), g.eye(), g.z()));
        if (!g.hold(Stuff.FILLER) || since < pace) return look;
        if (Math.abs(look.pitch() - g.pitch()) > 0.3 || Math.abs(Math.IEEEremainder(look.yaw() - g.yaw(), 360)) > 0.3) return look;
        var hit = Reach.looking(b, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        if (!air && (hit == null || !hit.on().to(hit.side()).equals(c))) return look;
        g.click(air ? spot : hit, c, Kind.BLOCK);
        waiting = g.sequence();
        putAt = c;
        waited = since = 0;
        return look;
    }
}
