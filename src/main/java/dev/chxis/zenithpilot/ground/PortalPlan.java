package dev.chxis.zenithpilot.ground;

/**
 * The next thing to do for a portal, only from what stands there and where the account is. So it goes on after a
 * disconnect, a refused block or a server that went back in time, without having to remember anything.
 */
final class PortalPlan {
    enum What {
        WALK,
        /** All that is missing, from one place in front of it. */
        ALL,
        PUT,
        /** Jump and put it below. */
        STEP,
        /** Jump and put it from up there. */
        TOP,
        DIG, LIGHT, WAIT, DONE, STUCK
    }

    /** @param cell where to walk to, or what to put, dig or light */
    record Job(What what, Cell cell, Stuff with, Reach.Spot spot, String why) { }

    static final double EYES = 1.62;
    /** So much lower it stands on soul sand and mud. */
    private static final double SUNK = 0.125;
    /** A bit less than how high a jump gets. */
    static final double JUMP = 1.2;
    /** Corners before what goes on them, and those before the blocks that would hide them. */
    private static final int[][] CORNERS = {{0, 0}, {3, 0}};

    private final Blocks b;
    private final Frame f;
    private final Cell feet, low, high;
    private final boolean inside, quick;

    private PortalPlan(Blocks b, Frame f, Cell feet, boolean inside, boolean quick) {
        this.b = b;
        this.f = f;
        this.feet = feet;
        this.inside = inside;
        this.quick = quick;
        low = f.cell(2, 1);
        high = f.cell(2, 2);
    }

    /**
     * @param inside whether it goes through at once, so it stays in the portal
     * @param quick  whether it is built from one place in front of it, also into the air, instead of with corners and steps
     */
    static Job next(Blocks b, Frame f, Cell feet, boolean inside, boolean quick) {
        Job job = new PortalPlan(b, f, feet, inside, quick).next();
        if (job.what() != What.STUCK || feet.y() < f.cell(0, 2).y()) return job;
        Cell off = Walk.off(b, feet);
        return off == null ? job : new Job(What.WALK, off, null, null, null);
    }

    private Job next() {
        if (f.lit(b)) {
            if (!inside || ours(feet)) return new Job(What.DONE, null, null, null, null);
            // The ones the server makes are let into the ground, so there is no step. Or there is one down, and only in front of one half.
            for (int column = 2; column >= 1; column--) for (int row = 0; row < 3; row++) for (int off = -1; off <= 1; off += 2)
                if (feet.equals(f.before(column, row, off))) return new Job(What.WALK, f.cell(column, 1), null, null, null);
            for (int column = 2; column >= 1; column--) for (int row = 0; row < 3; row++) for (int off = -1; off <= 1; off += 2) {
                Job walk = walk(f.before(column, row, off));
                if (walk != null) return walk;
            }
            return stuck("the portal can't be reached");
        }
        for (int[] o : Frame.OBSIDIAN) {
            Kind k = b.at(f.cell(o));
            if (k == Kind.UNKNOWN) return stuck("the world isn't loaded");
            if (k == Kind.LAVA || k == Kind.WATER || k == Kind.HARM || k == Kind.LOW || k == Kind.ICE || k == Kind.SCRAP || k == Kind.PART) return stuck("something is in the way of the portal");
        }
        if (f.complete(b)) return light();
        for (int[] o : Frame.OBSIDIAN) {
            Kind k = b.at(f.cell(o));
            if (k != Kind.AIR && k != Kind.OBSIDIAN) return clear(f.cell(o));
        }
        for (int[] i : Frame.INSIDE) if (b.at(f.cell(i)) == Kind.PLANT) return clear(f.cell(i));
        // With a step in it, the other way has begun already.
        if (quick && column()) {
            Cell front = front();
            if (front != null && front.equals(feet)) {
                Cell plant = hides();
                Job dig = plant == null || !bare(feet, plant) ? null : dig(plant);
                return dig != null ? dig : new Job(What.ALL, feet, Stuff.OBSIDIAN, null, null);
            }
            if (front != null) return walk(front);
        }
        for (int c = 0; c < Frame.WIDE; c++) for (int r = 0; r < Frame.HIGH; r++) if (b.at(f.cell(c, r)) == Kind.PLANT) return clear(f.cell(c, r));
        if (feet.equals(f.cell(2, 0))) return column() ? new Job(What.STEP, feet, Stuff.OBSIDIAN, null, null) : clear(blocking());
        if (b.at(f.cell(2, 0)) == Kind.AIR && !ours(feet)) {
            Job walk = walk(f.cell(2, 0));
            if (walk != null) return column() ? walk : clear(blocking());
        }
        Job here = from(feet);
        if (here != null) return here;
        for (Cell to : new Cell[]{low, high, f.cell(1, 1), f.before(1, 0, 1), f.before(2, 0, 1), f.before(1, 0, -1), f.before(2, 0, -1)}) {
            if (to.equals(feet) || from(to) == null) continue;
            Job go = go(to);
            if (go != null) return go;
        }
        return stuck("the rest of the portal can't be reached");
    }

    static double eyes(Blocks b, Cell feet) { return feet.y() + EYES - (b.at(feet.up(-1)) == Kind.LOW ? SUNK : 0); }

    /**
     * The nearest place in front of it that can be walked to, or null. On a platform in the air that is one higher than on the
     * ground. A block of a side can hide the one that is missing below it, and then it can only be seen from the other place.
     */
    private Cell front() {
        Cell best = null;
        double least = Double.POSITIVE_INFINITY;
        for (int row = 0; row <= 1; row++) for (int off = -1; off <= 1; off += 2) for (int column = 2; column >= 1; column--) {
            Cell c = f.before(column, row, off);
            if (Walk.next(b, feet, c) == null) continue;
            double cost = c.distance(feet) + (row == 0 ? 0 : 10 * hidden(c));
            if (cost >= least) continue;
            least = cost;
            best = c;
        }
        return best;
    }

    /** How many missing blocks can't be put from there. */
    private int hidden(Cell stand) {
        int n = 0;
        double x = x(stand), y = eyes(b, stand), z = z(stand);
        for (int[] o : Frame.OBSIDIAN) {
            Cell c = f.cell(o);
            if (b.at(c) == Kind.AIR && Reach.put(b, x, y, z, c) == null && Reach.air(b, x, y, z, c, f.alongX()) == null) n++;
        }
        return n;
    }

    /** A plant between us and the portal, or null. */
    private Cell hides() {
        double x = x(feet), y = eyes(b, feet), z = z(feet);
        for (int[] o : Frame.OBSIDIAN) {
            Cell c = f.cell(o);
            if (b.at(c) != Kind.AIR) continue;
            var hit = Reach.ray(b, x, y, z, c.middleX() - x, c.y() + 0.5 - y, c.middleZ() - z);
            if (hit != null && b.at(hit.on()) == Kind.PLANT && Reach.distance(hit, x, y, z) < Math.sqrt(sq(c.middleX() - x) + sq(c.y() + 0.5 - y) + sq(c.middleZ() - z))) return hit.on();
        }
        return null;
    }

    /** Where it would stand. A little beside the middle, something that can only just be seen from there may be hidden. */
    private double x(Cell stand) { return here(stand) ? ((Game) b).x() : stand.middleX(); }
    private double z(Cell stand) { return here(stand) ? ((Game) b).z() : stand.middleZ(); }
    private boolean here(Cell stand) { return stand.equals(feet) && b instanceof Game g && Walk.inMiddle(g, feet); }

    private static double sq(double v) { return v * v; }

    private boolean ours(Cell c) { return c.equals(low) || c.equals(high) || c.equals(f.cell(1, 1)); }

    private boolean column() { return blocking() == null; }

    private Cell blocking() {
        for (int r = 1; r <= 2; r++) if (b.at(f.cell(2, r)) != Kind.AIR) return f.cell(2, r);
        return null;
    }

    private Job go(Cell to) {
        if (feet.equals(high)) return dig(low);
        if (!to.equals(high)) return walk(to);
        if (feet.equals(low)) return new Job(What.STEP, low, Stuff.FILLER, null, null);
        if (b.at(low) != Kind.AIR) return clear(low); // the step of before, and we aren't on it
        return walk(low);
    }

    private Job walk(Cell to) { return Walk.next(b, feet, to) == null ? null : new Job(What.WALK, to, null, null, null); }

    /** Removes something, from here or from in front. */
    private Job clear(Cell c) {
        Job dig = dig(c);
        if (dig != null && bare(feet, c)) return dig;
        for (int pass = 0; pass < 2; pass++) {
            for (int off = -1; off <= 1; off += 2) for (int column : new int[]{2, 1, 3, 0}) {
                Cell to = f.before(column, 0, off);
                if (to.equals(feet) || Reach.any(b, to.middleX(), eyes(b, to), to.middleZ(), c) == null || pass == 0 && !bare(to, c)) continue;
                Job walk = walk(to);
                if (walk != null) return walk;
            }
            if (dig != null) return dig;
        }
        return feet.equals(high) ? dig(low) : stuck("something is in the way of the portal");
    }

    /** A plant can be as flat as snow, and a flower stands beside the middle. Then something next to it hides it. Other plants don't, they go first. */
    private boolean bare(Cell stand, Cell c) {
        if (b.at(c) != Kind.PLANT) return true;
        double x = x(stand), y = eyes(b, stand), z = z(stand);
        double[] m = b instanceof Game g ? g.middle(c) : new double[]{c.middleX(), c.y() + 0.06, c.middleZ()};
        var hit = Reach.ray(b, x, y, z, m[0] - x, m[1] - y, m[2] - z);
        return hit != null && (hit.on().equals(c) || b.at(hit.on()) == Kind.PLANT);
    }

    private Job dig(Cell c) {
        Reach.Spot spot = Reach.any(b, x(feet), eyes(b, feet), z(feet), c);
        return spot == null ? null : new Job(What.DIG, c, b.at(c) == Kind.PLANT || b.at(c) == Kind.FIRE ? null : Stuff.PICKAXE, spot, null);
    }

    /** What can be put from there, as it would be when standing there. */
    private Job from(Cell stand) {
        boolean up = stand.equals(high);
        Blocks b = !up || this.b.at(low) != Kind.AIR ? this.b : new Blocks() {
            @Override public Kind at(int x, int y, int z) { return low.x() == x && low.y() == y && low.z() == z ? Kind.BLOCK : PortalPlan.this.b.at(x, y, z); }
            @Override public int top(int x, int z) { return PortalPlan.this.b.top(x, z); }
        };
        if (!Walk.standable(b, stand)) return null;
        double x = x(stand), y = eyes(b, stand) - EYES, z = z(stand);
        for (int[] at : CORNERS) {
            Cell corner = f.cell(at), above = corner.up(1);
            if (b.at(corner) != Kind.AIR || b.at(above) == Kind.OBSIDIAN) continue;
            Job put = put(b, corner, Stuff.FILLER, x, y, z);
            if (put != null) return put;
        }
        for (int[] o : Frame.OBSIDIAN) {
            Cell c = f.cell(o);
            Job put = b.at(c) != Kind.AIR ? null : put(b, c, Stuff.OBSIDIAN, x, y, z);
            if (put != null) return put;
        }
        Cell corner = f.cell(0, 4);
        if (!up || b.at(f.cell(1, 4)) == Kind.OBSIDIAN || b.at(corner) != Kind.AIR || b.at(f.cell(2, 4)) != Kind.AIR) return null;
        Reach.Spot spot = Reach.put(b, x, y + JUMP + EYES, z, corner);
        return spot == null ? null : new Job(What.TOP, corner, Stuff.FILLER, spot, null);
    }

    private static Job put(Blocks b, Cell c, Stuff with, double x, double y, double z) {
        if (Reach.overlaps(c, x, y, z)) return null;
        Reach.Spot spot = Reach.put(b, x, y + EYES, z, c);
        return spot == null ? null : new Job(What.PUT, c, with, spot, null);
    }

    private Job light() {
        for (int[] i : Frame.INSIDE) {
            Kind k = b.at(f.cell(i));
            if (k != Kind.AIR && k != Kind.PORTAL) return clear(f.cell(i));
        }
        Cell on = f.cell(1, 0);
        Cell[] front = {f.before(2, 0, 1), f.before(2, 0, -1), f.before(1, 0, 1), f.before(1, 0, -1), f.before(2, 1, 1), f.before(2, 1, -1), f.before(1, 1, 1), f.before(1, 1, -1)};
        // From in front when it is there anyway, and otherwise from where it is carried through.
        boolean there = quick && java.util.Arrays.asList(front).contains(feet);
        Cell[] from = inside && !there ? new Cell[]{low} : front;
        for (Cell c : from) if (c.equals(feet)) {
            Reach.Spot spot = Reach.side(b, feet.middleX(), eyes(b, feet), feet.middleZ(), on, Side.UP);
            if (spot != null) return new Job(What.LIGHT, on, Stuff.LIGHTER, spot, null);
        }
        for (Cell c : from) {
            Job walk = c.equals(feet) ? null : walk(c);
            if (walk != null) return walk;
        }
        return stuck("the portal can't be reached for lighting it");
    }

    private static Job stuck(String why) { return new Job(What.STUCK, null, null, null, why); }
}
