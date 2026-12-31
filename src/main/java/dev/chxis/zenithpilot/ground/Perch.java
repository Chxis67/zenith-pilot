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
    private Cell gate;
    /** Right before that, worked out when it begins. */
    private List<Cell> before;
    private static final int DOOR_LONGEST = 600, HIGHER = 2;
    private AirStep step;
    private State state = State.FLYING;
    private String why = "";
    private int ticks;

    /** @param side see {@link AirStep} */
    public Perch(int pace, boolean side) { this(pace, side, null, new Chute()); }
    /** @param door see above
     *  @param gate where it walks to from there */
    public Perch(int pace, boolean side, Cell door, Cell gate) { this(pace, side, door, gate, new Random()); }
    Perch(int pace, boolean side, Random random) { this(pace, side, null, new Chute(random)); }
    Perch(int pace, boolean side, Cell door, Cell gate, Random random) {
        this(pace, side, door, new Chute(random));
        this.gate = gate;
    }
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
            if (may && slow(g)) step = straightDown(g);
            if (door != null && before == null) before = before(g, door);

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
            if (chute.site() == null && (door == null || ticks % 4 == 0)) brake(g, now);
            Lander.Look way = chute.tick(g, now, chute.site() != null ? List.of() : door != null ? before : places(g, Chute.stops(now)));
            Cell to = chute.site();
            state = way == null ? State.FLYING : State.COMING;
            if (way == null) return null;
            if (g.y() - to.y() >= TAKES_OVER || Math.hypot(to.middleX() - g.x(), to.middleZ() - g.z()) >= RIGHT_ABOVE) return way;
            int row = to.y() - UNDER - HIGHER;
            boolean right = door != null && before.contains(to);
            step = right ? new AirStep(to, row, CLICKS, pace, side).notAbove(row).of(Stuff.FILLER) : made(g, to, to.up(-UNDER));
        }
        // Creeping to the middle of another column costs more height than there is.
        if (step.clicks() == 0 && slow(g) && Math.hypot(step.x() - g.x(), step.z() - g.z()) > BESIDE) {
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
        for (int down = 0; down <= (door == null ? 1 : 3); down++) if (fits(g, to.up(-down - UNDER))) return made(g, to, to.up(-down - UNDER));
        return null;
    }

    /** @param on where the block goes, or lower */
    private AirStep made(Sky g, Cell to, Cell on) {
        AirStep s = new AirStep(to, lowest(g, on), CLICKS, pace, side);
        return door == null ? s : s.of(Stuff.FILLER).notAbove(on.y());
    }

    /** How deep the block may end up below a good place for it. */
    private int lowest(Sky b, Cell on) {
        for (int i = 0; i < DEEPER && fits(b, on.up(-1)); i++) on = on.up(-1);
        return on.y() - (door == null ? OFF : 0);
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
        for (int down = 0; down < 2; down++) if (fits(g, c.up(-down - UNDER))) {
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

    /** Where to fly to begin there: the highest open space near the door, not the rock it is in. Null when there is none, or not seen yet. */
    public static Cell above(Game g, Cell door) {
        Cell best = null;
        for (int far = FROM_DOOR; far >= 2; far--) for (int i = 0; i < 8; i++) {
            Side s = Side.FLAT[i / 2], t = Side.FLAT[(i / 2 + 2) % 4];
            Cell c = door;
            for (int n = 0; n < far; n++) c = c.to(i % 2 == 1 && n % 2 == 1 ? t : s);
            int high = -1;
            while (high < HIGH && room(g, c.up(high + 1))) high++;
            if (high > UNDER && (best == null || c.y() + high > best.y())) best = c.up(high);
        }
        return best;
    }
    private static final int FROM_DOOR = 7, HIGH = 16;
    private static boolean room(Blocks b, Cell c) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (b.at(c.add(dx, 0, dz)) != Kind.AIR) return false;
        return true;
    }

    /** Whether it could stand there and get to the door over a few more blocks. */
    private boolean near(Game g, Cell on) {
        if (Math.abs(on.y() + 1 - door.y()) > LEVEL || on.distance(door) > Hollow.LONGER - 4) return false;
        for (int y = 0; y <= UNDER; y++) if (b(g, on.up(y))) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 0; y <= 2; y++) if (Hollow.hot(g.at(on.add(dx, y, dz)))) return false;
        int most = g.has(Stuff.FILLER) - CLICKS;
        return (on.distance(door) <= FROM_DOOR + 3 ? Hollow.over(g, on.up(1), gate, Math.min(Hollow.BRIDGE - 2, most)) : Hollow.over(g, on.up(1), gate, most, false)) != null;
    }
    private static boolean b(Blocks g, Cell c) { return g.at(c) != Kind.AIR; }
    private static final int LEVEL = 4;
    private boolean fits(Sky g, Cell on) { return door == null ? good(g, on) : near(g, on); }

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
