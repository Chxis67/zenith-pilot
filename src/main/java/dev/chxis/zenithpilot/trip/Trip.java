package dev.chxis.zenithpilot.trip;

import dev.chxis.zenithpilot.ground.Arrival;
import dev.chxis.zenithpilot.ground.Arrival.How;
import dev.chxis.zenithpilot.ground.Arrival.Verdict;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Hollow;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.DoublePredicate;

/**
 * A whole way through the nether, as steps. It says what to do next and hears how that went, and knows nothing of the game.
 *
 * <p>Only what is in {@link Saved} is kept. After a disconnect the world decides where it goes on: the dimension first,
 * then whether it stands, and what is around.
 */
public final class Trip {
    /** On the way to the first portal, just arrived in the nether, flying there, near the goal there, and out of the nether again. */
    public enum Leg { GOING, IN, FLY, LAST, OUT }

    public enum What {
        WAIT,
        /** The usual flight toward the mark. */
        ONWARD,
        /** Lands if it is in the air, builds a portal or takes the one that burns there, and goes through. */
        PORTAL,
        /** Walks to {@link Do#at} and stays outside for a moment. */
        STEP_OUT,
        /** The same, and then back in and through. */
        BACK,
        /** Makes a place beside the portal it stands in, because there is none. */
        OPEN,
        /** Walks to {@link Do#at} and digs up from there until it can take off. */
        DIG_UP,
        /** Under the sea: steps up to its floor from {@link Do#at}, up through the water, and onto a block at the surface. */
        SEA_UP,
        /** Walks to {@link Do#at} and digs from there to where there is room to fly. */
        TUNNEL,
        /** Walks from somewhere in a tunnel back to {@link Do#at}, beside the portal. */
        RETURN,
        /** Through the nether to x and z, also from the ground. */
        FLY,
        /** Looks for a building place in the nether around x and z, and lands there. */
        LAND,
        /** Lands as soon as it can, around x and z, and builds nothing there. With {@link Do#at}, close to that. */
        SETTLE,
        /** From the air onto a block of its own right before {@link Do#at}, where the way to the portal at x and z begins. */
        GATE,
        /** Puts a block under itself in the air, beside a wall and out of reach of what is on the floor. */
        PERCH,
        /** The usual flight takes over for good. */
        FINISH,
        /** Logs out and tells. It goes on when someone starts it. */
        STOP
    }

    /** @param at where to walk to, or null */
    public record Do(What what, Cell at, double x, double z, String text) { }

    /** How the last thing it was told goes. NEVER means that trying again elsewhere doesn't help, such as when something is missing. */
    public enum Work { BUSY, DONE, FAILED, NEVER }

    /**
     * @param ready   whether the world around and the health are known
     * @param work    about the last {@link Do}
     * @param why     when that failed
     * @param verdict about the place it stands at, or null in the air
     * @param obsidian that it carries
     * @param low     what has nearly run out, or null
     * @param lit     whether a portal burns next to it. Only asked for after it fled
     */
    public record Seen(boolean nether, boolean ready, boolean airborne, double x, double z, Work work, String why, Verdict verdict, int obsidian, boolean inPortal, String low, boolean lit) { }

    public record Spot(double x, double z) {
        public double away(double ox, double oz) { return Math.hypot(ox - x, oz - z); }
    }

    /** What goes into the file. */
    public static final class Saved {
        /** The mark, in overworld blocks. */
        public double x, z;
        /** Closer to the mark than this it doesn't go into the nether any more. */
        public double shortest;
        public Leg leg = Leg.GOING;
        /** Whether it wanted back through the portal it came out of, because the other side was bad. */
        public boolean back;
        /** Whether it has to get out of the portal it stands in before anything else. */
        public boolean leave;
        public int badArrivals, badExits, failed;
        /** When the last steps on foot began, in ticks of the trip, and where. And what it carried then. */
        public List<Long> steps = new ArrayList<>();
        public long clock;
        public Spot stepsAt;
        public int carried = -1;
        /** Whether it has gone back because of those already. */
        public boolean circled;
        /** How often in a row it left for a while, and where the last time. */
        public int outs;
        /** How many of those were because of monsters. */
        public int mobs;
        /** It left because of a monster, and that is still there when it comes back. */
        public boolean fled;
        public Spot outAt;
        /** How often it left from the flight, where it wanted to then, and how near it had been to that. */
        public int flightOuts;
        /** Where it has left for a while, both kinds together. */
        public List<Spot> left = new ArrayList<>();
        public Spot flightTo;
        public double flightLeft;
        /** There is no way up out of this cave. */
        public boolean noWayUp;
        /** Beside the portal it came out of under the sea, while it is on its way up from there, and whether that didn't work. */
        public Cell under;
        public boolean noSea;
        /** It came out where the way on is narrow and tries to fly out, and whether that didn't work. */
        public boolean tight, trapped;
        /** It is on its way through a tunnel. */
        public boolean digging;
        /** Next to the portal it came out of, until it is away from there. */
        public Cell beside;
        /** How often it went back because of that. */
        public int hollows;
        /** What it says at the end. It is over once it is in the air, and not before. */
        public String ends;
        /** Where it goes in the nether, when that isn't right at the mark. */
        public Spot goal;
        /** Where it came in, and the nearest to the mark it has been since. */
        public Spot entered, nearest;
        /** Where it looks for the way out instead of at the mark, because it can't get there. */
        public Spot instead;
        /** 1 for the nearest place it got to, 2 for where it came in, {@link Trip#OUTSIDE} for places further and further away. */
        public int settled;
        /** Those it has flown to, and the clock when that began. None of them comes twice, also after a login. */
        public List<Spot> outside = new ArrayList<>();
        public long outsideSince;
        /** Someone started it after that ended. It begins near the mark again, once it has enough to do more than land. */
        public boolean anew;
        /** It came back from a bad exit with too few blocks for another portal, so it lands and logs out. */
        public boolean lacks;
        /** Where it shouldn't build again, for each side in its own blocks. */
        public List<Spot> spoiledHere = new ArrayList<>(), spoiledNether = new ArrayList<>();
        /** Where it came down for a portal and then left without one, on this side. */
        public List<Spot> lefts = new ArrayList<>();
        /** Where in the nether it came out under the sea from, and whether it is coming back from such a place now. */
        public List<Spot> seas = new ArrayList<>();
        public boolean sea;
        /** Where in the nether a portal led to a bad place. */
        public List<Spot> wrong = new ArrayList<>();
        /** Beside the portal it came in through, and where it took off from there. Those can be far apart, with a tunnel in between. */
        public Cell gate, door;
        /** How often it couldn't get there. */
        public int gates;
        /** Where it flew first from there. Below may be another cave without a way up. */
        public List<Cell> trail = new ArrayList<>();
        /** Where it was too narrow to fly, as x, y and z. */
        public List<double[]> narrow = new ArrayList<>();
        /** Whether it stands on a block of its own in the air. */
        public boolean perched;
        /** Every exit near the mark was bad, so it went back to where it came in. */
        public boolean home;
        /** Where it flies over first so that it doesn't follow a highway, and the goal that was for. */
        public Spot by, byFor;
        /** What had nearly run out in the nether, or null. Then it lands there and waits for more. */
        public String low;
        /** Whether someone started it again since, so that it has to look what is in the bag now. */
        public boolean recheck;
        /** Why it stopped, or null. */
        public String stopped;
        /** Whether it stood on the ground then. */
        public boolean stands;
        public long started;

        public boolean valid() { return Double.isFinite(x) && Double.isFinite(z) && leg != null && spoiledHere != null && spoiledNether != null; }
    }

    public static final int SCALE = 8;
    /** Nether blocks between two places to build. Closer than 17 the same bad exit would catch it again. */
    public static final int APART = 48;
    /** It begins to look for ground this far away, and goes back when it is carried off further than that. Every block here is eight out there, and the mark is on land where a place further off may be under the sea. */
    private static final int LOOK_FROM = 48, TOO_FAR = 230;
    /** With the goal this much further on there may be another way past the highways. */
    private static final int OTHER_WAY = 120;
    /** Known land may be this close to a bad place. The server looks 128 blocks around for a portal that is there already, so 16 would be the least. */
    private static final int CLOSE = 24;
    /** How far from where it wants to come out it looks for land on the map, and how close to each other. */
    private static final int COAST = 120, BETWEEN = 12;
    /** A sea is large, so the next place is this far away. Land the map knows may be nearer. */
    private static final int SEA = 150;
    private static final int TRIES = 3, EXITS = 3, OUTS = 3;
    /** Places it tries in the nether for the way out. */
    private static final int PLACES = 12, WAYS = 3;
    /** Nether blocks nearer to the mark that make another way out worth it, and between two places it remembers. */
    private static final int NEARER = 100, STEP = 16;
    /** What a portal in the air takes, with everything that can go wrong. */
    public static final int ANOTHER = 16;
    /** For one portal in and one out. */
    private static final int OBSIDIAN = 20;
    /** Ticks without getting nearer. A way around that takes longer isn't worth it. */
    private static final int LONGEST_WAY = 2400;
    /** Less near the goal: this and a bit for each block that is left. */
    private static final int SHORTEST_WAY = 400, CLOSE_BY = 250;
    private static final int SURE = 40, COMPANY = 200, UNKNOWN = 1200;
    /** It looks for places further out. Turning back is a waste on a long trip, so that only comes this close to the first portal, in nether blocks. */
    private static final int OUTSIDE = 3, BEGUN = 300;
    /** Nether blocks from the mark for those, so 1,200 to 4,800 out there, and from one to the next and to the other rings. */
    private static final int OUT_FROM = 150, OUT_TO = 600, OUT_STEP = 25, OUT_APART = 100;
    /** Places, after how many of them it begins further out and by how much, and ticks for all of them. A flight that finds no way counts twice. */
    private static final int OUT_PLACES = 8, OUT_EACH = 2, OUT_FURTHER = 150, OUT_LONGEST = 45 * 60 * 20;
    /** What land that the map knows is worth, in nether blocks further from the mark, and what it must have left when it gets there. */
    private static final int KNOWN_LAND = 150, LEFT_OVER = 200;

    private final Saved saved;
    private final Runnable save;
    private Do last;
    private int bad, unknown;
    /** How often it couldn't step out here, and how often it has tried to fly out because there was no way back. */
    private int refused, aways;
    /** How near to the goal it has been, and ticks since then. */
    private double closest;
    private Spot toward;
    private int strayed;
    private Coast coast = Coast.NOTHING;

    public Trip(Saved saved, Runnable save) {
        this.saved = saved;
        this.save = save;
    }

    public Saved saved() { return saved; }
    /** What the map knows by now. */
    public void coast(Coast now) { coast = now; }
    /** Where it wants to come out, in overworld blocks. */
    public Spot exit() { return new Spot(around().x * SCALE, around().z * SCALE); }

    /** Someone starts it again after it stopped. They know why it did, so it gets every try again. */
    public void again() {
        saved.outs = saved.mobs = saved.flightOuts = 0;
        saved.left.clear();
        saved.steps.clear();
        saved.circled = false;
        saved.recheck = saved.low != null;
        if (saved.stopped == null) return;
        saved.stopped = null;
        saved.failed = saved.badArrivals = saved.badExits = 0;
        saved.home = spent = false;
        if (saved.settled == OUTSIDE) {
            saved.outsideSince = saved.clock;
            saved.anew |= noPlace() || saved.outside.size() >= OUT_PLACES;
            if (!saved.anew) saved.failed = PLACES - 1;
            else if (saved.low == null) anew();
        }
        save.run();
    }

    private void anew() {
        saved.anew = false;
        saved.outside.clear();
        saved.settled = saved.failed = 0;
        saved.goal = saved.instead = null;
    }

    /**
     * Where it moves on to when there is no place to land where it is, in nether blocks: toward the mark. When it has looked
     * further out already, all the land around the mark was bad, so away from there.
     */
    public Spot onward(double x, double z) {
        Spot to = around();
        return saved.settled != OUTSIDE || to.away(x, z) < 1 ? to : new Spot(2 * x - to.x, 2 * z - to.z);
    }

    /** It goes on by itself after a while. Unlike somebody who starts it again that doesn't forget how often it has left, or it would never end. */
    public void later() {
        saved.stopped = null;
        saved.stands = false;
        save.run();
    }

    /** Someone stops it where it can't just end. */
    public void halt(String why) {
        saved.stopped = why;
        saved.stands = false;
        save.run();
    }

    /** A monster makes it leave. */
    public void fled() {
        saved.fled = true;
        save.run();
    }

    /** How often it leaves because of monsters at one place. They are still there when it comes back. */
    public static final int MOBS = 2;

    /** Whether it has done that as often as it should here. */
    public boolean cornered(double x, double z) { return saved.mobs >= MOBS && saved.outAt != null && saved.outAt.away(x, z) <= APART; }

    /** It wants to leave for a while. @return whether it may come back by itself, which it only does a few times at one place */
    public boolean leaves(double x, double z) { return leaves(x, z, false); }
    public boolean leaves(double x, double z, boolean mob) {
        if (saved.outAt == null || saved.outAt.away(x, z) > APART) saved.outs = saved.mobs = 0;
        if (mob) saved.mobs++;
        saved.outAt = new Spot(x, z);
        boolean back = ++saved.outs <= OUTS & rarely(x, z);
        if (!back) {
            // Whoever starts it again wants it to try.
            saved.outs = saved.mobs = 0;
            saved.left.clear();
        }
        save.run();
        return back;
    }

    /** A tunnel and the air in front of it count for themselves, and each could begin anew because of the other. */
    private boolean rarely(double x, double z) {
        if (saved.left.stream().filter(s -> s.away(x, z) <= 2 * APART).count() >= ALL_OUTS) return false;
        saved.left.add(new Spot(x, z));
        return true;
    }
    private static final int ALL_OUTS = 6;

    /** Nether blocks nearer to the goal after which the flight has got on. */
    private static final int GOT_ON = 500;

    /** The same for the flight. That circles, so it isn't about one place, but about getting nearer. */
    public boolean leavesFlight(double x, double z) {
        Spot to = goal();
        double left = to.away(x, z);
        // Such as on its way back. The next place to look at is never that far.
        boolean other = saved.flightTo == null || saved.flightTo.away(to.x, to.z) > GOT_ON;
        if (other || left < saved.flightLeft - GOT_ON) saved.flightOuts = 0;
        if (other) saved.flightTo = to;
        saved.flightLeft = other ? left : Math.min(saved.flightLeft, left);
        boolean back = ++saved.flightOuts <= OUTS & rarely(x, z);
        if (!back) {
            saved.flightOuts = 0;
            saved.left.clear();
        }
        save.run();
        return back;
    }

    /** Another connection, or the other side of a portal. */
    public void forget() {
        last = null;
        walks = false;
        stuck = opened = looks = 0;
        bad = unknown = 0;
        tunnels = refused = aways = 0;
    }

    /** The same place, so what didn't work there still counts. */
    private void afresh() {
        int before = refused, flown = aways;
        forget();
        refused = before;
        aways = flown;
    }

    /** After a login it hangs there without any speed, so what didn't work before may work now. */
    public void joined() {
        forget();
        perches = 0;
        perch = given = false;
    }

    /** Once per tick. The same answer as before means going on with it. */
    public Do tick(Seen s) {
        if (saved.stopped != null) return new Do(What.STOP, null, 0, 0, saved.stopped);
        if (cross(s.nether())) {
            forget();
            save.run();
        }
        Work work = last == null ? Work.BUSY : s.work();
        Leg from = saved.leg;
        boolean fled = saved.fled;
        int failed = saved.failed;
        if (s.airborne()) saved.leave = false;
        air = s.airborne() ? air + 1 : 0;
        Do next = low(s, work);
        // Where it stands counts, not what it remembers. On the way out it still has to get far enough from it.
        if (saved.leave && s.ready() && !s.inPortal() && !(did(What.STEP_OUT) && !failed(work))) {
            saved.leave = false;
            if (did(What.STEP_OUT)) {
                afresh();
                work = Work.BUSY;
            }
        }
        if (next == null && saved.leave) next = leave(s, work);
        if (next == null) {
            if (did(What.STEP_OUT) && work == Work.DONE && saved.leave) {
                saved.leave = false;
                afresh();
                work = Work.BUSY;
            }
            if (s.nether()) nearest(s);
            if (s.nether() && (spoiled(goal().x, goal().z) || saved.goal == null && sea(goal().x, goal().z))) elsewhere(s);
            next = sea(s, work);
            if (next == null) next = stuck(s, work);
            if (next == null) next = spent(s);
            if (next == null) next = saved.ends != null && !s.nether() ? new Do(What.FINISH, null, 0, 0, saved.ends) : next(s, work);
            if (next.what == What.FINISH && air < UP) {
                saved.ends = next.text;
                next = plain(What.ONWARD, "Taking off");
            }
            // Nothing takes off inside a portal, and it would be carried away while it tries.
            if (s.inPortal() && !s.airborne() && (next.what == What.ONWARD || next.what == What.FLY || next.what == What.FINISH)) {
                saved.leave = true;
                afresh();
                next = leave(s, Work.BUSY);
            }
        }
        next = onceMore(s, from, fled, failed, next);
        next = circles(s, work, next);
        if (next.what == What.FINISH || next.what == What.STOP || !next.equals(last)) {
            if (next.what == What.BACK) saved.back = true;
            if (next.what == What.STOP) {
                saved.stopped = next.text;
                saved.stands = !s.airborne();
            }
            save.run();
        }
        return last = next;
    }

    /** Steps on foot that may begin at one place within this time, when nothing comes of them, and how many however long it takes. */
    private static final int STEPS = 12, STEPS_IN = 3600, ALL_STEPS = 30;
    private static final double MOVED = 3;
    public static final String CIRCLES = "it tried one thing after another at the same place in the nether, and none of them got it any further";

    /** Whether it is about to give that up. Only then somebody has to look whether a portal burns next to it. */
    public boolean circles() { return many(1); }
    private boolean many(int more) { return saved.steps.size() + more > (saved.circled ? STEPS : ALL_STEPS) || saved.steps.stream().filter(at -> at >= saved.clock - STEPS_IN).count() + more > STEPS; }

    /** The full blocks and the pickaxes it has. A step that uses some of them does something. */
    public void carries(int now) {
        if (now == saved.carried) return;
        if (saved.carried >= 0) saved.steps.clear();
        saved.carried = now;
    }

    /**
     * Whatever it is that doesn't work, and whoever forgets how often: after this many steps that lead nowhere it goes back through
     * the portal, or out for a while. It is stored, so a login doesn't change it, and how often it leaves has its own limit.
     */
    private Do circles(Seen s, Work work, Do next) {
        saved.clock++;
        if (!s.nether()) {
            saved.steps.clear();
            return next;
        }
        if (saved.stepsAt == null || saved.stepsAt.away(s.x(), s.z()) > MOVED) {
            saved.stepsAt = new Spot(s.x(), s.z());
            saved.steps.clear();
            saved.circled = false;
            refused = aways = 0;
        }
        if (s.airborne() || next.what == What.WAIT || next.what == What.FINISH || next.what == What.STOP || next.equals(last) && work == Work.BUSY) return next;
        saved.steps.add(saved.clock);
        if (!many(0)) return next;
        saved.steps.clear();
        Cell beside = s.verdict() != null && s.verdict().how() != How.GOOD && s.verdict().out() != null ? s.verdict().out() : saved.beside != null && !gone(s) ? saved.beside : null;
        if (!saved.circled && (s.inPortal() || s.lit()) && beside != null && (saved.leg == Leg.IN || saved.leg == Leg.FLY)) {
            saved.circled = true;
            leg(Leg.IN);
            return new Do(What.BACK, beside, 0, 0, "Going back, because nothing else has worked here");
        }
        saved.circled = false;
        return stop(CIRCLES);
    }

    /**
     * Whatever makes it leave a place where it came down for a portal: that costs rockets, and at the same place it ends the same
     * way again. Being pushed off doesn't count, and the way home has its own counts.
     */
    private Do onceMore(Seen s, Leg from, boolean fled, int failed, Do next) {
        if (s.airborne()) flew = true;
        if (!flew || s.airborne() || goesHome() || !(from == Leg.LAST && next.what == What.FLY || from == Leg.GOING && next.what == What.ONWARD)) return next;
        flew = false;
        saved.lefts.add(new Spot(s.x(), s.z()));
        save.run();
        if (saved.lefts.stream().filter(p -> p.away(s.x(), s.z()) < SAME).count() < TRIES) return next;
        saved.lefts.removeIf(p -> p.away(s.x(), s.z()) < SAME);
        if (from == Leg.GOING) {
            // Over once it is in the air, like every other end.
            saved.ends = "It came down at the same place " + TRIES + " times and built no portal, so it goes on through the overworld";
            return plain(What.ONWARD, "Taking off");
        }
        spoil(s);
        // Monsters alone don't make it run out of places, and no try counts twice.
        if (!fled && saved.failed == failed && ++saved.failed >= PLACES) {
            if (!settle(s)) return nowhere(s);
        } else elsewhere(s);
        leg(Leg.FLY);
        return flying(s, Work.BUSY);
    }
    /** Whether it was in the air since it left the last time. */
    private boolean flew = true;
    private static final int SAME = 24;

    /** Running out of something in the nether: down to the ground, out, and staying there until someone has put more in the bag. */
    private Do low(Seen s, Work work) {
        if (saved.low == null) {
            if (s.low() == null || !s.nether() || saved.leg == Leg.GOING || saved.leg == Leg.OUT) return null;
            saved.low = s.low();
            if (saved.leg == Leg.IN && s.airborne()) leg(Leg.FLY);
            // Whatever took it may still be there.
            standing = s.airborne() ? 0 : STANDS;
            if (s.airborne()) news = "It is running low in the nether, " + saved.low + ". It lands and logs out there.";
            save.run();
        }
        boolean over = !s.nether();
        if (!over && saved.recheck && s.ready()) {
            saved.recheck = false;
            if (s.low() == null) over = true;
            else {
                saved.low = s.low();
                if (!s.airborne()) return stop("it is still low, " + saved.low + ". " + MORE);
            }
        }
        if (over) {
            saved.low = null;
            if (saved.anew) anew();
            saved.recheck = false;
            last = null;
            save.run();
            return null;
        }
        if (s.airborne()) {
            standing = 0;
            if (did(What.SETTLE) && failed(work)) return stop(because() + ", and it found no place to land in time. It left in the air in the nether, and the trip is kept. When you start it, it tries to land again");
            return did(What.SETTLE) ? last : new Do(What.SETTLE, null, s.x(), s.z(), noPlace() ? "There is no place for the second portal, so it lands" : "Running low, so it lands");
        }
        if (saved.recheck || ++standing < STANDS) return plain(What.WAIT, noPlace() ? "There is no place for the second portal, so it logs out here" : "Running low, so it logs out here");
        return stop(because() + ". " + (noPlace() ? "It stands in the nether, about " + String.format(java.util.Locale.ROOT, "%,d", Math.round(mark().away(s.x(), s.z()) * SCALE / 100) * 100) + " overworld blocks from the mark, and the trip is kept. Start it and it tries again, beginning near the mark, or join the account and build a portal yourself" : MORE));
    }
    private static final String NO_PLACE = "it found no place for the second portal";
    private boolean noPlace() { return saved.low != null && saved.low.startsWith(NO_PLACE); }
    private String because() { return noPlace() ? saved.low : "it is running low, " + saved.low; }
    /** Down first when it can't get out of the nether, because whoever logs in there comes back at that place. */
    private Do nowhere(Seen s) {
        if (!s.airborne() && saved.settled == 2) return stop("there is no place to land in the nether");
        if (!saved.home || another(s)) {
            saved.low = NO_PLACE + (saved.settled == OUTSIDE || spent ? ", near the mark or further out" : "");
            saved.failed = 0;
            standing = s.airborne() ? 0 : STANDS;
            if (s.airborne()) news = "It found no place for the second portal. It lands and logs out there.";
            save.run();
            return low(s, Work.BUSY);
        }
        return down(s, "can't get to the first one");
    }
    /**
     * Whether it looks on for a place to land after the first minute. Leaving in the air is bad, as whoever joins there falls,
     * but running out of anything there is worse.
     * @param totems whether there are enough, and none went off since it began to look
     * @param leaves the health at which it logs out
     * @param wear   what is left of all good elytras
     */
    public static boolean looksOn(boolean totems, float health, float leaves, int rockets, int wear) { return totems && health >= Math.max(14, leaves + 4) && rockets >= 150 && wear >= 400; }

    /** Lands because it can't build the next portal, and says so once it stands. */
    private Do down(Seen s, String back) {
        saved.low = "it has too few blocks for another portal (missing: " + missing(s) + ") and " + back;
        saved.failed = 0;
        news = "It has too few blocks for another portal and " + back + ". It lands and logs out there.";
        save.run();
        return low(s, Work.BUSY);
    }
    private int standing;
    private static final int STANDS = 30;
    private static final String MORE = "It stands in the nether, and the trip is kept. Join the account and put more in its bag, and then start it";

    /** Where it is overrules what it was doing, also when the server went back in time. */
    private boolean cross(boolean nether) {
        Leg now = saved.leg;
        switch (now) {
            case GOING -> { if (nether) saved.leg = Leg.IN; }
            case IN, FLY -> {
                if (nether) return false;
                saved.leg = Leg.GOING;
                saved.goal = saved.instead = saved.entered = saved.nearest = null;
                saved.gate = saved.door = null;
                saved.trail.clear();
                saved.gates = 0;
                saved.settled = 0;
            }
            case LAST -> { if (!nether) saved.leg = Leg.OUT; }
            case OUT -> {
                if (!nether) return false;
                saved.leg = Leg.LAST;
            }
        }
        if (saved.leg == now) return false;
        saved.leave = saved.noWayUp = saved.noSea = saved.fled = saved.tight = saved.trapped = saved.digging = given = false;
        tunnels = 0;
        saved.beside = saved.under = null;
        saved.lefts.clear();
        saved.ends = null;
        stuck = 0;
        saved.outAt = null;
        saved.mobs = 0;
        // Without having wanted it, the portal only carried it over while it was logging in.
        if (saved.back && saved.leg == Leg.GOING) saved.badArrivals++;
        if (saved.back && saved.leg == Leg.LAST) saved.badExits++;
        if (!saved.back) return true;
        saved.back = false;
        fresh = true;
        return true;
    }

    /** It has come back from a bad side, and the place it stands at now leads there. */
    private boolean fresh;

    private Do next(Seen s, Work work) {
        if (fresh) {
            fresh = false;
            spoil(s);
            if (s.nether() && saved.sea) saved.seas.add(new Spot(s.x(), s.z()));
            saved.sea = false;
            if (s.nether()) saved.wrong.add(new Spot(s.x(), s.z()));
            if (s.nether() && !saved.home && (saved.badExits >= EXITS || !another(s)) && begun(s.x(), s.z())) home(s);
            else if (s.nether() && !saved.home && saved.badExits >= EXITS && saved.settled != OUTSIDE) spent = !outside(s);
            else if (s.nether()) elsewhere(s);
            saved.lacks = s.nether() && !saved.home && !another(s);
            save.run();
        }
        if (s.airborne()) saved.fled = false;
        if (saved.fled) {
            Do other = otherwise(s);
            if (other != null) return other;
        }
        if (saved.leg == Leg.FLY || saved.leg == Leg.LAST) {
            Do again = trapped(s, work);
            if (again != null) return again;
        }
        return switch (saved.leg) {
            case GOING -> going(s, work);
            case IN -> arrived(s, work);
            case FLY -> flying(s, work);
            case LAST -> last(s, work);
            case OUT -> out(s, work);
        };
    }

    /**
     * Not what it was doing when the monster came: through the portal if that burns, and otherwise away from there. On the other
     * side of a portal the usual way does that, as long as it doesn't wait for the monster to go.
     */
    private Do otherwise(Seen s) {
        Verdict v = s.verdict();
        if ((!s.ready() || v == null || v.how() == How.UNKNOWN) && ++unknown <= UNKNOWN) return plain(What.WAIT, "Looking round after a monster");
        unknown = 0;
        saved.fled = false;
        switch (saved.leg) {
            case GOING -> {
                if (s.lit()) return plain(What.PORTAL, "Making the first portal");
                spoil(s);
            }
            case LAST -> {
                if (s.lit()) return plain(What.PORTAL, "Making the second portal");
                spoil(s);
                if (++saved.failed < PLACES) elsewhere(s);
                else if (!settle(s)) return stop("there were monsters everywhere in the nether");
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            case OUT -> {
                // Without one it was on its way up already, or an explosion put it out.
                if (s.lit() && v != null && v.how() != How.GOOD && v.out() != null && saved.badExits + 1 < EXITS && another(s)) return new Do(What.BACK, v.out(), 0, 0, "Going back, because a monster is there");
            }
            // Between them and the next place there is only the portal.
            case IN -> { if (s.lit() && v != null && v.how() == How.COMPANY && v.out() != null) return new Do(What.BACK, v.out(), 0, 0, "Going back, because a monster is there"); }
            default -> { }
        }
        return null;
    }

    private Do going(Seen s, Work work) {
        double left = Math.hypot(saved.x - s.x(), saved.z - s.z());
        if (left < saved.shortest) return finish("It is close to the mark already, so it goes on through the overworld");
        if (saved.badArrivals >= TRIES) return finish("It came out at a bad place in the nether " + TRIES + " times, so it goes on through the overworld");
        if (did(What.PORTAL) && failed(work)) {
            if (work == Work.NEVER) return finish("It goes on through the overworld, because " + s.why());
            if (++saved.failed >= TRIES) return finish("The portal didn't work " + TRIES + " times, the last time because " + s.why() + ". It goes on through the overworld");
            spoil(s);
        }
        if (!did(What.PORTAL) && s.obsidian() < OBSIDIAN) return finish("There isn't enough obsidian to get out of the nether again, so it goes on through the overworld");
        if (saved.spoiledHere.stream().anyMatch(p -> p.away(s.x(), s.z()) < APART * SCALE)) return plain(What.ONWARD, "Flying on to another place for the portal");
        return plain(What.PORTAL, "Making the first portal");
    }

    private Do arrived(Seen s, Work work) {
        if (s.airborne()) {
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        if (did(What.TUNNEL) && work == Work.DONE) saved.tight = saved.trapped = saved.digging = saved.perched = false;
        if ((did(What.STEP_OUT) || did(What.TUNNEL)) && work == Work.DONE) {
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        return judge(s, work, "in the nether");
    }

    /** Whether it goes up through the sea instead of back through the portal. */
    public void seas(boolean up) { seaUp = up; }
    private boolean seaUp;
    private int seaTries;

    /** Goes on until it is in the air, also after a disconnect in the water. Null when it isn't on its way up through the sea. */
    private Do sea(Seen s, Work work) {
        if (saved.under == null || s.nether() || s.airborne()) return null;
        Do up = new Do(What.SEA_UP, saved.under, 0, 0, "Going up through the sea");
        if (did(What.SEA_UP) && work == Work.BUSY) return last;
        if (did(What.SEA_UP) && failed(work)) {
            saved.noSea = true;
            saved.under = null;
            news = "It came out under the sea, and it can't get up from there: " + s.why() + ".";
            save.run();
            return null;
        }
        if (did(What.SEA_UP)) return finish("Through the nether. It flies the rest to the mark");
        if (did(What.ONWARD)) {
            // It may have fallen into the water again.
            if (!failed(work)) return null;
            return work != Work.NEVER && ++seaTries < TRIES ? up : null;
        }
        return up;
    }

    private Do out(Seen s, Work work) {
        if (did(What.DIG_UP)) {
            if (work == Work.BUSY) return last;
            if (failed(work)) {
                saved.noWayUp = true;
                save.run();
                news = "It came out in a cave, and it can't dig up from there: " + s.why() + ".";
            }
        }
        if (s.airborne() && air < UP) return plain(What.ONWARD, "Taking off");
        if (s.airborne() || did(What.STEP_OUT) && work == Work.DONE || did(What.DIG_UP) && work == Work.DONE) return finish("Through the nether. It flies the rest to the mark");
        return judge(s, work, "in the overworld");
    }

    /** In the overworld, when it couldn't take off: to a place with room, up, back through the portal, or out. It never just stands there. */
    private Do stuck(Seen s, Work work) {
        if (s.airborne() || s.nether()) {
            stuck = 0;
            return null;
        }
        if (stuck > 0 && (did(What.STEP_OUT) || did(What.DIG_UP) || did(What.BACK))) {
            if (work == Work.BUSY) return last;
            if (did(What.DIG_UP) && failed(work)) saved.noWayUp = true;
            if (did(What.BACK)) return stop("it couldn't take off, and it couldn't go back either: " + s.why());
            if (!failed(work)) return plain(What.ONWARD, "Taking off");
        } else {
            if (!did(What.ONWARD) || !failed(work)) return null;
            wrong = s.why();
            if (work == Work.NEVER) return grounded();
        }
        Verdict v = s.verdict();
        if ((!s.ready() || v == null || v.how() == How.UNKNOWN) && ++unknown <= UNKNOWN) return last;
        unknown = 0;
        Cell at = v == null ? null : v.out();
        if (stuck < 1 && at != null && v.how() == How.GOOD) {
            stuck = 1;
            return new Do(What.STEP_OUT, at, 0, 0, "Walking to where there is room to take off");
        }
        if (stuck < 2 && at != null && !v.sea() && !saved.noWayUp) {
            stuck = 2;
            return new Do(What.DIG_UP, at, 0, 0, "Digging up to where there is room to take off");
        }
        // Waiting for obsidian is better here than in the nether.
        if (at != null && saved.leg == Leg.OUT && saved.badExits + 1 < EXITS && another(s)) {
            stuck = 3;
            return new Do(What.BACK, at, 0, 0, "Going back, because it can't take off there");
        }
        return grounded();
    }
    private Do grounded() { return stop((saved.ends != null ? saved.ends.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + saved.ends.substring(1) + ", but " : "") + "it can't take off: " + wrong); }
    private int stuck;
    /** Ticks in the air. A fall in a cave, or the first ones after coming back, don't mean that it is up. */
    private int air;
    private static final int UP = 40;
    private String wrong;

    /** The other side of a portal, on the ground. */
    private Do judge(Seen s, Work work, String where) {
        if (did(What.BACK) && failed(work) && saved.leg == Leg.OUT && !saved.noWayUp && s.verdict() != null && s.verdict().how() == How.CAVE && !s.verdict().sea()) {
            saved.back = false;
            return new Do(What.DIG_UP, s.verdict().out(), 0, 0, "Digging up, because it can't go back");
        }
        // The same under the sea. What swam there may be gone by now.
        if (did(What.BACK) && failed(work) && saved.leg == Leg.OUT && saved.noSea && s.verdict() != null && s.verdict().how() == How.CAVE && s.verdict().sea() && s.verdict().out() != null && ++seaTries < TRIES) {
            saved.back = saved.noSea = false;
            saved.under = s.verdict().out();
            return new Do(What.SEA_UP, saved.under, 0, 0, "Going up through the sea, because it can't go back");
        }
        if (did(What.BACK)) {
            if (!failed(work)) return last;
            // The place is good, only narrow. So it goes on trying to fly out.
            if (s.nether() && s.verdict() != null && s.verdict().how() == How.GOOD) return anyway(s.verdict());
            // That was the other side of the portal, and it may have closed that itself. Where it stands it can still step in.
            Cell near = s.verdict() == null ? null : s.verdict().out();
            if (s.nether() && near != null && !near.equals(last.at)) return new Do(What.BACK, near, 0, 0, "Going back from this side, because " + s.verdict().why());
            if (start(s)) return away(s);
            // It went out while it was on the way in, and there is no room to take off. The block is dry, and the way in isn't.
            if (soon(s) && s.verdict().out() != null && ++flooding < TRIES) return new Do(What.BACK, s.verdict().out(), 0, 0, "Getting away from the lava at the portal " + where);
            return stop("the place " + where + " was bad and it couldn't go back: " + s.why());
        }
        if ((did(What.STEP_OUT) || did(What.OPEN) || did(What.TUNNEL)) && work == Work.BUSY) return last;
        if (did(What.RETURN)) return returned(s, work);
        if (s.nether() && saved.leg == Leg.IN && saved.digging) {
            Do on = inTunnel(s);
            if (on != null) return on;
        }
        // What it wanted to walk over isn't there any more, such as with lava that runs in. Another look, and at once: in a moment the way back may be gone, too.
        if (did(What.STEP_OUT) && failed(work)) {
            if (++refused > 2 * TRIES) return stop("it couldn't get out of the portal " + where);
            bad = COMPANY;
        }
        // A hit can push it up in the portal, and there is nothing beside it there.
        if (did(What.OPEN) && failed(work) && !soon(s) && opened >= TRIES && s.nether() && saved.beside != null && !s.inPortal() && !gone(s))
            return new Do(What.BACK, saved.beside, 0, 0, "Going back, because it is closed in beside the portal");
        if (did(What.OPEN) && failed(work) && !soon(s) && opened >= TRIES) return stop("the portal " + where + " is closed in, and it can't open it: " + s.why());
        Verdict v = s.verdict();
        if (!s.ready() || v == null || v.how() == How.UNKNOWN) {
            return ++unknown > UNKNOWN ? stop("the world " + where + " didn't load") : plain(What.WAIT, "Looking round " + where);
        }
        unknown = 0;
        if (v.how() == How.GOOD && refused >= TRIES) v = new Verdict(How.BAD, v.out(), "it couldn't get out of the portal", v.out());
        if (v.how() == How.GOOD) {
            bad = 0;
            Do other = s.nether() ? narrow(s, v) : null;
            return other != null ? other : new Do(What.STEP_OUT, v.out(), 0, 0, "Stepping out of the portal " + where);
        }
        if (seaUp && v.how() == How.CAVE && v.sea() && !s.nether() && !saved.noSea && v.out() != null && bad >= SURE - 1) {
            bad = 0;
            saved.under = v.out();
            save.run();
            return new Do(What.SEA_UP, v.out(), 0, 0, "Going up through the sea");
        }
        // The sea would come in.
        if (v.how() == How.CAVE && !v.sea() && !s.nether() && !saved.noWayUp && bad >= SURE - 1) {
            bad = 0;
            return new Do(What.DIG_UP, v.out(), 0, 0, "Digging up out of a cave");
        }
        if (v.soon() && start(s)) return away(s);
        // It got away from the portal and couldn't fly on there. Back is no single step then, and on may be nearer.
        if (s.nether() && saved.leg == Leg.IN && !s.inPortal() && gone(s)) {
            Do on = inTunnel(s);
            if (on != null) return on;
        }
        if (!v.soon() && (refused == 0 || s.inPortal()) && ++bad < (v.how() == How.COMPANY ? COMPANY : SURE)) return plain(What.WAIT, "Looking round " + where + ", " + v.why());
        bad = 0;
        if (v.out() == null && opened < (v.soon() ? 1 : TRIES)) {
            opened++; // what runs in there can close it again
            return plain(What.OPEN, "Making a way out of the portal " + where + ", because " + v.why());
        }
        // Logging out there means coming back in lava. The wings get it out when it comes, or whoever looks after it on the ground.
        if (v.out() == null && v.soon() && ++flooding < COMPANY) return plain(What.WAIT, "Lava is about to run in where it stands");
        if (v.out() == null) return start(s) ? away(s) : stop(v.why() + " " + where + ", and there is no way back into it");
        // Without blocks for one more portal there may be no way out of the nether any more. Only lava is worse.
        if (saved.leg == Leg.OUT && !v.soon() && !another(s)) return stop("it came out at a bad place and has too little to go back into the nether, where it would need another portal. Missing: " + missing(s) + ". It stands beside the portal in the overworld, " + where(v) + ". Put that in its bag and start it, or get it out of there yourself. If the portal has gone out, light it again");
        if (saved.leg == Leg.OUT && saved.badExits + 1 >= EXITS) {
            // The side it came in on is known to be good, so ending here is only the last thing.
            String bad = "it came out at a bad place " + EXITS + " times, now because " + v.why();
            if (saved.home) return stop(bad + ". That was near where it came in, too");
            if (begun(s.x() / SCALE, s.z() / SCALE)) {
                if (!enough.test(saved.entered.away(s.x() / SCALE, s.z() / SCALE))) return stop(bad + ". It doesn't have enough with it to go back to where it came in");
            } else if (saved.settled == OUTSIDE) return stop(bad + ". It has looked further out already");
            else if (!enough.test(OUT_FROM + LEFT_OVER)) return stop(bad + ". It doesn't have enough with it to look further out");
        }
        saved.sea = v.sea();
        // After another landing it stands somewhere else than beside the portal.
        return new Do(What.BACK, saved.trapped && saved.beside != null ? saved.beside : v.out(), 0, 0, "Going back, because " + v.why());
    }

    /** How narrow it is where it came out, or null as long as that isn't known. */
    public void hollow(Hollow.View now) {
        hollow = now;
        measures = true;
    }
    private Hollow.View hollow;
    private boolean measures;
    /** The flight out of there is over, one way or the other. */
    public void away() {
        saved.tight = saved.trapped = saved.digging = saved.perched = given = perch = false;
        perches = 0;
        saved.beside = null;
        save.run();
    }
    /** It never got near the first portal, so there is no use in trying that again. */
    public void noGate() { saved.gates = TRIES; }

    /** Where it is on its way through the nether. */
    public void flown(Cell here) {
        if (saved.leg != Leg.FLY || saved.home || saved.gate == null || saved.trail.size() >= TRAIL || !saved.trail.isEmpty() && saved.trail.getLast().distance(here) < TRAIL_STEP) return;
        saved.trail.add(here);
        save.run();
    }
    private static final int TRAIL = 14, TRAIL_STEP = 8;
    /** Where it flies to: on the way home to where it can follow its own way back. */
    private Spot target() { return !goesHome() || saved.trail.isEmpty() || saved.gate == null || saved.door == null || saved.gates >= TRIES ? goal() : new Spot(saved.trail.getLast().middleX(), saved.trail.getLast().middleZ()); }

    /** The flight says that it is too narrow to fly. @return whether there is something else that it hasn't tried yet */
    public boolean tooTight(boolean airborne) {
        if (given) return false;
        perch = airborne && perches < PERCHES;
        trapped();
        return true;
    }
    public void trapped() {
        if (saved.trapped) return;
        saved.trapped = true;
        save.run();
    }
    /** Whether it stays in the air because of what is on the floor, and how often it has tried to put a block there. Only when all of them failed it is on to the rest. */
    private boolean perch;
    private int perches;
    private static final int PERCHES = 3;
    private int looks;
    /** How many it has begun here. Each may end at something it couldn't see from where it was. */
    private int tunnels;
    private static final int TUNNELS = 3;
    /** Blocks from beside the portal that it finds back into it from by itself. */
    private static final int CLOSE_TO_IT = 6;
    /** Further it doesn't look for a way on foot. */
    private static final int WALKS = 60;
    /** Digging and going back didn't help, so only flying is left. */
    private boolean given;
    /** Ticks for the answer. Whoever measures waits for the land around by itself, so this is longer, and only for when none comes. */
    public static final int LOOKS = 600;
    /** Blocks from the portal that still are beside it. */
    private static final int AT_PORTAL = 4;

    /** What it does instead of just taking off, or null. */
    private Do narrow(Seen s, Verdict v) {
        if (hollow == null && measures && ++looks <= LOOKS) return plain(What.WAIT, "Looking for the way out in the nether");
        looks = 0;
        boolean stuck = saved.trapped;
        // It was measured before whatever made it fail there.
        Cell out = hollow != null && hollow.out() != null && refused == 0 ? hollow.out() : v.out();
        // Without it there is no way back. When it has landed somewhere else, this isn't beside the portal.
        if (saved.beside == null && (!stuck || s.inPortal() || saved.entered != null && saved.entered.away(s.x(), s.z()) < AT_PORTAL)) {
            saved.beside = out;
            if (saved.gate == null) saved.gate = out;
        }
        if (hollow == null) return null;
        Hollow.Do now = hollow.next(stuck);
        if (now == Hollow.Do.DIG && tunnels < TUNNELS) return dig();
        // After digging has failed, too.
        if (now != Hollow.Do.FLY && saved.beside != null && saved.hollows < Hollow.BACKS && s.obsidian() >= OBSIDIAN) {
            if (gone(s)) return turn();
            saved.hollows++;
            save.run();
            return new Do(What.BACK, saved.beside, 0, 0, "Going back, because the way out is too narrow to fly");
        }
        // Trying it a second time is all that is left then.
        saved.tight = hollow.narrow() && !stuck;
        saved.trapped = false;
        given = stuck;
        saved.door = out;
        save.run();
        // The other side of the portal may be a pocket.
        return new Do(What.STEP_OUT, out, 0, 0, "Stepping out of the portal in the nether");
    }

    private Do dig() {
        tunnels++;
        saved.digging = true;
        saved.door = hollow.way().way().getLast();
        save.run();
        return new Do(What.TUNNEL, hollow.way().start(), 0, 0, "Digging to where there is room to fly");
    }

    /** Whether it is too far from the portal to just step back into it. */
    private boolean gone(Seen s) { return saved.beside != null && Math.hypot(saved.beside.middleX() - s.x(), saved.beside.middleZ() - s.z()) > CLOSE_TO_IT; }
    private Do turn() {
        saved.digging = true; // also when the connection is lost on the way
        save.run();
        return new Do(What.RETURN, saved.beside, 0, 0, "Going back to the portal");
    }

    /**
     * In the middle of a tunnel, after it couldn't go on there or after a login. It looks again from where it is: on to a wide
     * place, or back to the portal. Null when that is right there, and then everything is as after arriving.
     */
    private Do inTunnel(Seen s) {
        if (!s.ready() && ++unknown <= UNKNOWN) return plain(What.WAIT, "Looking round in the tunnel");
        // Right beside the portal it is as after arriving, and that looks for monsters before it measures anything.
        if (saved.beside != null && !gone(s) && !saved.perched) {
            looks = unknown = 0;
            saved.digging = false;
            save.run();
            return null;
        }
        if (hollow == null && measures && ++looks <= LOOKS) return plain(What.WAIT, "Looking for the way on in the tunnel");
        looks = unknown = 0;
        var now = hollow == null ? Hollow.Do.BACK : hollow.next(saved.trapped);
        if (now == Hollow.Do.DIG && tunnels < TUNNELS) return dig();
        boolean flies = now == Hollow.Do.FLY && hollow.out() != null;
        if (saved.perched) {
            // No way on foot leads anywhere from there. The flight still knows the way it came.
            saved.perched = saved.digging = saved.trapped = false;
            given = true;
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        if (!flies && gone(s)) return turn();
        saved.digging = false;
        if (flies) {
            saved.tight = hollow.narrow();
            saved.door = hollow.out();
        }
        save.run();
        return flies ? new Do(What.STEP_OUT, hollow.out(), 0, 0, "Going to where it can take off") : null;
    }

    /** It is beside the portal again. */
    private Do returned(Seen s, Work work) {
        if (work == Work.BUSY) return last;
        saved.digging = false;
        save.run();
        if (work != Work.DONE && !start(s) && !given) {
            // The flight takes off where it can, and ends by itself where there is no room.
            saved.tight = saved.trapped = false;
            given = true;
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        if (work != Work.DONE) return start(s) ? away(s) : stop("it couldn't dig to where there is room to fly, and couldn't get back to the portal: " + s.why());
        if (saved.hollows < Hollow.BACKS && s.obsidian() >= OBSIDIAN) {
            saved.hollows++;
            save.run();
            return new Do(What.BACK, saved.beside, 0, 0, "Going back, because the way out is too narrow to fly");
        }
        saved.tight = saved.trapped = false;
        given = true;
        save.run();
        return new Do(What.STEP_OUT, saved.beside, 0, 0, "Trying to fly out, because there is no other way");
    }

    private Do anyway(Verdict v) {
        saved.tight = saved.trapped = false;
        given = true;
        save.run();
        return new Do(What.STEP_OUT, v.out(), 0, 0, "Stepping out of the portal in the nether");
    }

    /** While it flies out of a narrow place. Null when that goes on. */
    private Do trapped(Seen s, Work work) {
        if (!saved.trapped) return null;
        if (!s.airborne()) {
            if (did(What.PERCH)) saved.perched = saved.digging = true;
            leg(Leg.IN);
            return arrived(s, Work.BUSY);
        }
        if (did(What.PERCH)) {
            if (!failed(work)) return last;
            // It came in fast, or something pushed it. The next time it is slow already.
            perch = perches < PERCHES;
        }
        if (perch) {
            perches++;
            return new Do(What.PERCH, null, s.x(), s.z(), "It is too narrow to fly there, so it puts a block under itself" + (perches > 1 ? ", try " + perches : ""));
        }
        if (did(What.SETTLE)) {
            if (!failed(work)) return last;
        }
        if (did(What.SETTLE) || saved.beside == null) {
            saved.tight = saved.trapped = false;
            given = true;
            save.run();
            return null;
        }
        return new Do(What.SETTLE, saved.beside, s.x(), s.z(), "It is too narrow to fly there, so it lands again");
    }

    /** The obsidian and the other full blocks in the bag. */
    public void blocks(int obsidian, int others) {
        real = obsidian;
        this.others = others;
    }
    private int real = -1, others;
    /** Whether there is enough for a block in the air and a few more up to the tunnel. Without them it would only fly around there. */
    private boolean bridges() { return real < 0 || others + (real < OBSIDIAN / 2 ? real : 0) >= BRIDGES; }
    private static final int BRIDGES = 8;
    /** Not even for the frame. */
    private boolean none(Seen s) { return s.ready() && (real < 0 ? s.obsidian() : real) < OBSIDIAN / 2; }
    /** What is missing for one more whole portal, wherever that stands, or null. */
    private String missing(Seen s) { return real >= 0 ? missing(real, others) : s.obsidian() < OBSIDIAN / 2 ? OBSIDIAN / 2 - s.obsidian() + " obsidian" : null; }
    private boolean another(Seen s) { return missing(s) == null; }
    /** The same for a bag with so much in it. */
    public static String missing(int obsidian, int others) {
        int less = Math.max(0, OBSIDIAN / 2 - obsidian), blocks = ANOTHER - Math.max(obsidian, OBSIDIAN / 2) - others;
        if (less == 0 && blocks <= 0) return null;
        return (less > 0 ? less + " obsidian" : "") + (less > 0 && blocks > 0 ? " and " : "") + (blocks > 0 ? blocks + " other full blocks, or obsidian instead" : "");
    }
    /** How often it could go back in from a bad place, after the two portals of a trip. */
    public static int again(int obsidian, int others) {
        int n = 0;
        for (int i = 0; ; i++) {
            if (i >= 2) {
                if (missing(obsidian, others) != null) return n;
                n++;
            }
            int put = Math.min(others, USED);
            others -= put;
            obsidian -= OBSIDIAN / 2 + USED - put;
        }
    }
    /** Other blocks than the frame that one in the air mostly takes. */
    private static final int USED = 2;

    private static String where(Verdict v) {
        return v.sea() ? "in a cave under the sea" : v.how() == How.CAVE ? "in a cave" : v.how() == How.COMPANY ? "with monsters near (" + v.why() + ")" : "at a place where it can't take off (" + v.why() + ")";
    }

    /** Whether what it carries is enough for so many nether blocks and the way out there. */
    public void enough(DoublePredicate enough) { this.enough = enough; }
    private DoublePredicate enough = far -> true;

    /** Whether it is still close to where it came in. Only then it goes back there. */
    private boolean begun(double x, double z) { return saved.entered != null && saved.entered.away(x, z) < begun; }
    /** Another number only for tests. */
    int begun = BEGUN;

    /** That portal still stands, so this comes only when it can't build another one further on. */
    private void home(Seen s) {
        boolean often = saved.badExits >= EXITS;
        saved.home = true;
        saved.settled = 2;
        saved.instead = saved.entered;
        saved.goal = null;
        saved.failed = saved.badExits = 0;
        news = (often ? "It came out at a bad place " + EXITS + " times" : "It has too few blocks for another portal") + ", so it goes back to where it came in and flies the rest through the overworld.";
    }

    /** Whether it can take off there although the place isn't good. */
    private static boolean start(Seen s) { return s.nether() && s.verdict() != null && s.verdict().start() != null; }
    private static boolean soon(Seen s) { return s.verdict() != null && s.verdict().soon(); }
    private Do away(Seen s) {
        saved.back = false;
        // Too tight again, and everything else has failed before. Then the flight goes on all the same, until it knows no way.
        if (aways++ > 0) {
            saved.tight = saved.trapped = false;
            given = true;
        }
        return new Do(What.STEP_OUT, s.verdict().start(), 0, 0, "Flying out, because there is no way back");
    }

    private static final String NO_ROOM = "There is no room to take off";
    private boolean walks, walked;
    private int opened;
    private int flooding;

    private Do flying(Seen s, Work work) {
        if (s.airborne()) walked = false;
        if (saved.lacks && s.airborne() && s.ready()) {
            saved.lacks = false;
            if (!another(s)) return down(s, TURNS_NOT);
        }
        // Around something closed the flyer keeps finding land that it hasn't seen, further and further off.
        if (s.airborne()) {
            double left = target().away(s.x(), s.z());
            if (left < closest - STEP || !target().equals(toward)) {
                closest = left;
                toward = target();
                strayed = 0;
            } else if (++strayed > Math.min(LONGEST_WAY, SHORTEST_WAY + 4 * closest) && work != Work.NEVER) {
                strayed = 0;
                // From there it is a minute through the overworld, and more places here cost more than that.
                if (saved.settled == 0 && saved.nearest != null && saved.nearest.away(mark().x, mark().z) < CLOSE_BY) saved.failed = PLACES;
                last = new Do(What.FLY, null, 0, 0, "");
                work = Work.FAILED;
            }
        }
        // Only a detour, so it goes straight on from there.
        if (did(What.FLY) && saved.by != null && (work == Work.DONE || work == Work.FAILED)) {
            over();
            work = Work.BUSY;
        }
        if (did(What.STEP_OUT) && walks) {
            if (work == Work.BUSY) return last;
            walks = false;
            if (failed(work)) return stop("there is no room to take off in the nether, and it couldn't walk to where there is");
            work = Work.BUSY;
        }
        if (did(What.FLY) && work == Work.NEVER) {
            // The flyer can't walk. Once, so that it ends when that doesn't help.
            Cell room = s.airborne() || walked || s.verdict() == null || !NO_ROOM.equals(s.why()) ? null : s.verdict().how() == How.GOOD ? s.verdict().out() : s.verdict().start();
            if (room == null) return stop("the flight through the nether ended: " + s.why());
            walks = walked = true;
            return new Do(What.STEP_OUT, room, 0, 0, "Walking to where there is room to take off");
        }
        if (did(What.FLY) && work == Work.FAILED) {
            // Looking for a way takes minutes each time.
            saved.failed += PLACES / WAYS;
            if (saved.settled == OUTSIDE) saved.outside.add(goal());
            if (saved.failed >= PLACES) {
                // After a login the world is there anew, and it hangs in the air without speed. When that hasn't helped either, it lands.
                if (!settle(s)) return saved.settled == OUTSIDE && saved.flightOuts >= OUTS ? nowhere(s) : stop(NO_WAY_OUT);
            } else elsewhere(s);
        }
        Spot g = target();
        if (did(What.FLY) && work == Work.DONE || s.airborne() && g.away(s.x(), s.z()) < LOOK_FROM) {
            leg(Leg.LAST);
            return last(s, Work.BUSY);
        }
        Spot to = g.equals(goal()) ? over(s) : g;
        return new Do(What.FLY, null, to.x, to.z, "Flying through the nether");
    }

    private Do last(Seen s, Work work) {
        if (s.airborne()) {
            if (did(What.LAND) && work == Work.NEVER) return stop("it can't land in the nether: " + s.why());
            if (did(What.LAND) && work == Work.FAILED) {
                if (++saved.failed < PLACES) elsewhere(s);
                else if (!settle(s)) return nowhere(s);
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            // Blown or carried far off, or cut off on the way to another place.
            if (goal().away(s.x(), s.z()) > TOO_FAR) {
                // It counts, or it could go back and forth forever.
                if (++saved.failed >= PLACES && !settle(s)) return nowhere(s);
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            if (did(What.GATE)) {
                if (!failed(work)) return last;
                saved.gates++;
                save.run();
            }
            // It would only find out down there that it can't build. The first portal still burns.
            if (!saved.home && none(s)) {
                if (!begun(s.x(), s.z())) return down(s, TURNS_NOT);
                // And it would only sink there, and leave in the air over and over.
                if (saved.entered == null || !enough.test(saved.entered.away(s.x(), s.z()))) return down(s, "not enough with it to fly back to the first one");
                home(s);
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            // Each place costs rockets. Close to the first portal the last ones are for the way back to it. Further on it lands when it runs low.
            boolean close = begun(s.x(), s.z()), now = close && !saved.home && saved.failed > 0 && saved.entered != null && enough.test(saved.entered.away(s.x(), s.z()));
            if (reaches && close && !now && !saved.home && saved.failed > 0) {
                reaches = false;
                home(s);
                news = "Looking for a place for the second portal has cost so much that it goes back to the first one.";
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            reaches = now;
            if (goesHome() && saved.door != null && saved.gate != null && saved.gates < TRIES && bridges()) return new Do(What.GATE, saved.door, saved.door.middleX(), saved.door.middleZ(), "Going back into the portal it came in through, try " + (saved.gates + 1));
            return new Do(What.LAND, null, goal().x, goal().z, goesHome() ? "Landing at the portal it came in through, try " + (saved.failed + 1) : "Looking for a place for the second portal");
        }
        if (goesHome() && saved.gate != null && !did(What.PORTAL) && goal().away(s.x(), s.z()) < WALKS) {
            if (did(What.RETURN) && work == Work.BUSY) return last;
            boolean far = Math.hypot(saved.gate.middleX() - s.x(), saved.gate.middleZ() - s.z()) > CLOSE_TO_IT;
            if (far && !did(What.RETURN)) return s.ready() ? new Do(What.RETURN, saved.gate, 0, 0, "Walking to the portal it came in through") : plain(What.WAIT, "Waiting for the world");
            if (far && failed(work) && !another(s)) {
                if (++saved.gates >= 2 * TRIES) return stop("it can't get to the portal it came in through: " + s.why() + ". It has no blocks for another one. " + MORE);
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
        }
        // The second happens when the server went back in time.
        if (!did(What.PORTAL) && (goal().away(s.x(), s.z()) > TOO_FAR || spoiled(s.x(), s.z(), DRIFTS))) {
            // It counts, or it could come down on the same block forever.
            if (++saved.failed >= PLACES && !settle(s)) return nowhere(s);
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        if (did(What.PORTAL) && failed(work)) {
            // Tries that failed have cost too much. The first portal still burns.
            if (work == Work.NEVER && !saved.home && !another(s) && begun(s.x(), s.z()) && enough.test(saved.entered.away(s.x(), s.z()))) {
                home(s);
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            if (work == Work.NEVER) return stop(s.why() + ". " + MORE);
            spoil(s);
            if (++saved.failed < PLACES) elsewhere(s);
            else if (!settle(s)) return saved.settled == OUTSIDE ? nowhere(s) : stop("building the second portal failed too often, the last time because " + s.why());
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        return s.ready() || did(What.PORTAL) ? plain(What.PORTAL, "Making the second portal") : plain(What.WAIT, "Waiting for the world");
    }

    /** Whether what it carries was enough for the way back a moment ago. */
    private boolean reaches;

    /** Out of the portal it stands in. @return null once it is out */
    private Do leave(Seen s, Work work) {
        String where = s.nether() ? "in the nether" : "in the overworld";
        if (did(What.STEP_OUT)) {
            if (!failed(work)) return work == Work.BUSY ? last : null;
            if (++refused >= TRIES) return stop("it couldn't get out of the portal " + where);
        }
        Verdict v = s.verdict();
        if (!s.ready() || v == null || v.how() == How.UNKNOWN) return ++unknown > UNKNOWN ? stop("the world " + where + " didn't load") : plain(What.WAIT, "Looking round " + where);
        unknown = 0;
        if (v.how() == How.GOOD) return new Do(What.STEP_OUT, v.out(), 0, 0, "Leaving for another place");
        // It is the place it built at before, so this is somebody else's doing.
        return ++bad < COMPANY ? plain(What.WAIT, "Waiting in the portal, " + v.why()) : stop("it can't leave the portal " + where + ", because " + v.why());
    }

    // ---- places ----

    private Spot mark() { return new Spot(saved.x / SCALE, saved.z / SCALE); }
    /** Around where it looks for the way out. */
    private Spot around() { return saved.instead != null ? saved.instead : mark(); }
    /** Where it flies to in the nether. */
    public Spot goal() { return saved.goal != null ? saved.goal : around(); }

    private void nearest(Seen s) {
        Spot here = new Spot(s.x(), s.z());
        if (saved.entered == null) saved.entered = here;
        double left = mark().away(s.x(), s.z());
        if (saved.nearest != null && left > mark().away(saved.nearest.x, saved.nearest.z) - STEP) return;
        saved.nearest = here;
        save.run();
    }

    /**
     * It can't get to the mark, or not down there. Then the way out is where it was nearest, when that is clearly nearer than
     * where it came in, and otherwise further and further out. It only goes back out where it came in when that is close by. The
     * rest it flies through the overworld.
     * @return whether there is something left to try
     */
    private boolean settle(Seen s) {
        Spot in = saved.entered, near = saved.nearest;
        if (saved.settled == OUTSIDE) return further(s);
        // It has been down to look there, and the nearest place is the same one.
        boolean same = saved.leg == Leg.LAST && near.away(mark().x, mark().z) < NEARER;
        if (same && saved.settled == 0 && !begun(s.x(), s.z())) {
            if (outside(s)) return true;
            if (!enough.test(OUT_FROM + LEFT_OVER)) return false;
        }
        if (saved.settled == 0 && !tight.test(near.x, near.z) && near.away(mark().x, mark().z) < in.away(mark().x, mark().z) - NEARER) {
            saved.settled = 1;
            saved.instead = near;
            news = "It can't get to the mark in the nether, so it comes out where it was nearest and flies the rest through the overworld.";
        } else if (saved.settled < 2 && !begun(s.x(), s.z())) return outside(s);
        else if (saved.settled < 2) {
            saved.settled = 2;
            saved.instead = in;
            news = "It can't get to the mark in the nether, so it goes back out where it came in.";
        } else return false;
        saved.goal = null;
        saved.failed = 0;
        return true;
    }

    private boolean outside(Seen s) {
        saved.outside.clear();
        saved.outsideSince = saved.clock;
        if (!further(s)) return false;
        saved.settled = OUTSIDE;
        saved.badExits = 0;
        news = "There is no good place for the second portal near the mark, so it looks further out, up to " + String.format(java.util.Locale.ROOT, "%,d", OUT_TO * SCALE) + " blocks from there. It flies the rest through the overworld.";
        return true;
    }

    /**
     * The next place out there, further and further away: no further from the mark than needed, rather on land that the map knows,
     * and where it has not been yet. Nothing that its rockets and wings aren't enough for.
     */
    private boolean further(Seen s) {
        if (saved.outside.size() >= OUT_PLACES || tooLong()) return false;
        Spot best = null, in = saved.entered;
        double least = 0;
        for (int far = OUT_FROM + saved.outside.size() / OUT_EACH * OUT_FURTHER; far <= OUT_TO; far += OUT_STEP) for (int i = 0, n = far / 5; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            Spot p = new Spot(around().x + Math.sin(a) * far, around().z + Math.cos(a) * far);
            double way = p.away(s.x(), s.z()), cost = far + (above(p.x, p.z) == Coast.Is.LAND ? 0 : KNOWN_LAND) + way / 10;
            if (best != null && cost >= least || way < APART || in != null && in.away(p.x, p.z) < BEGUN || saved.outside.stream().anyMatch(o -> o.away(p.x, p.z) < OUT_APART)
                || spoiled(p.x, p.z) || sea(p.x, p.z) || road(p.x, p.z) || !enough.test(way + LEFT_OVER)) continue;
            best = p;
            least = cost;
        }
        if (best == null) return false;
        saved.outside.add(best);
        saved.goal = best;
        // Each of them gets one try, and there it takes the ground as well.
        saved.failed = PLACES - 1;
        save.run();
        return true;
    }
    /** Whether it looks further out, or soon will. Then it takes the map for all of that. */
    public boolean looksFar() { return saved.settled == OUTSIDE || deepIn() && (saved.failed >= PLACES / 3 || saved.badExits + 1 >= EXITS); }
    private boolean deepIn() { return saved.leg == Leg.FLY || saved.leg == Leg.LAST || saved.leg == Leg.OUT; }
    /** Overworld blocks around {@link #exit} in which those places are. */
    public static final int FAR = (OUT_TO + 10) * SCALE;
    private boolean tooLong() { return saved.clock - saved.outsideSince > OUT_LONGEST; }

    /** Nothing is left out there, or it has flown around for too long. */
    private Do spent(Seen s) {
        // What it is building may still become one.
        if (!s.nether() || did(What.PORTAL) && s.work() == Work.BUSY || !(spent || saved.settled == OUTSIDE && s.airborne() && did(What.FLY) && tooLong())) return null;
        if (!s.inPortal() || s.airborne()) return nowhere(s);
        // Whoever logs in there would go through.
        saved.leave = true;
        afresh();
        return leave(s, Work.BUSY);
    }
    private boolean spent;
    private static final String TURNS_NOT = "is too far from the first one to turn back";

    /** What to tell the owner, once, or null. */
    public String news() {
        String now = news;
        news = null;
        return now;
    }
    private String news;

    private void spoil(Seen s) { (s.nether() ? saved.spoiledNether : saved.spoiledHere).add(new Spot(s.x(), s.z())); }

    /** What it knows about highways. */
    public void roads(Roads r) { roads = r; }
    private Roads roads = Roads.NONE;
    /** Too near to a highway to land and build there. Not when that is where it is meant to go. */
    private boolean road(double x, double z) { return roads.near(x, z) && !roads.near(mark().x, mark().z) && !links(x, z); }

    /** Where to fly now on the way to the goal. */
    private Spot over(Seen s) {
        Spot g = goal();
        if (saved.byFor == null || saved.byFor.away(g.x, g.z) > OTHER_WAY) {
            saved.byFor = g;
            saved.by = roads.by(s.x(), s.z(), g.x, g.z);
            save.run();
        } else if (saved.by != null && s.airborne() && saved.by.away(s.x(), s.z()) < PASSED) over();
        return saved.by != null ? saved.by : g;
    }
    private void over() {
        saved.by = null;
        save.run();
    }
    private static final int PASSED = 64;

    private Coast.Is above(double x, double z) { return coast.at(x * SCALE, z * SCALE); }
    private boolean sea(double x, double z) { return above(x, z) == Coast.Is.SEA && !links(x, z); }

    /** Whether it wants to the very portal it came in through. */
    public boolean goesHome() { return saved.home && saved.goal == null; }

    /** On the way home: whether a portal there leads to the one it came from. That may hang in the air over the sea. */
    public boolean links(double x, double z) { return saved.home && saved.entered != null && saved.entered.away(x, z) < LINKS; }
    /** The server looks 128 blocks around for a portal in the overworld. */
    private static final int LINKS = 14;

    /** Whether it built too near to there in the nether, and it was bad. */
    boolean spoiled(double x, double z) { return spoiled(x, z, 0); }
    /** How far from the place it chose it may come to stand. */
    private static final int DRIFTS = 7;
    /** From an exit that was bad, also when the map knows land nearer: more than 300 blocks out there. */
    private static final int WRONG = 40;
    private boolean spoiled(double x, double z, int drift) {
        int apart = above(x, z) == Coast.Is.LAND ? CLOSE : APART;
        return tight.test(x, z) && !links(x, z) || !links(x, z) && saved.wrong.stream().anyMatch(p -> p.away(x, z) < WRONG - drift) || !(goesHome() && links(x, z)) && saved.spoiledNether.stream().anyMatch(p -> p.away(x, z) < apart - drift) || apart != CLOSE && !links(x, z) && saved.seas.stream().anyMatch(p -> p.away(x, z) < SEA - drift);
    }

    /** Whether it was too narrow to fly there. */
    public void tight(BiPredicate<Double, Double> tight) { this.tight = tight; }
    private BiPredicate<Double, Double> tight = (x, z) -> false;

    /** Whether to build there in the nether. Under the sea only when nothing else worked. */
    public boolean fits(double x, double z) { return !spoiled(x, z) && (!goesHome() || links(x, z)) && (saved.failed >= PLACES / 2 && saved.settled != OUTSIDE || !sea(x, z) && (!road(x, z) || road(goal().x, goal().z))); }

    /** Overworld blocks from the mark after which it tells, because someone may wonder. */
    private static final int TELLS = 1500;
    private boolean told;
    private void far() {
        double off = mark().away(goal().x, goal().z) * SCALE;
        if (off <= TELLS || told || saved.settled > 0) return;
        told = true;
        news = "There is no good place for the second portal near the mark, so it comes out about " + Math.round(off / 100) * 100 + " blocks from it and flies the rest.";
    }

    /** There is a place for the portal, further from the goal than it would land, and none that is nearer. */
    public void instead(double x, double z) {
        saved.goal = new Spot(x, z);
        far();
        leg(Leg.FLY);
    }

    /** It was around here for too long, so the next place is out of sight of whatever shoots here. */
    public void farOff() { leap = FAR_OFF; }
    /** It begins to look around before it is there. */
    private static final int FAR_OFF = 130 + LOOK_FROM;
    /** How far from here the next place is at least, when more than usual. */
    private int leap;

    /** Another place around there, away from here and from all bad ones: known land if there is any, or in rings that get wider. */
    private void elsewhere(Seen s) {
        // Then only the portal that burns already leads out, so it tries that again.
        if (saved.home && !another(s)) {
            saved.goal = null;
            return;
        }
        if (saved.settled == OUTSIDE) {
            spent = !further(s);
            return;
        }
        next(s);
        far();
    }

    private void next(Seen s) {
        int close = Math.max(CLOSE, leap), away = Math.max(APART, leap);
        leap = 0;
        var land = new ArrayList<Spot>();
        int wide = saved.seas.isEmpty() ? 1 : 3;
        for (int far = 0; far <= COAST * wide; far += BETWEEN) for (int i = 0, n = Math.max(1, far / 2); i < n; i++) {
            Spot p = new Spot(around().x + Math.sin(2 * Math.PI * i / n) * far, around().z + Math.cos(2 * Math.PI * i / n) * far);
            if (above(p.x, p.z) == Coast.Is.LAND && !spoiled(p.x, p.z) && !road(p.x, p.z) && p.away(s.x(), s.z()) >= close && land.stream().noneMatch(o -> o.away(p.x, p.z) < CLOSE)) land.add(p);
        }
        // The nearest first, and another one after each that didn't work.
        if (!land.isEmpty()) {
            saved.goal = land.get(saved.failed % land.size());
            return;
        }
        // Where it wants to is on land more often than not, so the other side of it is further from the sea.
        Spot dry = null;
        double most = 0;
        for (int i = 0; !saved.seas.isEmpty() && i < 24 * wide; i++) {
            double far = 1.5 * APART * (1 + i / 8), a = Math.PI / 4 * i;
            Spot p = new Spot(around().x + Math.sin(a) * far, around().z + Math.cos(a) * far);
            if (p.away(s.x(), s.z()) < away || spoiled(p.x, p.z) || sea(p.x, p.z) || road(p.x, p.z)) continue;
            double from = saved.seas.stream().mapToDouble(o -> o.away(p.x, p.z)).min().orElse(0) - far;
            if (dry == null || from > most + 1) {
                dry = p;
                most = from;
            }
        }
        if (dry != null) {
            saved.goal = dry;
            return;
        }
        for (int i = 0; ; i++) {
            double far = 1.5 * APART * (1 + i / 8), a = Math.PI / 4 * i + saved.failed;
            Spot p = new Spot(around().x + Math.sin(a) * far, around().z + Math.cos(a) * far);
            if (p.away(s.x(), s.z()) < away || spoiled(p.x, p.z) || i < 24 * wide && (sea(p.x, p.z) || road(p.x, p.z))) continue;
            saved.goal = p;
            return;
        }
    }

    // ---- small things ----

    private boolean did(What what) { return last != null && last.what == what; }
    private static boolean failed(Work w) { return w == Work.FAILED || w == Work.NEVER; }

    private void leg(Leg leg) {
        saved.leg = leg;
        last = null;
        bad = unknown = 0;
        save.run();
    }

    /** It stops in the air with everything it needs, so another try later costs nothing. Somebody who joins there falls. */
    public static final String NO_WAY_OUT = "there is no way out of there in the nether";

    private static Do plain(What what, String text) { return new Do(what, null, 0, 0, text); }
    private static Do finish(String text) { return plain(What.FINISH, text); }
    private static Do stop(String why) { return plain(What.STOP, why); }
}
