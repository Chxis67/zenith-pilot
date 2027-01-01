package dev.chxis.zenithpilot.ground;

import java.util.List;

import static dev.chxis.zenithpilot.core.EnderChests.EACH;
import static dev.chxis.zenithpilot.core.EnderChests.KEPT;

/**
 * Makes obsidian out of the ender chests it carries: puts one next to itself, mines it, picks up what comes out, and so on until
 * there is enough. What counts is only the obsidian in the bag. It never mines a chest that it didn't put there itself.
 */
public final class ChestMine {
    public enum State { WORKING, DONE, FAILED }

    /** What has to be known after a disconnect. Everything else is seen from the world and the bag. */
    public static final class Kept {
        /** Where it has put one, or is about to, and nothing stood there before. Null when it is done with that one. */
        public Cell chest;
        /** What was in the bag right before that. */
        public int obsidian, chests;
        /** Since it landed: those it has put, those without any obsidian after that, refused ones, and ticks. */
        public int put, lost, refused, opened;
        public long ticks;
    }

    private static final int LOST = 3, REFUSED = 3, OPENED = 3, MOST = 10, LONGEST = 6000;
    /** Ticks after a chest is gone: until what came out can be picked up, until some of it is enough, and until it is lost. */
    private static final int COMES = 15, SOME = 60, GONE = 240;
    /** Blocks it walks for a good place or for what lies there, and how near it has to be to the chest. */
    private static final int WALKS = 6, NEAR = 3;
    /** Nothing may roll off further than this, and liquids are further away than that. */
    private static final int LEVEL = 2, DRY = 3;

    private final Kept kept;
    private final int goal, pace;
    private final Runnable save;
    private Builder builder;
    private Cell bad;
    /** When the chest was seen to be gone, in ticks, or -1. */
    private long gone = -1;
    private State state = State.WORKING;
    private String why = "", stuck;

    /**
     * @param goal obsidian to have in the bag in the end
     * @param pace ticks from one step to the next, at least
     * @param save keeps what has changed in {@link Kept}
     */
    public ChestMine(Kept kept, int goal, int pace, Runnable save) {
        this.kept = kept;
        this.goal = goal;
        this.pace = pace;
        this.save = save;
        builder = new Builder(this::next, pace);
    }

    public State state() { return state; }
    public String why() { return why; }
    /** Nothing is half done, so there is time to eat. */
    public boolean calm() { return builder.calm(); }
    /** Something else needed the hands. */
    public void again() { builder.again(); }
    /** Whether one of its own still stands there. */
    private boolean leaves(Game g) { return kept.chest != null && g.enderChest(kept.chest); }

    /** Once per tick, before the account moves. */
    public Act tick(Game g, boolean alive) {
        if (state != State.WORKING) return Act.still(g);
        if (++kept.ticks > LONGEST) return failed(g, "it took too long");
        if (g.window()) {
            // With it open nothing in the bag can be moved.
            g.closeWindow();
            if (++kept.opened >= OPENED) return failed(g, "a chest opened instead of being put down");
            return Act.still(g);
        }
        Act act = builder.tick(g, alive);
        if (builder.state() == Builder.State.DONE) state = State.DONE;
        if (builder.state() != Builder.State.FAILED) return act;
        if (stuck != null) return failed(g, stuck);
        // Another place may do, when this one was refused.
        boolean there = leaves(g);
        if (++kept.refused >= REFUSED) return failed(g, there ? "its ender chest doesn't break" : "the server takes no ender chest there: " + builder.why());
        if (kept.chest != null && !there && g.has(Stuff.CHEST) >= kept.chests) {
            bad = kept.chest;
            kept.chest = null;
        }
        save.run();
        builder = new Builder(this::next, pace);
        return Act.still(g);
    }

    private Act failed(Game g, String text) {
        state = State.FAILED;
        why = text;
        return Act.still(g);
    }

    private PortalPlan.Job next(Game g, Cell feet) {
        if (kept.chest != null) {
            PortalPlan.Job job = mine(g, feet, kept.chest);
            if (job != null) return job;
        }
        if (g.has(Stuff.OBSIDIAN) >= goal) return job(PortalPlan.What.DONE, null);
        if (kept.lost >= LOST) return stuck("no obsidian came into the bag after it had mined " + LOST + " of them");
        if (kept.put >= MOST) return stuck("it is still too little after " + MOST + " of them");
        if (g.has(Stuff.CHEST) <= KEPT) return stuck("only " + g.has(Stuff.CHEST) + " ender chests are left, and it keeps " + KEPT);
        if (g.has(Stuff.PLAIN_PICKAXE) == 0) return stuck("it has no " + Stuff.PLAIN_PICKAXE.name + " that isn't worn out");
        if (g.fits() < EACH) return stuck("there is no room for more obsidian in its bag");
        Cell to = place(g, feet);
        if (to != null) return put(g, feet, to);
        for (Cell c : Walk.around(g, List.of(feet), WALKS)) {
            if (c.equals(feet) || place(g, c) == null) continue;
            PortalPlan.Job step = step(g, feet, c);
            if (step != null) return step;
        }
        return stuck("there is no dry and level place for it here");
    }

    /** It is kept before the click. Or one that was put in the last moment before a disconnect would stay there. */
    private PortalPlan.Job put(Game g, Cell feet, Cell to) {
        var spot = Reach.side(g, feet.middleX(), PortalPlan.eyes(g, feet), feet.middleZ(), to.up(-1), Side.UP);
        kept.chest = to;
        kept.obsidian = g.has(Stuff.OBSIDIAN);
        kept.chests = g.has(Stuff.CHEST);
        gone = -1;
        save.run();
        return new PortalPlan.Job(PortalPlan.What.PUT, to, Stuff.CHEST, spot, null);
    }

    /** What to do about the one it has put, or null when it is done with that. */
    private PortalPlan.Job mine(Game g, Cell feet, Cell chest) {
        if (g.enderChest(chest)) {
            gone = -1;
            double x = feet.middleX(), y = PortalPlan.eyes(g, feet), z = feet.middleZ();
            double[] m = g.middle(chest);
            var hit = feet.distance(chest) > NEAR ? null : Reach.ray(g, x, y, z, m[0] - x, m[1] - y, m[2] - z);
            // It doesn't fill its block, so it looks at the middle of it.
            if (hit != null && hit.on().equals(chest)) return new PortalPlan.Job(PortalPlan.What.DIG, chest, Stuff.PLAIN_PICKAXE, new Reach.Spot(chest, hit.side(), m[0], m[1], m[2]), null);
            for (Side s : Side.FLAT) {
                PortalPlan.Job step = step(g, feet, chest.to(s));
                if (step != null) return step;
            }
            return stuck("it can't get to its own ender chest any more");
        }
        boolean spent = g.has(Stuff.CHEST) < kept.chests;
        if (!spent) {
            // It was never put, or the server took it back.
            kept.chest = null;
            return null;
        }
        if (gone < 0) gone = kept.ticks;
        long since = kept.ticks - gone;
        int more = g.has(Stuff.OBSIDIAN) - kept.obsidian;
        if (more >= EACH || more > 0 && since > SOME) return over(more);
        if (since > GONE) return over(0);
        if (since < COMES) return job(PortalPlan.What.WAIT, null);
        Cell to = chest;
        double nearest = Double.POSITIVE_INFINITY;
        for (double[] d : g.obsidian()) {
            double far = Math.hypot(Math.hypot(d[0] - g.x(), d[2] - g.z()), d[1] - g.y());
            if (far >= nearest || far > 2 * WALKS) continue;
            nearest = far;
            to = Walk.at(g, d[0], d[1], d[2]);
        }
        PortalPlan.Job step = to.equals(feet) ? null : step(g, feet, to);
        return step != null ? step : job(PortalPlan.What.WAIT, null);
    }

    private PortalPlan.Job over(int more) {
        kept.chest = null;
        kept.put++;
        kept.lost = more > 0 ? 0 : kept.lost + 1;
        gone = -1;
        save.run();
        return null;
    }

    /** One step there, and never along water, lava or an edge that it can't come back up from. Null when there is no such way. */
    private static PortalPlan.Job step(Game g, Cell feet, Cell to) {
        var way = Walk.way(g, feet, to, 2 * WALKS, c -> dry(g, c, 1));
        return way == null || way.size() < 2 || !dry(g, to, 1) ? null : job(PortalPlan.What.WALK, way.get(1));
    }

    /** Where beside this place one can go, or null. */
    private Cell place(Game g, Cell feet) {
        if (!Walk.standable(g, feet)) return null;
        for (Side s : Side.FLAT) {
            Cell c = feet.to(s);
            if (c.equals(bad) || !good(g, c) || g.taken(c)) continue;
            if (Reach.side(g, feet.middleX(), PortalPlan.eyes(g, feet), feet.middleZ(), c.up(-1), Side.UP) != null) return c;
        }
        return null;
    }

    /** Whether it can do its work from here. For choosing where to land: most places that are good for that are too uneven for this. */
    public static boolean room(Blocks b, Cell feet) {
        for (Side s : Side.FLAT) if (good(b, feet.to(s))) return true;
        return false;
    }

    /** Whether one can go there, and everything that comes out of it stays near. */
    static boolean good(Blocks b, Cell c) {
        if (b.at(c) != Kind.AIR || b.at(c.up(1)) != Kind.AIR || !b.at(c.up(-1)).firm() || !Walk.holds(b, c.up(-1))) return false;
        for (int dx = -LEVEL; dx <= LEVEL; dx++) for (int dz = -LEVEL; dz <= LEVEL; dz++) if (!stays(b, c.add(dx, 0, dz))) return false;
        return dry(b, c, DRY);
    }

    /** Something to lie on at most one block down, or a wall that it can't get past. */
    private static boolean stays(Blocks b, Cell c) {
        if (b.at(c).full()) return b.at(c.up(1)).full() || Walk.standable(b, c.up(1));
        return Walk.standable(b, c) || Walk.standable(b, c.up(-1));
    }

    private static boolean dry(Blocks b, Cell c, int around) {
        for (int dx = -around; dx <= around; dx++) for (int dz = -around; dz <= around; dz++) for (int dy = -2; dy <= 2; dy++) {
            Kind k = b.at(c.add(dx, dy, dz));
            if (k == Kind.LAVA || k == Kind.WATER || k == Kind.FIRE || k == Kind.HARM || k == Kind.ICE || k == Kind.PORTAL || k == Kind.UNKNOWN) return false;
        }
        return true;
    }

    private static PortalPlan.Job job(PortalPlan.What what, Cell cell) { return new PortalPlan.Job(what, cell, null, null, null); }

    private PortalPlan.Job stuck(String text) {
        stuck = text;
        return new PortalPlan.Job(PortalPlan.What.STUCK, null, null, null, text);
    }
}
