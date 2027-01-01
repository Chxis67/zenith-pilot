package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Job;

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

    private final Legs legs;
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
            joining = false;
            catchingUp = true;
        }
        double progress = legs.progress(pos);
        if (catchingUp && progress >= legs.progress(spot)) catchingUp = false;
        if (!catchingUp) {
            spot = pos;
            if (arriving) event(Kind.ARRIVED, legs.start(), 0);
            arriving = false;
        }
        if (progress >= legs.length() - Math.min(radius(), legs.length() / 2)) {
            catchingUp = false;
            if (!legs.next()) {
                done = true;
                event(Kind.BOX_DONE, pos, 0);
                return Float.NaN;
            }
            spot = pos;
            progress = legs.progress(pos);
        }
        return towards(pos, legs.point(progress + Math.max(40, radius() + drift())));
    }

    /** Wider than a full turn, so it can't be orbited. */
    private double near() { return Math.max(50, 2 * radius() + drift()); }
    /** Before the spot, so we are lined up again when passing it. */
    private Vec2 joinAt() { return legs.point(legs.progress(spot) - 2 * near()); }

    /** Not a box that is done, and nothing that has hardly begun. */
    synchronized boolean isWorthKeeping() { return !arriving && !done && legs.flownAbout(legs.progress(spot)) >= HARDLY_BEGUN * Math.max(1, pace.getAsDouble()); }

    /** The box is done, and flying goes on beside it. */
    synchronized void goOn() {
        legs.leaveBox();
        legs.next();
        done = false;
    }

    synchronized void setGap(int chunks) {
        legs.setGap(chunks, legs.progress(spot));
        afterLeg = -1;
    }

    private void workOut() {
        if (afterLeg == legs.leg()) return;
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
            size = new Job.Box(Math.abs(outline[4] - outline[0]), Math.abs(outline[5] - outline[1]), lanes, legs.share(progress), seconds);
        }
        Vec2 from = legs.origin();
        var lines = new Job.Lines(legs.gap(), legs.lane(), legs.lanesDone(), legs.laneLength(), legs.shape() == Legs.Shape.SPIRAL ? legs.across() * 16.0 : 0, from.x(), from.z(), legs.besideBox(), times(progress), size);
        return new Job(switch (legs.shape()) { case SPIRAL -> Job.Kind.SPIRAL; case LANES -> Job.Kind.LANES; case BOX -> Job.Kind.BOX; },
                arriving, joining && !arriving ? new double[]{spot.x(), spot.z()} : null, lines, null,
                new Job.Shape(outline, arriving ? List.of() : legs.searched(progress), List.of(), new double[0]));
    }

    @Override synchronized Vec2 goal() { return arriving ? legs.start() : null; }

    @Override synchronized double left(Vec2 from) {
        if (legs.shape() != Legs.Shape.BOX) return arriving ? from.distance(legs.start()) : Double.NaN;
        return secondsLeft() * Math.max(1, pace.getAsDouble()) + (joining && last == null ? from.distance(spot) : 0);
    }

    @Override public synchronized String describe() {
        String lane = String.format(Locale.ROOT, "lane %,d, gap %d", legs.lane(), legs.gap());
        String text = switch (legs.shape()) {
            case SPIRAL -> String.format(Locale.ROOT, "Spiral, %s, about %,d chunks across", lane, legs.across());
            case LANES -> "Lanes, " + lane;
            // Rounded down, so it doesn't say 100 before the end.
            case BOX -> String.format(Locale.ROOT, "Box %.1f%%, %s, about %s left", Math.floor(legs.share(legs.progress(spot)) * 1000) / 10, lane, Times.text(secondsLeft()));
        };
        return arriving ? "Flying to " + text(legs.start()) + ", then: " + text : joining ? "Flying back to " + text(spot) + ", then: " + text : text;
    }

    @Override synchronized List<Vec2> ahead(int points) {
        List<Vec2> l = new ArrayList<>();
        l.add(last != null ? last : spot);
        if (joining) l.add(joinAt());
        Legs copy = legs.copy();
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
