package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The bottom of a portal that hangs in the air, from the one block it stands on: the lowest row of the frame, and two blocks
 * in front of it, for stepping out and taking off again. Everything else is up to {@link Builder}, as on the ground.
 * <pre>
 * from above:  h O A h     A is the block it came down on, O the other obsidian
 *              . h h .     h any full block, the outer two only when the frame can't be built into the air
 * </pre>
 * It puts them into the air beside it, without a step. When the server takes one of those not, each goes on the side of the one
 * it stands on. For that it leans over the edge, always sneaking, and looks back down.
 */
public final class SkyBase {
    public enum State { WORKING, DONE, FAILED }

    /** Other blocks than obsidian that one takes at most: four here, and for the upper corner and the step. Two when the frame is built from one place. */
    public static final int FILLER = 6;
    /** From the middle of the block it leans over the edge. It falls at 0.8, and closer than 0.55 it doesn't see the side. */
    private static final double LEAN = 0.67, LEAST = 0.6, MOST = 0.74, SIDEWAYS = 0.2, STILL = 0.004;
    private static final double SLIDE = 2.2, FALLS = -0.2;
    private static final int TRIES = 4, NO_ANSWER = 100, AFTER = 20, LONGEST = 400;
    /** The block comes a little after the answer to a click into the air. */
    private static final int LATE = 5;
    private static final double AIMED = 0.3;

    private record Piece(Cell cell, Stuff with) { }
    /** @param on what it stands on and clicks at, on this side */
    private record Job(Piece piece, Cell on, Side side) { }
    private static final class Click {
        final Cell cell;
        final int number;
        int waited, late;

        Click(Cell cell, int number) {
            this.cell = cell;
            this.number = number;
        }
    }

    private final Frame frame;
    private final int pace, quick;
    private final boolean side;
    private final List<Piece> pieces;
    private final List<Click> open = new ArrayList<>();
    private boolean refused, leans;
    private Job job;
    private int waiting = -1, waited, since = 1000, ticks, tries;
    private State state = State.WORKING;
    private String why = "";

    /** @param corners whether the lower corners are needed, because the frame is built with blocks against each other */
    public SkyBase(Frame frame, int pace, boolean corners) { this(frame, pace, corners, 0, false); }

    /**
     * @param quick ticks from one block in the air to the next, or 0 to lean over the edge for each
     * @param side  which way of clicking into the air the server takes, see {@link AirStep}
     */
    public SkyBase(Frame frame, int pace, boolean corners, int quick, boolean side) {
        this.frame = frame;
        this.pace = pace;
        this.quick = quick;
        this.side = side;
        leans = quick <= 0;
        pieces = pieces(frame, corners);
    }

    public State state() { return state; }
    public String why() { return why; }
    /** Nothing is half done, so there is time to eat. */
    public boolean calm() { return waiting < 0 && open.isEmpty(); }
    /** Whether it leans over the edge, because blocks in the air aren't wanted or were refused. */
    boolean leans() { return leans; }

    /** The first ones make it wide, so that a push isn't a fall. */
    private static List<Piece> pieces(Frame f, boolean corners) {
        List<Piece> all = List.of(new Piece(f.cell(2, 0), Stuff.OBSIDIAN), new Piece(f.before(2, 0, 1), Stuff.FILLER), new Piece(f.cell(1, 0), Stuff.OBSIDIAN), new Piece(f.before(1, 0, 1), Stuff.FILLER),
            new Piece(f.cell(0, 0), Stuff.FILLER), new Piece(f.cell(3, 0), Stuff.FILLER));
        return corners ? all : all.subList(0, 4);
    }

    // ---- which portal ----

    /** The one that belongs to the block somebody stands on, also when they come back in the middle of the work, or null. Everything there has to be part of it. */
    public static Frame at(Blocks b, Cell feet) {
        Cell on = feet.up(-1);
        if (!b.at(on).firm()) return null;
        Frame best = null;
        int most = 0;
        for (int along = 0; along < 2; along++) for (int[] p : new int[][]{{2, 0, 0}, {1, 0, 0}, {2, 0, 1}, {1, 0, 1}, {0, 0, 0}, {3, 0, 0}, {2, 1, 0}}) {
            Frame f = with(on.add(along == 0 ? 0 : -p[2], -p[1], along == 0 ? -p[2] : 0), p[0], 0, along == 0);
            if (!hangs(b, f) || b.at(f.cell(2, 0)) != Kind.OBSIDIAN || !fits(b, f)) continue;
            int n = f.done(b);
            for (Piece q : pieces(f, true)) if (b.at(q.cell).firm()) n++;
            if (n <= most) continue;
            most = n;
            best = f;
        }
        return best;
    }

    private static Frame with(Cell c, int column, int row, boolean alongX) { return new Frame(c.add(alongX ? -column : 0, -row, alongX ? 0 : -column), alongX); }

    /** Whether nothing is below it, so that it needs all this. */
    public static boolean hangs(Blocks b, Frame f) {
        for (int c = 0; c < Frame.WIDE; c++) if (b.at(f.cell(c, -1)).firm()) return false;
        return true;
    }

    /** Whether there is room for it, or what is in the way is a part of it. */
    private static boolean fits(Blocks b, Frame f) {
        List<Cell> ours = new ArrayList<>(), helpers = new ArrayList<>(List.of(f.cell(0, 4), f.cell(2, 1)));
        for (int[] o : Frame.OBSIDIAN) ours.add(f.cell(o));
        for (Piece p : pieces(f, true)) if (p.with == Stuff.FILLER) helpers.add(p.cell);
        for (int column = 1; column <= 2; column++) for (int off = -1; off <= 1; off += 2) helpers.add(f.before(column, 2, off)); // see Cover
        for (int c = -1; c <= Frame.WIDE; c++) for (int r = 0; r <= Frame.HIGH; r++) for (int off = -1; off <= 1; off++) {
            Cell at = f.before(c, r, off);
            Kind k = b.at(at);
            if (k == Kind.AIR || k == Kind.FIRE || k == Kind.PORTAL && off == 0) continue;
            if (!(k == Kind.OBSIDIAN && ours.contains(at)) && !(k.firm() && helpers.contains(at))) return false;
        }
        return true;
    }

    /** With some of the sides there nobody gets to the place of the corners any more, so it goes on from one place for longer: each time adds a block. */
    public static boolean slowly(Blocks b, Frame f, int tries) { return tries >= (f.done(b) > 2 ? QUICK_MOST : QUICK); }
    private static final int QUICK = 3, QUICK_MOST = 8, LONGEST_PACE = 64;
    /** Ticks between two blocks at the next try: longer each time, some servers may not want them so fast. */
    public static int pace(int first, int tries) { return Math.min(LONGEST_PACE, first << 2 * Math.min(tries, 5)); }

    /** Whether all of it is there, or not needed any more. */
    public static boolean ready(Blocks b, Frame f, boolean corners) { return f.lit(b) || !hangs(b, f) || missing(b, f, pieces(f, corners)) == null; }

    private static Piece missing(Blocks b, Frame f, List<Piece> pieces) {
        for (Piece p : pieces) {
            Kind k = b.at(p.cell);
            // The corners are for the blocks above them.
            if ((p.cell.equals(f.cell(0, 0)) || p.cell.equals(f.cell(3, 0))) && b.at(p.cell.up(1)) == Kind.OBSIDIAN) continue;
            if (p.with == Stuff.OBSIDIAN ? k != Kind.OBSIDIAN : !k.firm()) return p;
        }
        return null;
    }

    /** Free blocks below that make it a fall: off a platform, and anywhere else, where it may just go down some steps. */
    public static final int OFF = 2, DEEP = 6;

    /**
     * Whether it falls and needs the elytra. In a jump there is always something close below.
     * @param room {@link #OFF} or {@link #DEEP}
     */
    public static boolean falls(Sky g, int room) {
        if (g.onGround() || g.vy() > FALLS) return false;
        for (int i = 0; i < 4; i++) for (int down = 0; down <= room; down++) {
            Kind k = g.at(Cell.at(g.x() + (i < 2 ? -0.3 : 0.3), g.y() - down, g.z() + (i % 2 == 0 ? -0.3 : 0.3)));
            if (k != Kind.AIR && k != Kind.PLANT && k != Kind.PORTAL && k != Kind.FIRE && k != Kind.LAVA) return false;
        }
        return true;
    }

    /** Whether someone who walks a few blocks from there may fall: on a platform, a portal in the air or the edge of a cliff. */
    public static boolean high(Blocks b, double x, double y, double z) {
        int open = 0;
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            boolean deep = true;
            // On soul sand the feet are a bit lower than the top of the next block.
            for (int down = 1; down <= DEEP && deep; down++) deep = !b.at(Cell.at(x + 3.5 * Math.cos(a), y + 0.5 - down, z + 3.5 * Math.sin(a))).floor();
            if (deep) open++;
        }
        return open >= 3;
    }

    // ---- the work ----

    /**
     * Once per tick, before the account moves.
     * @param alive whether the server still sends things
     */
    public Act tick(Sky g, boolean alive) {
        since++;
        if (state != State.WORKING) return Act.still(g);
        if (!g.onGround()) return Act.still(g);
        if (!leans) {
            Act act = fromHere(g, alive);
            if (act != null) return act;
        }
        if (waiting >= 0) return await(g, alive);
        if (job == null) {
            Piece p = missing(g, frame, pieces);
            if (p == null) return end(g, State.DONE, "");
            if (since < pace * (1 + tries)) return sneak(g);
            job = find(g, p);
            ticks = 0;
            if (job == null) return end(g, State.FAILED, "the bottom of the portal can't be reached");
        }
        if (g.has(job.piece.with) == 0) return end(g, State.FAILED, "it has no " + job.piece.with.name + " left");
        if (++ticks > LONGEST) return again(g, "it couldn't get to the edge");
        // Nobody can click in the inventory with a key down.
        if (!g.hold(job.piece.with)) return Math.hypot(g.vx(), g.vz()) > STILL ? sneak(g) : Act.still(g);
        Act go = lean(g);
        if (go != null) return go;
        Reach.Spot spot = Reach.side(g, g.x(), g.eye(), g.z(), job.on, job.side);
        if (spot == null) return sneak(g);
        Act look = new Act(spot.yaw(g.x(), g.z()), spot.pitch(g.x(), g.eye(), g.z()), false, false, true, null);
        var hit = Reach.looking(g, g.x(), g.eye(), g.z(), g.yaw(), g.pitch());
        if (since < pace || hit == null || !hit.on().equals(job.on) || hit.side() != job.side) return look;
        g.click(hit, job.piece.cell, job.piece.with == Stuff.OBSIDIAN ? Kind.OBSIDIAN : Kind.BLOCK);
        waiting = g.sequence();
        waited = since = 0;
        return look;
    }

    // ---- into the air ----

    /** From where it stands. Nothing counts as there before the server has said so. Null when there is nothing left to do that way. */
    private Act fromHere(Sky g, boolean alive) {
        for (Iterator<Click> i = open.iterator(); i.hasNext(); ) {
            Click c = i.next();
            if (alive) c.waited++;
            if (g.at(c.cell).firm()) i.remove();
            else if (g.answered(c.number) ? ++c.late > LATE : c.waited > NO_ANSWER) {
                i.remove();
                refused = true;
            }
        }
        // One no is enough: from here on it is done the way that always works.
        Piece p = refused ? null : next(g);
        if (p == null) {
            if (!open.isEmpty()) return sneak(g);
            leans = refused || missing(g, frame, pieces) != null;
            since = leans ? 0 : since;
            return null;
        }
        if (!g.hold(p.with)) return Math.hypot(g.vx(), g.vz()) > STILL ? sneak(g) : Act.still(g);
        Act look = at(g, p.cell);
        if (since < quick || Math.abs(look.pitch() - g.pitch()) > AIMED || Math.abs(Math.IEEEremainder(look.yaw() - g.yaw(), 360)) > AIMED) return look;
        double dx = p.cell.middleX() - g.x(), dz = p.cell.middleZ() - g.z();
        g.putInAir(p.cell, side ? AirStep.against(dx, dz) : Side.UP, false);
        open.add(new Click(p.cell, g.sequence()));
        since = 0;
        // The look at the next one goes out in the same tick.
        p = next(g);
        return p == null ? look : at(g, p.cell);
    }

    /** The next one that it can put there from here, or null. */
    private Piece next(Game g) {
        for (Piece p : pieces) {
            if (g.at(p.cell) != Kind.AIR || open.stream().anyMatch(c -> c.cell.equals(p.cell))) continue;
            double far = Math.sqrt(Math.pow(p.cell.middleX() - g.x(), 2) + Math.pow(p.cell.y() + 0.5 - g.eye(), 2) + Math.pow(p.cell.middleZ() - g.z(), 2));
            return g.has(p.with) == 0 || far > Reach.FAR || Reach.overlaps(p.cell, g.x(), g.y(), g.z()) ? null : p;
        }
        return null;
    }

    private static Act at(Game g, Cell c) {
        double dx = c.middleX() - g.x(), dz = c.middleZ() - g.z();
        return new Act((float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(Math.atan2(g.eye() - c.y() - 0.5, Math.hypot(dx, dz))), false, false, true, null);
    }

    // ---- over the edge ----

    private Job find(Game g, Piece p) {
        Cell feet = Walk.feet(g);
        Job best = null;
        for (Side s : Side.FLAT) {
            Cell on = p.cell.to(s), stand = on.up(1);
            if (!g.at(on).firm() || Walk.next(g, feet, stand) == null) continue;
            if (best == null || stand.distance(feet) < best.on.up(1).distance(feet)) best = new Job(p, on, s.opposite());
        }
        return best;
    }

    private static Act sneak(Game g) { return new Act(g.yaw(), g.pitch(), false, false, true, null); }

    /** Goes to where it sees that side. Null when it is there and stands still. */
    private Act lean(Game g) {
        Cell feet = Walk.feet(g), stand = job.on.up(1);
        if (!feet.equals(stand)) {
            Cell next = Walk.next(g, feet, stand);
            return next == null ? again(g, "the way over the platform is gone") : to(g, next.middleX(), next.middleZ());
        }
        double dx = g.x() - stand.middleX(), dz = g.z() - stand.middleZ();
        double out = dx * job.side.x + dz * job.side.z, across = Math.abs(dx * job.side.z + dz * job.side.x);
        if (out > LEAST && out < MOST && across < SIDEWAYS) return Math.hypot(g.vx(), g.vz()) > STILL ? sneak(g) : null;
        return to(g, stand.middleX() + LEAN * job.side.x, stand.middleZ() + LEAN * job.side.z);
    }

    private static Act to(Game g, double x, double z) {
        double dx = x - g.x() - g.vx() * SLIDE, dz = z - g.z() - g.vz() * SLIDE;
        if (Math.hypot(dx, dz) < 0.03) return sneak(g);
        return new Act((float) Math.toDegrees(Math.atan2(-dx, dz)), 30, true, false, true, null);
    }

    private Act await(Game g, boolean alive) {
        if (alive) waited++;
        boolean answered = g.answered(waiting);
        if (answered && g.at(job.piece.cell).firm()) {
            waiting = -1;
            job = null;
            tries = 0;
            return sneak(g);
        }
        if (waited < (answered ? AFTER : NO_ANSWER)) return sneak(g);
        // Without an answer it still looks as if the block were there, and nobody may stand on that.
        return answered ? again(g, "the server didn't accept a block of the platform") : end(g, State.FAILED, "the server doesn't answer");
    }

    private Act again(Game g, String text) {
        waiting = -1;
        job = null;
        since = 0;
        return ++tries >= TRIES ? end(g, State.FAILED, text + " " + TRIES + " times") : sneak(g);
    }

    private Act end(Game g, State how, String text) {
        state = how;
        why = text;
        return Act.still(g);
    }
}
