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
    /** Too low to begin with it in the overworld. */
    public static final int LOW = LOWEST + 17;
    /** Free space over the land there. */
    private static final int SPARE = 12, AROUND = 32, STEP = 4;
    private static final double AHEAD = 25, NEXT_START = 4;
    /** Blocks above the wanted height of the block at which it should be slow, and from where on it is over the place for sure. */
    private static final int START = 5, TAKES_OVER = 4, RIGHT_ABOVE = 4;
    /** Who circles over a place in the nether has to be this much higher than over one on the ground. The block goes as far down as it takes for that. */
    public static final int OVER = START;
    /** Free blocks under a place in the nether, for the clicks that fail. */
    static final int BELOW = 10, NOT_LOWER = 7;
    private static final int SAME = 12, LOOK_EVERY = 4;

    private final boolean nether;
    private final int pace;
    private final SkySites sites = new SkySites(BELOW);
    private final Chute chute;
    private AirStep step;
    private Cell bad;
    private int places, clicks, refused;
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
    /** Whether the server has said no to both ways of clicking, each as often as it tries. More of the same only costs height. */
    public boolean refuses() { return refused >= 2; }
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
        // It sinks three blocks a second, so creeping to the middle of another column costs more height than there is.
        if (nether && step.clicks() == 0 && Math.hypot(step.x() - g.x(), step.z() - g.z()) > BESIDE && slow(g)) {
            AirStep mine = straightDown(g, allowed);
            if (mine != null) step = mine;
        }
        Lander.Look look = step.tick(g);
        if (step.state() == AirStep.State.STANDS) state = State.STANDS;
        if (step.state() != AirStep.State.FAILED) return look;
        why = step.why();
        clicks += step.clicks();
        refused = step.refused() ? refused + 1 : 0;
        if (refuses()) why = "the server took none of " + clicks + " blocks in the air";
        bad = Cell.at(g.x(), g.y(), g.z());
        step = null;
        chute.stop();
        state = ++places >= PLACES || refuses() ? State.FAILED : State.FLYING;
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
        if (g.y() < LOW) {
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

    /** Slow enough for the block, and how far beside the middle of a column still is above it. */
    private static final double HANGS = 0.25, BESIDE = 0.6;
    private static boolean slow(Sky g) { return g.gliding() && Math.hypot(g.vx(), g.vz()) < HANGS && Math.abs(g.vy()) < HANGS; }

    /** Down from where it is, or null when there is no room for that. */
    private AirStep straightDown(Sky g, Predicate<Cell> allowed) {
        Cell to = Cell.at(g.x(), g.y(), g.z());
        String no = "it is too high";
        for (int down = 4; down <= START + 2; down++) {
            Cell c = to.up(-down);
            if (c.y() > SkySites.HIGHEST) continue;
            no = refuses(g, c, allowed);
            if (no == null) return new AirStep(to, c.y() - NOT_LOWER, CLICKS, pause(), side());
        }
        lost = "right below it " + no;
        return null;
    }

    /** What is wrong with a place right where it is, or null. */
    private String refuses(Sky g, Cell c, Predicate<Cell> allowed) {
        if (c.y() < SkySites.LOWEST) return "it is too low";
        if (!allowed.test(c)) return "is a place that the trip doesn't want";
        if (bad != null && bad.distance(c) <= SAME) return "it failed before";
        return sites.good(g, c) ? sites.fine(g, c) ? null : "is a fortress" : "there is no room";
    }

    /** Where it hung and then found no place. Stopping there again would end the same way. */
    private final List<Cell> broke = new java.util.ArrayList<>();
    private static final int BROKE = 12, MOST_SPINS = 3;
    /** Blocks it sinks while it turns and a rocket still pushes, at most. */
    private static final int SINKS = 6;
    private boolean stopsWell(Sky g, Cell c, Predicate<Cell> allowed) { return broke.stream().noneMatch(p -> p.distance(c) < BROKE) && refuses(g, c, allowed) == null; }

    private String lost = "";
    /** Why it broke off the last time without having clicked, with how fast it was. */
    public String lost(Sky g) { return String.format(java.util.Locale.ROOT, "%s, with %.2f blocks a tick and %.2f down", lost, Math.hypot(g.vx(), g.vz()), -g.vy()); }

    private static Glide now(Sky g) {
        Glide now = new Glide();
        now.x = g.x();
        now.y = g.y();
        now.z = g.z();
        now.vx = g.vx();
        now.vy = g.vy();
        now.vz = g.vz();
        now.yaw = g.yaw();
        now.pitch = g.pitch();
        return now;
    }

    private Lander.Look toSite(Sky g, boolean may, Predicate<Cell> allowed) {
        if (Double.isNaN(aroundX)) sites.look(g, g.x(), g.z());
        else sites.look(g, aroundX, aroundZ);
        if (!may && chute.site() == null) {
            boolean spins = spun > 0;
            Lander.Look round = pushed ? spin(g, now(g), allowed) : null;
            if (spins && round == null) broke.add(Cell.at(g.x(), g.y() - START - 2, g.z()));
            return round;
        }
        // Right after that it brakes at once. A pause would hand it back to the wings.
        boolean turned = spun > 0 && chute.site() == null;
        List<Cell> places = sites.found().stream().filter(c -> allowed.test(c) && (bad == null || bad.distance(c) > SAME)).toList();
        if (places.stream().anyMatch(liked)) places = places.stream().filter(liked).toList();
        if (chute.site() == null) {
            if (++ticks % LOOK_EVERY != 0 && !turned) return null;
            places = places.stream().map(c -> below(g, c)).filter(java.util.Objects::nonNull).toList();
        }
        // Once it hangs there anyway, the block goes right below it.
        if (may && slow(g)) {
            step = straightDown(g, allowed);
            if (step != null) {
                spun = 0;
                return null;
            }
        }
        Glide now = now(g);
        if (chute.site() == null) here(g, now, allowed);
        Lander.Look way = chute.tick(g, now, places);
        // Slower it stops sooner, and right here there is room.
        if (way == null && turned) way = spin(g, now, allowed);
        else spun = 0;
        if (way == null && slow(g)) lost += ", and no way to one of " + places.size() + " places";
        else if (way == null) lost = "no way down to one of " + places.size() + " places";
        if (way == null && turned) broke.add(Cell.at(g.x(), g.y() - START - 2, g.z()));
        if (way != null && chute.site() == null) return way;
        Cell to = chute.site();
        // Not from the side: only the way down looks at what is in between.
        if (way != null && g.y() - to.y() < TAKES_OVER && Math.hypot(to.middleX() - g.x(), to.middleZ() - g.z()) < RIGHT_ABOVE) step = new AirStep(to, to.y() - START - NOT_LOWER, CLICKS, pause(), side());
        return way;
    }

    /** Right where it is, when there is enough room. That needs no way to one of the places. */
    private void here(Sky g, Glide now, Predicate<Cell> allowed) {
        Glide end = Chute.stops(now);
        Cell c = Cell.at(end.x, end.y - START - 2, end.z);
        if (c.y() > SkySites.HIGHEST) c = c.up(SkySites.HIGHEST - c.y());
        if (!stopsWell(g, c, allowed)) return;
        chute.brake(g, now, c.up(START));
    }

    /** @param now whether only a rocket that still pushes keeps it from braking */
    public void pushed(boolean now) { pushed = now; }
    private boolean pushed;
    private int spun;
    /** Longer than any rocket. How far it turns in a tick, in how many it hardly moves any more, and how fast that is. */
    private static final int SPINS = 60, STOPPED = 20;
    private static final float QUARTER = 90;
    private static final double SLOW = 0.15;

    /** A rocket pushes the way it looks. A quarter of a turn each tick keeps it on the spot, until the rocket is out and it can brake. */
    private Lander.Look spin(Sky g, Glide now, Predicate<Cell> allowed) {
        // Slower than that nothing changes any more by waiting.
        if (spun >= SPINS || !pushed && Math.hypot(g.vx(), g.vz()) < SLOW) {
            if (spun >= SPINS) lost = "a rocket pushed for too long";
            spun = 0;
            return null;
        }
        if (spun == 0) {
            for (int t = 0; t < STOPPED; t++) {
                now.yaw += QUARTER;
                now.pitch = 0;
                now.tick(true);
            }
            Cell c = Cell.at(now.x, now.y - START - 2, now.z);
            if (c.y() > SkySites.HIGHEST) c = c.up(SkySites.HIGHEST - c.y());
            // The rocket may go on for longer than that, and it sinks all the time.
            if (broke.size() >= MOST_SPINS || !stopsWell(g, c, allowed) || refuses(g, c.up(-SINKS), allowed) != null) return null;
        }
        spun++;
        return new Lander.Look(g.yaw() + QUARTER, 0);
    }

    /** Where it would be slow, above this place or lower in the same column, so that it can glide there from here. */
    private Cell below(Sky g, Cell c) {
        int y = Math.min(c.y(), (int) Math.floor(g.y()) - START - 2);
        if (y < SkySites.LOWER) return null;
        Cell lower = c.up(y - c.y());
        return y == c.y() || sites.good(g, lower) ? lower.up(START) : null;
    }
    private int ticks;

    /** What it has found so far, best first. */
    public List<Cell> found() { return sites.found().stream().sorted(java.util.Comparator.comparing(c -> !liked.test(c))).toList(); }
    public int rounds() { return sites.rounds(); }
    public boolean complete() { return sites.complete(); }

    /** Looks for places around there from now on, and not around itself. */
    public void around(double x, double z) {
        aroundX = x;
        aroundZ = z;
    }
    private double aroundX = Double.NaN, aroundZ;
    /** On the way there, before it may go down anywhere. */
    public void lookAhead(Blocks b) { sites.look(b, aroundX, aroundZ); }
}
