package dev.chxis.zenithpilot.ground;

import java.util.List;
import java.util.Random;

/**
 * Where it is too tight to fly and monsters are on the floor: one block in the air near a wall, too high for them to reach.
 * From there it can measure the place in peace and dig into that wall, over a few more blocks of its own.
 *
 * <p>With a door it goes right before that instead, level with it: the end of a tunnel in a wall, or the edge of a platform.
 */
public final class Perch {
    public enum State { FLYING, COMING, STANDS, FAILED }

    /** How far below the feet someone gliding slowly puts the block, about, and how much lower or higher that may end up. */
    private static final int UNDER = 4, OFF = 1;
    /** Free blocks below it. What stands on the floor there doesn't reach it, also not a hoglin. */
    static final int REACH = 3;
    /** How far from where it stops it looks for a wall, and how long. */
    private static final int AROUND = 5, LONGEST = 100, CLICKS = 4;
    private static final double RIGHT_ABOVE = 2.5, TAKES_OVER = 2;

    private final int pace;
    private final boolean side;
    private final Chute chute;
    /** Where someone stands who comes out there, or null. */
    private final Cell door;
    /** Right before that, worked out when it begins. */
    private List<Cell> before;
    private static final int DOOR_LONGEST = 600, HIGHER = 2;
    private AirStep step;
    private State state = State.FLYING;
    private String why = "";
    private int ticks;

    /** @param side see {@link AirStep} */
    public Perch(int pace, boolean side) { this(pace, side, null, new Chute()); }
    /** @param door see above */
    public Perch(int pace, boolean side, Cell door) { this(pace, side, door, new Chute()); }
    Perch(int pace, boolean side, Random random) { this(pace, side, null, new Chute(random)); }
    Perch(int pace, boolean side, Cell door, Random random) { this(pace, side, door, new Chute(random)); }
    private Perch(int pace, boolean side, Cell door, Chute chute) {
        this.door = door;
        this.pace = pace;
        this.side = side;
        this.chute = chute;
    }

    public State state() { return state; }
    public String why() { return why; }
    /** What it stands on. */
    public Cell block() { return step.block(); }

    /**
     * Once per tick in the air, before the account moves.
     * @param may whether it may begin now: in a glide, and no rocket pushes
     * @return how to look, or null when someone else has to fly
     */
    public Lander.Look tick(Sky g, boolean may) {
        if (state == State.STANDS || state == State.FAILED) return null;
        if (step == null) {
            if (++ticks > (door == null ? LONGEST : DOOR_LONGEST)) return failed(door == null ? "there is no wall to get to" : "it found no way down to it");
            if (!may && chute.site() == null) return null;
            if (door == null && may && slow(g)) step = straightDown(g);
            if (door != null && before == null) before = before(g, door);
            if (door != null && before.isEmpty()) return failed("there is no room before it");
        }
        if (step == null) {
            Glide now = new Glide();
            now.x = g.x();
            now.y = g.y();
            now.z = g.z();
            now.vx = g.vx();
            now.vy = g.vy();
            now.vz = g.vz();
            now.yaw = g.yaw();
            now.pitch = g.pitch();
            if (door == null && chute.site() == null) brake(g, now);
            Lander.Look way = chute.tick(g, now, chute.site() != null ? List.of() : door != null ? before : places(g, Chute.stops(now)));
            Cell to = chute.site();
            state = way == null ? State.FLYING : State.COMING;
            if (way == null) return null;
            if (g.y() - to.y() >= TAKES_OVER || Math.hypot(to.middleX() - g.x(), to.middleZ() - g.z()) >= RIGHT_ABOVE) return way;
            int row = to.y() - UNDER - HIGHER;
            step = door != null ? new AirStep(to, row, CLICKS, pace, side).notAbove(row).of(Stuff.FILLER) : new AirStep(to, lowest(g, to.up(-UNDER)), CLICKS, pace, side);
        }
        // Creeping to the middle of another column costs more height than there is.
        if (door == null && step.clicks() == 0 && slow(g) && Math.hypot(step.x() - g.x(), step.z() - g.z()) > BESIDE) {
            AirStep mine = straightDown(g);
            if (mine != null) step = mine;
        }
        Lander.Look look = step.tick(g);
        if (step.state() == AirStep.State.STANDS) state = State.STANDS;
        return step.state() == AirStep.State.FAILED ? failed(step.why()) : look;
    }

    private static final double HANGS = 0.25, BESIDE = 0.6;
    private static final int DEEPER = 6;
    private static boolean slow(Sky g) { return g.gliding() && Math.hypot(g.vx(), g.vz()) < HANGS && Math.abs(g.vy()) < HANGS; }

    private AirStep straightDown(Sky g) {
        Cell to = Cell.at(g.x(), g.y(), g.z());
        for (int down = 0; down <= 1; down++) if (good(g, to.up(-down - UNDER))) return new AirStep(to, lowest(g, to.up(-down - UNDER)), CLICKS, pace, side);
        return null;
    }

    /** How deep the block may end up below a good place for it. */
    private static int lowest(Blocks b, Cell on) {
        for (int i = 0; i < DEEPER && good(b, on.up(-1)); i++) on = on.up(-1);
        return on.y() - OFF;
    }

    private Lander.Look failed(String text) {
        state = State.FAILED;
        why = text;
        return null;
    }

    /** The quickest is where it stops anyway. */
    private void brake(Sky g, Glide now) {
        Glide end = Chute.stops(now);
        Cell c = Cell.at(end.x, end.y, end.z);
        for (int down = 0; down < 2; down++) if (good(g, c.up(-down - UNDER))) {
            if (chute.brake(g, now, c.up(-down))) return;
        }
    }

    /** Where to get slow, right above a good place for the block. */
    private static List<Cell> places(Blocks b, Glide end) {
        Cell c = Cell.at(end.x, end.y, end.z);
        var all = new java.util.ArrayList<Cell>();
        for (int down = 0; down <= 3; down++) for (int dx = -AROUND; dx <= AROUND; dx++) for (int dz = -AROUND; dz <= AROUND; dz++) if (good(b, c.add(dx, -down - UNDER, dz))) all.add(c.add(dx, -down, dz));
        all.sort(java.util.Comparator.comparingInt(p -> Math.abs(p.x() - c.x()) + Math.abs(p.z() - c.z()) + c.y() - p.y()));
        return all;
    }

    /** Where to fly to begin there: the open space before the door, not the rock it is in. Null when there is none, or not seen yet. */
    public static Cell above(Game g, Cell door) {
        var all = before(g, door);
        return all.isEmpty() ? null : all.get(all.size() / 2);
    }

    /** Above where the block may go, the nearest to the door first: in a straight line from it with nothing in between, and level with its floor or one lower. */
    static List<Cell> before(Game b, Cell door) {
        int most = Math.min(Hollow.BRIDGE, b.has(Stuff.FILLER) - CLICKS);
        var all = new java.util.ArrayList<Cell>();
        for (int far = 1; far <= most + 1; far++) for (Side s : Side.FLAT) for (int down = 1; down <= 2; down++) {
            Cell on = door.up(-down);
            boolean free = true;
            for (int i = 1; free && i <= far; i++) {
                on = on.to(s);
                for (int y = 0; free && y <= 2; y++) free = b.at(on.up(y)) == Kind.AIR && Hollow.safe(b, on.up(y));
            }
            for (int y = 3; free && y <= UNDER + HIGHER + 2; y++) free = b.at(on.up(y)) == Kind.AIR;
            if (free && on.y() == door.y() - down) all.add(on.up(UNDER + HIGHER));
        }
        return all;
    }

    /** @param on where the block goes, about */
    static boolean good(Blocks b, Cell on) {
        for (int y = -OFF - REACH; y <= UNDER + 1; y++) if (b.at(on.up(y)) != Kind.AIR) return false;
        boolean wall = false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = -OFF; y <= OFF + 2; y++) {
            Cell c = on.add(dx, y, dz);
            if (Hollow.hot(b.at(c)) || Walk.standable(b, c)) return false;
        }
        for (Side s : Side.FLAT) {
            Cell c = on.to(s);
            for (int far = 0; far < Hollow.PUTS && open(b, c); far++) c = c.to(s);
            wall |= rock(b, c);
        }
        return wall;
    }

    private static boolean open(Blocks b, Cell on) {
        for (int y = -OFF; y <= OFF + 2; y++) if (b.at(on.up(y)) != Kind.AIR) return false;
        return true;
    }
    private static boolean rock(Blocks b, Cell on) {
        for (int y = -OFF; y <= OFF + 2; y++) if (!Hollow.digs(b, on.up(y)) || !Hollow.safe(b, on.up(y))) return false;
        return true;
    }
}
