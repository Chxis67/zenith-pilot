package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;

/**
 * The way out of a cave: up through the rock until it can take off, with a block put below it each time, so that nothing
 * follows. It looks for the whole way before the first block, and goes sideways around everything it must not open.
 * Every step is looked at again right before it, because the way there may have changed the world.
 */
public final class DigUp implements Builder.Plan {
    private static final int AROUND = 16, MOST = 30_000, MOST_STAIRS = 100_000, SEARCHES = 12;
    /** Of ten blocks that it digs, at least this many tenths end up in the bag. */
    private static final double GIVES = 0.8;
    /** What falls needs this long until it lies again. */
    private static final int FALLS = 25, EACH_FALLS = 4;
    private static final int HIGHEST_PILE = 24, WITHOUT = 40;
    private static final double WALK = 1, DIG = 2, PUT = 2, FALLING = 4, PER_BLOCK = 6;
    /** A bit more than a step costs, or it would look at every other way below first. */
    private static final double PER_STEP = 9;
    /** Up through the air takes a block and gives none, so it rather goes up in the wall. */
    private static final double IN_AIR = 4, SHORT = 40;

    /** @param cleared what lay loose above it has come down already */
    private record Place(Cell feet, boolean cleared) { }
    private record Open(Place place, double cost, double guess) { }

    private final Predicate<Cell> up;
    /** Steps cut into the rock, which it can go down again, or null for blocks below itself. Tells the height it wants to get to. */
    private final IntBinaryOperator stairs;
    private List<Place> way;
    /** At the start too: before a disconnect something may have begun to fall. */
    private int wait = 2 * FALLS;
    private int at, searches, gathered;

    /** @param up whether it can take off from there */
    public DigUp(Predicate<Cell> up) { this(up, null); }

    /** @param stairs the height to get to around there, or {@link Integer#MIN_VALUE}. That isn't under the sky */
    DigUp(Predicate<Cell> up, IntBinaryOperator stairs) {
        this.up = up;
        this.stairs = stairs;
    }

    private boolean there(Blocks b, Cell c) { return (stairs != null || sky(b, c)) && up.test(c); }

    @Override public PortalPlan.Job next(Game g, Cell feet) {
        if (wait > 0) {
            wait--;
            return job(PortalPlan.What.WAIT, null);
        }
        if (there(g, feet)) return job(PortalPlan.What.DONE, null);
        if (way != null && at + 1 < way.size() && way.get(at + 1).feet.equals(feet)) at++;
        var step = way == null || at + 1 >= way.size() || !way.get(at).feet.equals(feet) ? null : step(g, feet, way.get(at + 1).feet);
        if (step == null) {
            if (++searches > SEARCHES) return stuck("the way up kept changing");
            way = search(g, feet, IN_AIR);
            // In a high cave it may have to go to the wall for it.
            if (way != null && !enough(g, g.has(Stuff.FILLER))) way = search(g, feet, SHORT);
            at = 0;
            if (way == null) return stuck("there is no safe way up");
            if (!enough(g, g.has(Stuff.FILLER))) return stuck("there isn't enough to build with in this cave");
            step = step(g, feet, way.get(1).feet);
            if (step == null) return stuck("there is no safe way up");
        }
        return step;
    }

    /** Whether there is always a block to put below it. Up on a pillar in a high cave it is too late to notice. */
    private boolean enough(Blocks b, double has) {
        if (stairs != null) return true;
        for (int i = 1; i < way.size(); i++) {
            Cell from = way.get(i - 1).feet, to = way.get(i).feet;
            boolean up = to.x() == from.x() && to.z() == from.z();
            for (Cell c : up ? List.of(to.up(1)) : List.of(to, to.up(1))) if (b.at(c) == Kind.GROUND) has += GIVES;
            if (up && --has < 0) return false;
        }
        return true;
    }

    /** The first thing to do for getting from one place to the next, or null when that doesn't work any more. */
    private PortalPlan.Job step(Game g, Cell feet, Cell to) {
        if (to.y() == feet.y() + 1 && to.x() == feet.x() && to.z() == feet.z()) {
            if (up(g, new Place(feet, false), 0) == null) return null;
            Cell above = feet.up(2);
            if (g.at(above) != Kind.AIR) return dig(g, feet, above);
            if (g.at(feet) != Kind.AIR) return dig(g, feet, feet);
            if (g.has(Stuff.FILLER) == 0) return gather(g, feet);
            gathered = 0;
            return new PortalPlan.Job(PortalPlan.What.STEP, feet, Stuff.FILLER, null, null);
        }
        // Not a way round either, because then it would leave this one.
        if (to.y() == feet.y() + 1 && stairs != null && !to.equals(Walk.next(g, feet, to))) {
            if (stair(g, feet, to) == null) return null;
            for (Cell c : List.of(feet.up(2), to, to.up(1))) if (g.at(c) != Kind.AIR) return dig(g, feet, c);
            return null;
        }
        if (to.y() != feet.y()) return Walk.next(g, feet, to) == null ? null : job(PortalPlan.What.WALK, to);
        if (side(g, feet, to) == null) return null;
        Cell head = to.up(1), over = to.up(2);
        if (g.at(head) != Kind.AIR) return dig(g, feet, head);
        // From here, so that it doesn't come down on it.
        if (g.at(over).full() && (loose(g.at(over)) || loose(g.at(over.up(1))))) return dig(g, feet, over);
        if (g.at(to) != Kind.AIR && g.at(to) != Kind.PLANT) return dig(g, feet, to);
        return job(PortalPlan.What.WALK, to);
    }

    private PortalPlan.Job dig(Game g, Cell feet, Cell c) {
        Reach.Spot spot = Reach.any(g, feet.middleX(), PortalPlan.eyes(g, feet), feet.middleZ(), c);
        if (spot == null) return null;
        if (loose(g.at(c)) || loose(g.at(c.up(1)))) {
            // One after the other, from the lowest on.
            int high = 1;
            while (loose(g.at(c.up(high)))) high++;
            wait = FALLS + EACH_FALLS * high;
        }
        return new PortalPlan.Job(PortalPlan.What.DIG, c, g.at(c) == Kind.PLANT ? null : Stuff.PICKAXE, spot, null);
    }

    /** Nothing to put below it, so it takes something from the wall. */
    private PortalPlan.Job gather(Game g, Cell feet) {
        if (++gathered > WITHOUT) return stuck("there is nothing to build with");
        // What it has just dug may not be in the bag yet.
        if (gathered % 10 != 0) return job(PortalPlan.What.WAIT, null);
        for (Side s : Side.FLAT) {
            Cell c = feet.to(s).up(1);
            if (g.at(c) != Kind.GROUND || !safe(g, c) || loose(g.at(c.up(1)))) continue;
            var dig = dig(g, feet, c);
            if (dig != null) return dig;
        }
        return stuck("there is nothing to build with");
    }

    private static PortalPlan.Job job(PortalPlan.What what, Cell c) { return new PortalPlan.Job(what, c, null, null, null); }
    private static PortalPlan.Job stuck(String why) { return new PortalPlan.Job(PortalPlan.What.STUCK, null, null, null, why); }

    // ---- the search ----

    private List<Place> search(Blocks b, Cell start, double inAir) {
        List<Place> way = search(b, start, inAir, false);
        // In thick woods there is only room above all the tops, and looking at every place below them takes too long.
        return way != null || stairs != null ? way : search(b, start, inAir, true);
    }

    /** @param tops goes straight for the highest thing around instead of the lowest open ground */
    private List<Place> search(Blocks b, Cell start, double inAir, boolean tops) {
        int goal = tops ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (int dx = -AROUND; dx <= AROUND; dx += 4) for (int dz = -AROUND; dz <= AROUND; dz += 4) {
            int top = stairs == null ? b.top(start.x() + dx, start.z() + dz) : stairs.applyAsInt(start.x() + dx, start.z() + dz);
            if (top != Integer.MIN_VALUE) goal = tops ? Math.max(goal, top) : Math.min(goal, top);
        }
        Map<Place, Place> from = new HashMap<>();
        Map<Place, Double> costs = new HashMap<>();
        PriorityQueue<Open> open = new PriorityQueue<>((p, q) -> Double.compare(p.guess, q.guess));
        Place first = new Place(start, false);
        costs.put(first, 0.0);
        open.add(new Open(first, 0, 0));
        for (int n = 0; !open.isEmpty() && n < (stairs == null ? MOST : MOST_STAIRS); n++) {
            Open o = open.remove();
            Place p = o.place;
            if (o.cost > costs.get(p)) continue;
            Cell c = p.feet;
            if (!p.equals(first) && there(b, c)) {
                List<Place> all = new ArrayList<>();
                for (Place q = p; q != null; q = from.get(q)) all.add(q);
                Collections.reverse(all);
                return all;
            }
            Move m = stairs == null ? up(b, p, inAir) : null;
            if (m != null) reach(m, o, from, costs, open, goal);
            for (Side s : Side.FLAT) {
                Cell to = c.to(s);
                if (Math.abs(to.x() - start.x()) > AROUND || Math.abs(to.z() - start.z()) > AROUND) continue;
                m = side(b, c, to);
                if (m != null) reach(m, o, from, costs, open, goal);
                m = stairs != null && !above(p, to, from) ? stair(b, c, to.up(1)) : null;
                if (m != null) reach(m, o, from, costs, open, goal);
                for (int dy = -1; dy <= 1; dy += 2) {
                    Cell step = to.up(dy);
                    if (clear(b, step) && clear(b, step.up(1)) && clear(b, dy > 0 ? c.up(2) : step.up(2)) && b.at(step.up(-1)).firm()) reach(new Move(new Place(step, false), 2 * WALK), o, from, costs, open, goal);
                }
            }
        }
        return null;
    }

    private record Move(Place to, double cost) { }

    /** Whether that would stand on what the last steps have to cut away. */
    private static boolean above(Place p, Cell to, Map<Place, Place> from) {
        for (int i = 0; i < 4 && p != null; i++, p = from.get(p)) if (p.feet.x() == to.x() && p.feet.z() == to.z()) return true;
        return false;
    }

    /** One up and to the side. Null when that isn't safe. Nothing loose may hang above it, because there is nowhere to go while it comes down. */
    private static Move stair(Blocks b, Cell c, Cell to) {
        if (!b.at(to.up(-1)).firm() || loose(b.at(to.up(-1)))) return null;
        double cost = 2 * WALK;
        for (Cell q : List.of(c.up(2), to, to.up(1))) {
            Kind k = b.at(q);
            if (!passes(b, q) || loose(k) || loose(b.at(q.up(1)))) return null;
            cost += k == Kind.AIR ? 0 : DIG;
        }
        return new Move(new Place(to, false), cost);
    }

    private void reach(Move m, Open o, Map<Place, Place> from, Map<Place, Double> costs, PriorityQueue<Open> open, int goal) {
        double cost = o.cost + m.cost;
        if (cost >= costs.getOrDefault(m.to, Double.POSITIVE_INFINITY)) return;
        costs.put(m.to, cost);
        from.put(m.to, o.place);
        open.add(new Open(m.to, cost, cost + (stairs == null ? PER_BLOCK : PER_STEP) * Math.max(0, goal - m.to.feet.y())));
    }

    /** One block up on the spot. Null when that isn't safe. */
    private static Move up(Blocks b, Place p, double inAir) {
        Cell c = p.feet, above = c.up(2);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy < 2; dy++) if (b.at(c.add(dx, dy, dz)) == Kind.PORTAL) return null;
        int pile = p.cleared ? pile(b, c) : Integer.MIN_VALUE;
        double cost = PUT;
        if (above.y() > pile) {
            Kind k = b.at(above);
            if (!passes(b, above) || loose(k) || loose(b.at(above.up(1)))) return null;
            cost += k == Kind.GROUND ? DIG : inAir;
        }
        return new Move(new Place(c.up(1), pile > above.y()), cost);
    }

    /** The place beside it on the same level. What lies loose above that comes down before it goes there. */
    private static Move side(Blocks b, Cell c, Cell to) {
        Cell head = to.up(1), over = to.up(2);
        if (!b.at(to.up(-1)).firm() || !passes(b, to) || !passes(b, head) || loose(b.at(c.up(2)))) return null;
        double cost = WALK + (b.at(to) == Kind.AIR ? 0 : DIG) + (b.at(head) == Kind.AIR ? 0 : DIG);
        boolean falls = loose(b.at(over)) || b.at(over).full() && loose(b.at(over.up(1)));
        if (!falls) return new Move(new Place(to, false), cost);
        int top = pile(b, to);
        if (top - over.y() > HIGHEST_PILE) return null;
        for (Cell q = over; q.y() <= top; q = q.up(1)) {
            if (!passes(b, q)) return null;
            cost += FALLING;
        }
        return new Move(new Place(to, true), cost);
    }

    /** Height of the highest block that comes down when the one above the head is gone. */
    private static int pile(Blocks b, Cell feet) {
        int y = feet.y() + 2;
        if (!loose(b.at(feet.x(), y, feet.z()))) y++;
        while (loose(b.at(feet.x(), y, feet.z()))) y++;
        return y - 1;
    }

    static boolean loose(Kind k) { return k == Kind.SAND || k == Kind.GRAVEL; }

    private static boolean clear(Blocks b, Cell c) { return (b.at(c) == Kind.AIR || b.at(c) == Kind.PLANT) && safe(b, c); }

    /** Whether it can be there, after digging when needed. */
    private static boolean passes(Blocks b, Cell c) {
        Kind k = b.at(c);
        return (k == Kind.AIR || k == Kind.PLANT || k == Kind.GROUND || k == Kind.BLOCK || loose(k)) && safe(b, c);
    }

    /** Nothing beside it that would come in. */
    private static boolean safe(Blocks b, Cell c) {
        for (Side s : Side.values()) {
            Kind k = b.at(c.to(s));
            if (k == Kind.LAVA || k == Kind.WATER || k == Kind.FIRE || k == Kind.UNKNOWN) return false;
        }
        return true;
    }

    /** Nothing above it at all. The highest block it was told of may be gone by now. */
    static boolean sky(Blocks b, Cell c) {
        int top = b.top(c.x(), c.z());
        if (top == Integer.MIN_VALUE) return false;
        for (int y = c.y(); y < top; y++) if (!b.at(c.x(), y, c.z()).free()) return false;
        return true;
    }
}
