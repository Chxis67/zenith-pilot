package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.Job;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Flies once around a find, and then back to where it was. From there on it hands every question to what it flew before, so
 * nothing is left out between the two.
 */
final class Round extends Flight {
    enum Part { AROUND, BACK, OVER }

    /** All of it, as JSON. */
    static final class Saved {
        Find find;
        double radius;
        /** Where it was when it left, and the way it flew. */
        Vec2 from;
        float heading;
        /** It has to go back there by itself. Otherwise what it flew before does that. */
        boolean home;
        /** Counted from x to z, or the other way around. */
        boolean forwards;
        Part part = Part.AROUND;
        /** Radians around it so far, and ticks on this part. */
        double swept;
        int ticks;
        boolean whole;

        boolean valid() {
            return find != null && find.dimension() != null && find.title() != null && find.why() != null && radius >= LEAST && radius <= MOST && SavedTask.finite(from)
                && Float.isFinite(heading) && part != null && Double.isFinite(swept);
        }
    }

    /** Blocks from the middle. */
    private static final double LEAST = 80, MOST = 160;
    /** Ticks for the way there and around, and for the way back. Usually it is less than two minutes in all. */
    private static final int LONGEST = 6000;
    /** Blocks. Further away something else has happened, such as a death. */
    private static final double TOO_FAR = 3000;
    /** Ticks for the last chunks to arrive and to be looked at. */
    private static final int SETTLE = 160;

    private final Saved at;
    private final Flight then;
    private final Vec2 middle;
    private boolean joined;

    /**
     * @param side  chunks the server sends to each side, or 0 when that isn't known
     * @param speed blocks per second
     * @param then  what goes on afterwards, or null for straight on
     */
    static Round begin(Find find, Vec2 from, float heading, int side, double speed, Flight then) {
        Saved s = new Saved();
        s.find = find;
        // As far out as it still sees the middle from, which is a square. But never so close that it turns as hard as it can.
        s.radius = Math.max(LEAST, Math.min(MOST, Math.max((side - .5) * 16 * Math.sqrt(2), 1.5 * Math.min(4, speed / 20) / Math.toRadians(TURN))));
        s.from = from;
        s.heading = heading;
        s.home = then == null || !then.findsBack();
        double r = Math.toRadians(heading);
        s.forwards = (from.x() - find.x()) * Math.cos(r) + (from.z() - find.z()) * Math.sin(r) > 0;
        return new Round(s, then);
    }

    Round(Saved saved, Flight then) {
        at = saved;
        this.then = then;
        middle = new Vec2(saved.find.x(), saved.find.z());
    }

    Find find() { return at.find; }
    synchronized boolean isWhole() { return at.whole; }
    /** Around it far enough to say something about it. */
    synchronized boolean sawMuch() { return at.swept > Math.PI / 2; }
    /** Back, and everything it saw has arrived. */
    synchronized boolean isSettled() { return at.part == Part.OVER && at.ticks >= SETTLE; }

    /** Leaves the rest of the round. */
    synchronized void goBack() { if (at.part == Part.AROUND) next(Part.BACK); }

    private void next(Part part) {
        at.part = part == Part.BACK && !at.home ? Part.OVER : part;
        at.ticks = 0;
    }

    @Override float steer(Vec2 pos) {
        at.ticks++;
        if (at.part == Part.AROUND) {
            double way = around(pos);
            if (at.part == Part.AROUND) return (float) way;
        }
        if (at.part == Part.BACK) {
            double way = back(pos);
            if (at.part == Part.BACK) return (float) way;
        }
        return then == null ? Float.NaN : then.yaw(pos.x(), pos.z(), drift());
    }

    private double angle(Vec2 pos) { return Math.atan2(pos.z() - middle.z(), pos.x() - middle.x()); }

    private double around(Vec2 pos) {
        double far = pos.distance(middle), angle = angle(pos), way = at.forwards ? 1 : -1;
        if (last != null && last.distance(pos) <= JUMP && far > at.radius * .5 && far < at.radius * 1.6) at.swept = Math.max(0, at.swept + way * Math.IEEEremainder(angle - angle(last), 2 * Math.PI));
        at.whole = at.swept >= 2 * Math.PI;
        if (at.whole || at.ticks > LONGEST || far > TOO_FAR) {
            next(Part.BACK);
            return 0;
        }
        // Along the line that touches the circle, and on it always a bit ahead, and as much further out as that would cut off.
        double ahead = Math.max(.3, Math.min(.8, (radius() + drift()) / at.radius)), touch = far <= at.radius ? 0 : Math.acos(at.radius / far);
        double to = angle + way * Math.max(ahead, touch), out = touch > ahead ? at.radius : at.radius / Math.cos(ahead);
        return towards(pos, new Vec2(middle.x() + out * Math.cos(to), middle.z() + out * Math.sin(to)));
    }

    /** To a place a bit before the one where it left, so that it comes through there the same way. */
    private double back(Vec2 pos) {
        double r = Math.toRadians(at.heading), ux = -Math.sin(r), uz = Math.cos(r), near = Math.max(50, 2 * radius() + drift());
        double along = (pos.x() - at.from.x()) * ux + (pos.z() - at.from.z()) * uz;
        if (joined && along >= 0 || at.ticks > LONGEST || pos.distance(at.from) > TOO_FAR) {
            next(Part.OVER);
            return 0;
        }
        Vec2 before = new Vec2(at.from.x() - 2 * near * ux, at.from.z() - 2 * near * uz);
        joined |= pos.distance(before) <= near;
        if (!joined) return towards(pos, before);
        double on = along + Math.max(40, radius() + drift());
        return towards(pos, new Vec2(at.from.x() + on * ux, at.from.z() + on * uz));
    }

    @Override synchronized List<Vec2> ahead(int points) {
        List<Vec2> l = new ArrayList<>();
        Vec2 pos = last != null ? last : at.from;
        if (at.part != Part.OVER) l.add(pos);
        if (at.part == Part.AROUND) {
            double step = Math.PI / 12, from = angle(pos);
            for (double a = step; a < 2 * Math.PI - at.swept; a += step) {
                double to = from + (at.forwards ? a : -a);
                l.add(new Vec2(middle.x() + at.radius * Math.cos(to), middle.z() + at.radius * Math.sin(to)));
            }
        }
        if (at.part != Part.OVER) l.add(at.from);
        List<Vec2> after = then == null ? List.of() : then.ahead(points);
        // It begins with where it was last.
        l.addAll(at.part == Part.OVER || after.isEmpty() ? after : after.subList(1, after.size()));
        return l;
    }

    private String name() { return at.find.title().toLowerCase(Locale.ROOT); }

    /** What it does now, for people, or null when it is done with this. */
    synchronized String doing() {
        return switch (at.part) {
            case AROUND -> "Flying once around the " + name() + " at " + text(middle);
            case BACK -> "Flying back to where it was before it flew around the " + name();
            case OVER -> null;
        };
    }

    @Override public String describe() {
        String now = doing(), rest = then == null ? "Flying straight on" : then.describe();
        return now == null ? rest : now + ", then: " + rest;
    }

    /** That of what it flies otherwise. */
    @Override Job job() { return then == null ? Job.NONE : then.job(); }

    @Override synchronized void store(SavedTask to) {
        Saved s = new Saved();
        s.find = at.find;
        s.radius = at.radius;
        s.from = at.from;
        s.heading = at.heading;
        s.home = at.home;
        s.forwards = at.forwards;
        s.part = at.part;
        s.swept = at.swept;
        s.ticks = at.ticks;
        s.whole = at.whole;
        to.round = s;
    }
}
