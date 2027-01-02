package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Job;

import java.util.List;

/** Flies to a place, and then circles there or goes straight on. */
final class PointFlight extends Flight {
    private static final double CIRCLE = 160;

    private final Vec2 target;
    private final boolean circle;
    private boolean arrived;
    /** The way it goes on in after arriving. */
    private float yaw;

    PointFlight(Vec2 target, boolean circle, boolean arrived, float yaw) {
        this.target = target;
        this.circle = circle;
        this.arrived = arrived;
        this.yaw = yaw;
    }

    @Override float steer(Vec2 pos) {
        double away = pos.distance(target);
        if (!arrived) {
            yaw = towards(pos, target);
            // For straight on, far enough out that a turn can't go around and around the place.
            if (away > (circle ? CIRCLE * 1.5 : Math.max(50, 2 * radius() + drift()))) return yaw;
            arrived = true;
            event(Kind.ARRIVED, target, 0);
        }
        if (!circle) return yaw;
        if (away > CIRCLE * 4) return towards(pos, target);
        double ahead = Math.atan2(pos.z() - target.z(), pos.x() - target.x()) + Math.min(1, (radius() + drift()) / CIRCLE);
        return towards(pos, new Vec2(target.x() + CIRCLE * Math.cos(ahead), target.z() + CIRCLE * Math.sin(ahead)));
    }

    @Override public synchronized String describe() {
        if (!arrived) return "Flying to " + text(target) + (circle ? ", then circling there" : ", then straight on");
        return circle ? "Circling at " + text(target) : "Flying straight on";
    }

    @Override synchronized List<Vec2> ahead(int points) {
        Vec2 from = last == null ? target : last;
        if (!arrived || circle) return List.of(from, target);
        double r = Math.toRadians(yaw);
        return List.of(from, new Vec2(from.x() - Math.sin(r) * 10_000, from.z() + Math.cos(r) * 10_000));
    }

    @Override synchronized Job job() { return Job.place(circle ? Job.Kind.CIRCLE : Job.Kind.STRAIGHT, !arrived); }

    @Override synchronized Vec2 goal() { return arrived && !circle ? null : target; }

    /** Straight on has no place to go back to. */
    @Override synchronized boolean findsBack() { return circle || !arrived; }

    @Override synchronized double left(Vec2 from) { return arrived ? Double.NaN : from.distance(target); }

    @Override synchronized void store(SavedTask to) {
        to.target = target;
        to.circle = circle;
        to.arrived = arrived;
        to.yaw = yaw;
    }
}
