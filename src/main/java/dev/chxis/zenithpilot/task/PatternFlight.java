package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Job;
import dev.chxis.zenithpilot.core.WorldMap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleSupplier;

/**
 * Flies {@link Legs}. A leg is finished by how far along it the account is, never by hitting a point, so overshooting a
 * corner can't cause circling.
 */
final class PatternFlight extends Flight {
    /** Seconds. */
    private static final int HARDLY_BEGUN = 60;
    /** Blocks to where a box begins, up to which that can still change. */
    private static final int BEGINS = 2000;
    /** Blocks past the end of a lane that it flies on when nobody looks at the map. */
    private static final int WAIT = 600;

    private Legs legs;
    /** Blocks per second, for the time left. */
    private final DoubleSupplier pace;
    /** Exact place on the pattern when it was last flown, and where to go on. */
    private Vec2 spot;
    /** On the way to the start for the first time. */
    private boolean arriving;
    /** Flying to the line, a little before the spot. */
    private boolean joining;
    /** On the line, with the spot still ahead. */
    private boolean catchingUp;
    private boolean done;
    /** Blocks after the current leg, worked out once a leg. */
    private double after;
    private long lanes;
    /** More about that leg, which also takes a while to work out. */
    private double flown;
    private double[] further;
    private long afterLeg = -1;
    /** What to leave out on this leg, and all that comes after it. Null until someone looked at the map, and then it flies on as always. */
    private Skip.Plan plan;
    private Skip.Route route;
    /** Flying straight to the next piece of a spiral or to the next part of a box. */
    private boolean over;
    /** Where the box or this part of it begins isn't known for sure yet. */
    private boolean fresh;

    PatternFlight(Legs legs, Vec2 spot, boolean arriving, DoubleSupplier pace) {
        this.legs = legs;
        this.spot = spot;
        this.arriving = joining = arriving;
        this.pace = pace;
    }

    @Override float steer(Vec2 pos) {
        if (done) return Float.NaN;
        if ((last == null || pos.distance(last) > JUMP) && pos.distance(spot) > JUMP) joining = true;
        if (joining) {
            Vec2 target = joinAt();
            if (pos.distance(target) > near()) return towards(pos, target);
            joining = fresh = false;
            catchingUp = true;
        }
        double progress = legs.progress(pos);
        if (catchingUp && progress >= legs.progress(spot)) catchingUp = over = false;
        if (!catchingUp) {
            spot = pos;
            if (arriving) event(Kind.ARRIVED, legs.start(), 0);
            arriving = false;
        }
        if (!catchingUp && plan != null && plan.jumps() && progress >= plan.end()) {
            double flown = plan.end() + legs.point(plan.end()).distance(place(plan));
            spot = place(plan);
            legs.jump(plan.next(), flown);
            joining = over = true;
            plan = null;
            return towards(pos, joinAt());
        }
        if (progress >= legs.length() - Math.min(radius(), legs.length() / 2) + (looks() ? WAIT : 0)) {
            catchingUp = false;
            if (!next()) {
                // The next look at the map says where exactly it begins.
                Legs part = legs.part(legs.end());
                if (part != null) {
                    legs = part;
                    spot = legs.start();
                    joining = over = fresh = true;
                    route = null;
                    return towards(pos, joinAt());
                }
                done = true;
                event(Kind.BOX_DONE, pos, 0);
                return Float.NaN;
            }
            spot = pos;
            progress = legs.progress(pos);
            if (legs.skips()) workOut();
        }
        return towards(pos, legs.point(progress + Math.max(40, radius() + drift())));
    }

    /** The end of this lane comes with the next look at the map, which is due every second. */
    private boolean looks() { return plan == null && legs.skips() && !legs.plain() && legs.shape() != Legs.Shape.SPIRAL && !legs.turning(); }

    private boolean next() {
        Skip.Plan now = plan;
        plan = null;
        if (now == null || legs.shape() == Legs.Shape.SPIRAL) return legs.next();
        if (now.next() < 0) return false;
        legs.over(now.next(), now.turned());
        return true;
    }

    /** Where a jump ends. */
    private Vec2 place(Skip.Plan jump) {
        Legs l = legs.copy();
        l.jump(jump.next(), 0);
        return l.point(jump.entry());
    }

    /**
     * Looks at the map again, for a pattern that leaves out what is searched. Only this leg is planned with it. Takes a while, so
     * never on the bot's thread.
     * @param all also everything after this leg
     * @return squares of the map that couldn't be read yet
     */
    int look(WorldMap.Seen land, boolean all) {
        Legs l;
        double progress;
        boolean begins;
        synchronized (this) {
            if (!legs.skips() || done) return 0;
            l = legs.copy();
            progress = legs.progress(spot);
            all |= route == null || route.leg() != l.leg();
            // Close to where a box begins that stays as it is.
            begins = fresh && joining && all && l.shape() == Legs.Shape.BOX && (!arriving || last == null || last.distance(spot) > BEGINS);
        }
        Skip skip = new Skip(land);
        if (begins) {
            Legs first = arriving ? skip.start(l.all(), l.origin(), l.gap()) : skip.begun(l);
            if (first == null) return finish();
            l = first;
            progress = 0;
        }
        Skip.Route next = all ? skip.route(l, progress) : null;
        Skip.Plan now = all ? next.plan() : skip.plan(l, progress);
        synchronized (this) {
            if (!legs.skips() || done || legs.gap() != l.gap()) return 0;
            if (begins) {
                // It's there already, and this leg comes with the next look.
                if (!joining) return 0;
                legs = l;
                spot = l.start();
                fresh = skip.unread() > 0;
            }
            if (legs.leg() != l.leg() || !legs.start().equals(l.start())) return 0;
            plan = now;
            if (next != null) route = next;
            if (now != null && !now.jumps() && legs.shape() != Legs.Shape.SPIRAL) legs.trim(legs.direction() * Math.max(legs.direction() * now.end(), legs.direction() * legs.along(legs.progress(spot) + radius())));
            afterLeg = -1;
            workOut();
            return skip.unread();
        }
    }

    /** Where a box begins was worked out before all of the map was read, so that is done again on the way there. */
    synchronized void reading() { fresh = arriving; }

    /** Nothing of the box is left. */
    private synchronized int finish() {
        if (!done) event(Kind.BOX_DONE, last == null ? spot : last, 0);
        done = true;
        return 0;
    }

    synchronized boolean skips() { return legs.skips(); }

    /** From here on. What it left out already stays left out. */
    synchronized void skip(boolean on) {
        legs.skip(on, legs.flownAbout(legs.progress(spot)));
        plan = null;
        route = null;
        afterLeg = -1;
    }

    /** The share of the way that is left out, and how many lanes or sides that was worked out for. Null before someone looked. */
    synchronized Skip.Route route() { return route; }

    /** Wider than a full turn, so it can't be orbited. */
    private double near() { return Math.max(50, 2 * radius() + drift()); }
    /** Before the spot, so we are lined up again when passing it. */
    private Vec2 joinAt() { return legs.point(legs.progress(spot) - 2 * near()); }

    /** Not a box that is done, and nothing that has hardly begun. */
    synchronized boolean isWorthKeeping() { return !arriving && !done && legs.flownAbout(legs.progress(spot)) >= HARDLY_BEGUN * Math.max(1, pace.getAsDouble()); }

    /** The box is done, and flying goes on beside it. */
    synchronized void goOn() {
        Legs beside = legs.beside(legs.end());
        if (beside == null) legs.passBox();
        else {
            legs = beside;
            spot = legs.start();
            joining = over = true;
        }
        plan = null;
        route = null;
        done = false;
    }

    synchronized void setGap(int chunks) {
        legs.setGap(chunks, legs.progress(spot));
        plan = null;
        route = null;
        afterLeg = -1;
    }

    private void workOut() {
        if (afterLeg == legs.leg()) return;
        if (legs.skips()) {
            flown = legs.flown();
            boolean fits = route != null && route.leg() == legs.leg();
            // Until it has looked at a new leg, what came after the one before it is close enough.
            if (fits) legs.rest(legs.shape() == Legs.Shape.BOX ? route.after() : 0, route.lanes());
            else if (afterLeg >= 0 && legs.rest() >= 0) legs.rest(Math.max(0, legs.rest() - legs.length()), Math.max(0, legs.more() - (legs.turning() ? 0 : 1)));
            after = legs.shape() != Legs.Shape.BOX ? Double.POSITIVE_INFINITY : legs.rest() < 0 ? legs.after() : legs.rest();
            lanes = legs.lane() + legs.more();
            further = fits ? route.goal() : new double[]{Double.NaN, Double.NaN};
            afterLeg = legs.leg();
            return;
        }
        after = legs.after();
        lanes = legs.lanes();
        flown = legs.flown();
        further = legs.shape() == Legs.Shape.SPIRAL ? legs.further() : new double[]{Double.NaN, Double.NaN};
        afterLeg = legs.leg();
    }

    private Job.Times times(double progress) {
        workOut();
        boolean spiral = legs.shape() == Legs.Shape.SPIRAL, on = !joining && !catchingUp && last != null;
        double speed = Math.max(1, pace.getAsDouble()), no = Double.NaN;
        if (legs.skips()) {
            boolean fits = route != null && route.leg() == legs.leg();
            double left = plan != null && plan.jumps() ? Math.max(0, plan.end() - Math.max(0, progress)) : legs.left(progress);
            double[] round = fits ? route.round() : new double[]{no, no};
            return new Job.Times(on ? left / speed : no, legs.turning(), spiral ? no : legs.laneAndTurn() / speed, fits && spiral && route.saved() < 0.001 ? legs.round() / speed : no, on ? (left + round[0]) / speed : no, round[1] / speed,
                    further[0], on ? (left + further[1]) / speed : no, arriving ? 0 : flown + legs.length() - legs.left(progress), arriving ? 0 : legs.chunks(progress), speed * 3600 * legs.gap() / 16);
        }
        return new Job.Times(on ? legs.left(progress) / speed : no, legs.turning(), spiral ? no : legs.laneAndTurn() / speed, spiral ? legs.round() / speed : no,
                spiral && on ? legs.roundLeft(progress) / speed : no, spiral ? legs.nextRound() / speed : no, further[0], on ? (legs.left(progress) + further[1]) / speed : no,
                arriving ? 0 : flown + legs.length() - legs.left(progress), arriving ? 0 : legs.chunks(progress), speed * 3600 * legs.gap() / 16);
    }

    /** Seconds to the end of the box, or infinite. */
    synchronized double secondsLeft() {
        workOut();
        double way = joining && last != null ? last.distance(spot) : 0;
        return (way + Math.max(0, legs.length() - Math.max(0, legs.progress(spot))) + after) / Math.max(1, pace.getAsDouble());
    }

    @Override synchronized Job job() {
        double progress = legs.progress(spot);
        boolean box = legs.shape() == Legs.Shape.BOX;
        double[] outline = box ? legs.outline() : null;
        Job.Box size = null;
        if (box) {
            double seconds = secondsLeft();
            size = new Job.Box(Math.abs(outline[4] - outline[0]), Math.abs(outline[5] - outline[1]), lanes, share(progress), seconds);
        }
        Vec2 from = legs.origin();
        var lines = new Job.Lines(legs.gap(), legs.lane(), legs.lanesDone(), legs.laneLength(), legs.shape() == Legs.Shape.SPIRAL ? legs.across() * 16.0 : 0, from.x(), from.z(), legs.besideBox(), times(progress), size, legs.skips(), over);
        return new Job(switch (legs.shape()) { case SPIRAL -> Job.Kind.SPIRAL; case LANES -> Job.Kind.LANES; case BOX -> Job.Kind.BOX; },
                arriving, joining && !arriving ? new double[]{spot.x(), spot.z()} : null, lines, null,
                new Job.Shape(outline, arriving ? List.of() : legs.searched(progress), List.of(), new double[0]));
    }

    /** How much of it is done. When land is left out, that is how much of the way, and NaN before someone looked. */
    private double share(double progress) {
        if (!legs.skips()) return legs.share(progress);
        if (legs.rest() < 0) return Double.NaN;
        workOut();
        double now = arriving ? 0 : legs.flownAbout(progress);
        return now == 0 ? 0 : Math.clamp(now / (now + legs.left(progress) + after), 0, 1);
    }

    @Override synchronized Vec2 goal() { return arriving ? legs.start() : null; }

    @Override synchronized double left(Vec2 from) {
        if (legs.shape() != Legs.Shape.BOX) return arriving ? from.distance(legs.start()) : Double.NaN;
        return secondsLeft() * Math.max(1, pace.getAsDouble()) + (joining && last == null ? from.distance(spot) : 0);
    }

    @Override public synchronized String describe() {
        String lane = String.format(Locale.ROOT, "lane %,d, gap %d", legs.lane(), legs.gap());
        double share = legs.shape() == Legs.Shape.BOX ? share(legs.progress(spot)) : 0;
        String text = switch (legs.shape()) {
            case SPIRAL -> String.format(Locale.ROOT, "Spiral, %s, about %,d chunks across", lane, legs.across());
            case LANES -> "Lanes, " + lane;
            // Rounded down, so it doesn't say 100 before the end.
            case BOX -> Double.isNaN(share) ? "Box, " + lane : String.format(Locale.ROOT, "Box %.1f%%, %s, about %s left", Math.floor(share * 1000) / 10, lane, Times.text(secondsLeft()));
        } + (legs.skips() ? ", without searched land" : "");
        return arriving ? "Flying to " + text(legs.start()) + ", then: " + text : joining ? (over ? "Flying to the next piece at " : "Flying back to ") + text(spot) + ", then: " + text : text;
    }

    @Override synchronized List<Vec2> ahead(int points) {
        List<Vec2> l = new ArrayList<>();
        l.add(last != null ? last : spot);
        if (joining) l.add(joinAt());
        Legs copy = legs.copy();
        if (legs.skips() && route != null && route.leg() == legs.leg()) {
            l.add(plan != null && plan.jumps() ? legs.point(plan.end()) : legs.end());
            l.addAll(route.corners().subList(1, route.corners().size()));
            return l.subList(0, Math.min(points, l.size()));
        }
        do l.add(copy.end()); while (l.size() < points && copy.next());
        return l;
    }

    @Override synchronized void store(SavedTask to) {
        to.legs = legs.copy();
        to.spot = spot;
        to.arriving = arriving;
        to.done = done;
    }

    /** The saved box was finished when the program stopped. */
    boolean isDone() { return done; }
}
