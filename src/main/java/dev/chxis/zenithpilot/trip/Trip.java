package dev.chxis.zenithpilot.trip;

import dev.chxis.zenithpilot.ground.Arrival;
import dev.chxis.zenithpilot.ground.Arrival.How;
import dev.chxis.zenithpilot.ground.Arrival.Verdict;
import dev.chxis.zenithpilot.ground.Cell;

import java.util.ArrayList;
import java.util.List;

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
        /** Through the nether to x and z, also from the ground. */
        FLY,
        /** Looks for a building place in the nether around x and z, and lands there. */
        LAND,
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
     */
    public record Seen(boolean nether, boolean ready, boolean airborne, double x, double z, Work work, String why, Verdict verdict, int obsidian, boolean inPortal) { }

    public record Spot(double x, double z) {
        double away(double ox, double oz) { return Math.hypot(ox - x, oz - z); }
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
        /** Where it goes in the nether, when that isn't right at the mark. */
        public Spot goal;
        /** Where it shouldn't build again, for each side in its own blocks. */
        public List<Spot> spoiledHere = new ArrayList<>(), spoiledNether = new ArrayList<>();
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
    private static final int NEAR = 40;
    private static final int TRIES = 3, EXITS = 2;
    /** For one portal in and one out. */
    private static final int OBSIDIAN = 20;
    private static final int SURE = 40, COMPANY = 200, UNKNOWN = 1200;

    private final Saved saved;
    private final Runnable save;
    private Do last;
    private int bad, unknown;

    public Trip(Saved saved, Runnable save) {
        this.saved = saved;
        this.save = save;
    }

    public Saved saved() { return saved; }
    /** Someone starts it again after it stopped. They know why it did, so it gets every try again. */
    public void again() {
        if (saved.stopped == null) return;
        saved.stopped = null;
        saved.failed = saved.badArrivals = saved.badExits = 0;
        save.run();
    }

    /** Someone stops it where it can't just end. */
    public void halt(String why) {
        saved.stopped = why;
        saved.stands = false;
        save.run();
    }

    /** Another connection, or the other side of a portal. */
    public void forget() {
        last = null;
        bad = unknown = 0;
    }

    /** Once per tick. The same answer as before means going on with it. */
    public Do tick(Seen s) {
        if (saved.stopped != null) return new Do(What.STOP, null, 0, 0, saved.stopped);
        if (cross(s.nether())) {
            forget();
            save.run();
        }
        Work work = last == null ? Work.BUSY : s.work();
        if (s.airborne()) saved.leave = false;
        Do next = saved.leave ? leave(s, work) : null;
        if (next == null) {
            if (did(What.STEP_OUT) && work == Work.DONE && saved.leave) {
                saved.leave = false;
                forget();
                work = Work.BUSY;
            }
            if (s.nether() && spoiled(goal().x, goal().z)) elsewhere(s);
            next = next(s, work);
            // Nothing takes off inside a portal, and it would be carried away while it tries.
            if (s.inPortal() && !s.airborne() && (next.what == What.ONWARD || next.what == What.FLY || next.what == What.FINISH)) {
                saved.leave = true;
                forget();
                next = leave(s, Work.BUSY);
            }
        }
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

    /** Where it is overrules what it was doing, also when the server went back in time. */
    private boolean cross(boolean nether) {
        Leg now = saved.leg;
        switch (now) {
            case GOING -> { if (nether) saved.leg = Leg.IN; }
            case IN, FLY -> {
                if (nether) return false;
                saved.leg = Leg.GOING;
                saved.goal = null;
            }
            case LAST -> { if (!nether) saved.leg = Leg.OUT; }
            case OUT -> {
                if (!nether) return false;
                saved.leg = Leg.LAST;
            }
        }
        if (saved.leg == now) return false;
        saved.leave = false;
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
            if (s.nether()) elsewhere(s);
            save.run();
        }
        return switch (saved.leg) {
            case GOING -> going(s, work);
            case IN -> arrived(s, work);
            case FLY -> flying(s, work);
            case LAST -> last(s, work);
            case OUT -> out(s, work);
        };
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
        if (did(What.STEP_OUT) && work == Work.DONE) {
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        return judge(s, work, "in the nether");
    }

    private Do out(Seen s, Work work) {
        if (s.airborne() || did(What.STEP_OUT) && work == Work.DONE) return finish("Through the nether. It flies the rest to the mark");
        return judge(s, work, "in the overworld");
    }

    /** The other side of a portal, on the ground. */
    private Do judge(Seen s, Work work, String where) {
        if (did(What.BACK)) return failed(work) ? stop("the place " + where + " was bad and it couldn't go back: " + s.why()) : last;
        if (did(What.STEP_OUT) && work == Work.BUSY) return last;
        if (did(What.STEP_OUT) && failed(work)) return stop("it couldn't get out of the portal " + where);
        Verdict v = s.verdict();
        if (!s.ready() || v == null || v.how() == How.UNKNOWN) {
            return ++unknown > UNKNOWN ? stop("the world " + where + " didn't load") : plain(What.WAIT, "Looking round " + where);
        }
        unknown = 0;
        if (v.how() == How.GOOD) {
            bad = 0;
            return new Do(What.STEP_OUT, v.out(), 0, 0, "Stepping out of the portal " + where);
        }
        if (++bad < (v.how() == How.COMPANY ? COMPANY : SURE)) return plain(What.WAIT, "Looking round " + where + ", " + v.why());
        bad = 0;
        if (saved.leg == Leg.OUT && saved.badExits + 1 >= EXITS) return stop("it came out at a bad place " + EXITS + " times, now because " + v.why());
        if (v.out() == null) return stop(v.why() + " " + where + ", and there is no way back into it");
        return new Do(What.BACK, v.out(), 0, 0, "Going back, because " + v.why());
    }

    private Do flying(Seen s, Work work) {
        if (did(What.FLY) && failed(work)) return stop("the flight through the nether ended: " + s.why());
        Spot g = goal();
        if (did(What.FLY) && work == Work.DONE || s.airborne() && g.away(s.x(), s.z()) < NEAR) {
            leg(Leg.LAST);
            return last(s, Work.BUSY);
        }
        return new Do(What.FLY, null, g.x, g.z, "Flying through the nether");
    }

    private Do last(Seen s, Work work) {
        if (s.airborne()) {
            if (did(What.LAND) && work == Work.NEVER) return stop("it can't land in the nether: " + s.why());
            if (did(What.LAND) && work == Work.FAILED) {
                if (++saved.failed >= 2 * TRIES) return stop("there is no place to land near the mark in the nether");
                elsewhere(s);
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            // Blown or carried far off, or cut off on the way to another place.
            if (goal().away(s.x(), s.z()) > 4 * NEAR) {
                leg(Leg.FLY);
                return flying(s, Work.BUSY);
            }
            return new Do(What.LAND, null, goal().x, goal().z, "Looking for a place for the second portal");
        }
        // The second happens when the server went back in time.
        if (!did(What.PORTAL) && (goal().away(s.x(), s.z()) > 4 * NEAR || spoiled(s.x(), s.z()))) {
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        if (did(What.PORTAL) && failed(work)) {
            if (work == Work.NEVER) return stop("the second portal can't be built. " + s.why());
            if (++saved.failed >= 2 * TRIES) return stop("building the second portal failed too often, the last time because " + s.why());
            spoil(s);
            elsewhere(s);
            leg(Leg.FLY);
            return flying(s, Work.BUSY);
        }
        return s.ready() || did(What.PORTAL) ? plain(What.PORTAL, "Making the second portal") : plain(What.WAIT, "Waiting for the world");
    }

    /** Out of the portal it stands in. @return null once it is out */
    private Do leave(Seen s, Work work) {
        String where = s.nether() ? "in the nether" : "in the overworld";
        if (did(What.STEP_OUT)) {
            if (failed(work)) return stop("it couldn't get out of the portal " + where);
            return work == Work.BUSY ? last : null;
        }
        Verdict v = s.verdict();
        if (!s.ready() || v == null || v.how() == How.UNKNOWN) return ++unknown > UNKNOWN ? stop("the world " + where + " didn't load") : plain(What.WAIT, "Looking round " + where);
        unknown = 0;
        if (v.how() == How.GOOD) return new Do(What.STEP_OUT, v.out(), 0, 0, "Leaving for another place");
        // It is the place it built at before, so this is somebody else's doing.
        return ++bad < COMPANY ? plain(What.WAIT, "Waiting in the portal, " + v.why()) : stop("it can't leave the portal " + where + ", because " + v.why());
    }

    // ---- places ----

    private Spot goal() { return saved.goal != null ? saved.goal : new Spot(saved.x / SCALE, saved.z / SCALE); }

    private void spoil(Seen s) { (s.nether() ? saved.spoiledNether : saved.spoiledHere).add(new Spot(s.x(), s.z())); }

    /** Whether it shouldn't build there in the nether. */
    public boolean spoiled(double x, double z) { return saved.spoiledNether.stream().anyMatch(p -> p.away(x, z) < APART); }

    /** Another place around the mark, away from here and from all bad ones, in rings that get wider. */
    private void elsewhere(Seen s) {
        for (int i = 0; ; i++) {
            double far = 1.5 * APART * (1 + i / 8), a = Math.PI / 4 * i + saved.failed;
            Spot p = new Spot(saved.x / SCALE + Math.sin(a) * far, saved.z / SCALE + Math.cos(a) * far);
            if (p.away(s.x(), s.z()) < APART || spoiled(p.x, p.z)) continue;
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

    private static Do plain(What what, String text) { return new Do(what, null, 0, 0, text); }
    private static Do finish(String text) { return plain(What.FINISH, text); }
    private static Do stop(String why) { return plain(What.STOP, why); }
}
