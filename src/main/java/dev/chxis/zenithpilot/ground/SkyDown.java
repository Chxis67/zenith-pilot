package dev.chxis.zenithpilot.ground;

import java.util.List;
import java.util.function.Predicate;

/**
 * From the usual flight to standing on a block in the air: finds open space, gets there, slows down and lets {@link AirStep}
 * put the block. Until it has found a place, and between two, someone else flies.
 */
public final class SkyDown {
    public enum State { FLYING, COMING, STANDS, FAILED }

    /** Places it tries, and clicks at each. After every place it waits twice as long between two clicks. */
    public static final int PLACES = 3, CLICKS = 5;
    /** Where it slows down in the overworld: the portal needs six blocks of the 319. Lower than this it lands on the ground instead. */
    private static final int OVERWORLD = 290, LOWEST = 200;
    /** Free space over the land there. */
    private static final int SPARE = 12, AROUND = 32, STEP = 4;
    private static final double AHEAD = 25, NEXT_START = 4;
    /** Blocks above the wanted height of the block at which it should be slow, and from where on it is over the place for sure. */
    private static final int START = 5, TAKES_OVER = 4;
    /** Who circles over a place in the nether has to be this much higher than over one on the ground, or there is no way to glide there. */
    public static final int OVER = START + 2;
    /** Free blocks under a place in the nether, for the clicks that fail. */
    static final int BELOW = 14, NOT_LOWER = 11;
    private static final int SAME = 12;

    private final boolean nether;
    private final int pace;
    private final SkySites sites = new SkySites(BELOW);
    private final Chute chute;
    private AirStep step;
    private Cell bad;
    private int places, clicks;
    private String why = "";
    private State state = State.FLYING;

    /**
     * @param places it has tried before
     * @param pace   ticks from one click in the air to the next, at least
     */
    public SkyDown(boolean nether, int places, int pace) { this(nether, places, pace, new Chute()); }

    SkyDown(boolean nether, int places, int pace, Chute chute) {
        this.nether = nether;
        this.places = places;
        this.pace = pace;
        this.chute = chute;
        if (places >= PLACES) state = State.FAILED;
    }

    public State state() { return state; }
    public String why() { return why; }
    /** The first block of the portal, once it stands on it. */
    public Cell block() { return step.block(); }
    /** Places where it has clicked in vain. */
    public int places() { return places; }
    public int clicks() { return clicks + (step == null ? 0 : step.clicks()); }
    /** Whether it has clicked here, so that being thrown out now would count as a place that failed. */
    public boolean trying() { return state == State.COMING && step != null && step.clicks() > 0; }

    /**
     * Once per tick in the air, before the account moves.
     * @param may     whether it may begin now: in a glide, and no rocket pushes
     * @param allowed for what only the trip knows, such as places that turned out bad
     * @return how to look, or null when someone else has to fly
     */
    public Lander.Look tick(Sky g, boolean may, Predicate<Cell> allowed) {
        if (state == State.STANDS || state == State.FAILED) return null;
        if (step == null) {
            Lander.Look way = nether ? toSite(g, may, allowed) : overLand(g, may, allowed);
            if (step == null) {
                if (state != State.FAILED) state = way == null ? State.FLYING : State.COMING;
                return way;
            }
        }
        state = State.COMING;
        Lander.Look look = step.tick(g);
        if (step.state() == AirStep.State.STANDS) state = State.STANDS;
        if (step.state() != AirStep.State.FAILED) return look;
        why = step.why();
        clicks += step.clicks();
        bad = Cell.at(g.x(), g.y(), g.z());
        step = null;
        chute.stop();
        state = ++places >= PLACES ? State.FAILED : State.FLYING;
        return state == State.FAILED ? null : look;
    }

    /**
     * @param liked where it goes first, when there is such a place
     * @param built what is of a fortress, a bastion or a base
     */
    public void prefer(Predicate<Cell> liked, Predicate<Cell> built) {
        this.liked = liked;
        sites.built(built);
    }
    private Predicate<Cell> liked = c -> false;

    /** @param side which way of clicking it begins with, see {@link AirStep}. The other one gets its turn at the next place */
    public void begin(boolean side) { sideFirst = side; }
    private boolean sideFirst;
    /** The way of clicking at the place it is at. */
    public boolean side() { return sideFirst != (places % 2 == 1); }

    /** Something came up. It looks for another place, as long as it hasn't clicked here. */
    public void leave() {
        if (state != State.COMING || trying()) return;
        step = null;
        chute.stop();
        state = State.FLYING;
    }

    private int pause() { return pace << places; }

    // ---- where ----

    /** In the overworld nothing is up there, so it goes down right ahead. */
    private Lander.Look overLand(Sky g, boolean may, Predicate<Cell> allowed) {
        if (g.y() < LOWEST + START + SPARE) {
            state = State.FAILED;
            why = "it is too low for a portal in the air";
            return null;
        }
        if (!may) return null;
        Cell c = new Cell((int) Math.floor(g.x() + g.vx() * AHEAD), (int) Math.min(OVERWORLD, g.y() - NEXT_START), (int) Math.floor(g.z() + g.vz() * AHEAD));
        if (empty(g, c) && allowed.test(c)) step = new AirStep(c, LOWEST, CLICKS, pause(), side());
        return null;
    }

    private static boolean empty(Blocks b, Cell c) {
        for (int dx = -AROUND; dx <= AROUND; dx += STEP) for (int dz = -AROUND; dz <= AROUND; dz += STEP) {
            int top = b.top(c.x() + dx, c.z() + dz);
            if (top == Integer.MIN_VALUE || top > LOWEST - SPARE) return false;
        }
        return true;
    }

    private Lander.Look toSite(Sky g, boolean may, Predicate<Cell> allowed) {
        sites.look(g, g.x(), g.z());
        if (!may && chute.site() == null) return null;
        List<Cell> places = sites.found().stream().filter(c -> allowed.test(c) && (bad == null || bad.distance(c) > SAME)).toList();
        if (places.stream().anyMatch(liked)) places = places.stream().filter(liked).toList();
        places = places.stream().map(c -> c.up(START)).toList();
        Glide now = new Glide();
        now.x = g.x();
        now.y = g.y();
        now.z = g.z();
        now.vx = g.vx();
        now.vy = g.vy();
        now.vz = g.vz();
        now.yaw = g.yaw();
        now.pitch = g.pitch();
        Lander.Look way = chute.tick(g, now, places);
        Cell to = chute.site();
        if (way != null && g.y() - to.y() < TAKES_OVER) step = new AirStep(to, to.y() - START - NOT_LOWER, CLICKS, pause(), side());
        return way;
    }

    /** What it has found so far, best first. */
    public List<Cell> found() { return sites.found().stream().sorted(java.util.Comparator.comparing(c -> !liked.test(c))).toList(); }
    public int rounds() { return sites.rounds(); }
}
