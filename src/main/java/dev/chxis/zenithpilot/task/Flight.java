package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Job;

import java.util.ArrayList;
import java.util.List;

/** A course that can be saved and drawn. The bot's thread flies it while other threads ask about it. */
abstract class Flight implements Course {
    enum Kind { ARRIVED, BOX_DONE, TRAIL_FOUND, TRAIL_FOUND_AGAIN, TRAIL_LOST, TRAIL_ENDED, BRANCH_SAVED, BRANCH_TAKEN, TRAIL_FINISHED, STOP, ZIGZAG, ZIGZAG_LEFT, CORRECTED, FAILED }
    /** @param followed blocks of trail, or 0 */
    record Event(Kind kind, Vec2 at, double followed) { }

    /** Degrees per tick that Pitch40 can turn without losing height. */
    static final double TURN = 1.5;
    /** Moving further than this in one tick, or while something else steered, means flying back to where we were. */
    static final double JUMP = 64;

    private final List<Event> events = new ArrayList<>();
    private Runnable save = () -> { };
    /** Blocks per tick, smoothed. */
    private double speed = 1.5;
    protected Vec2 last;

    final void onSave(Runnable save) { this.save = save; }

    @Override public final synchronized float yaw(double x, double z, double blocksPerSecond) {
        if (!Double.isFinite(x) || !Double.isFinite(z)) return Float.NaN;
        if (blocksPerSecond > 0) speed += (Math.min(4, blocksPerSecond / 20) - speed) * 0.05;
        Vec2 pos = new Vec2(x, z);
        float yaw = steer(pos);
        last = pos;
        return yaw;
    }

    /** The way to go, or NaN to keep going. Last is the position before this one. */
    abstract float steer(Vec2 pos);
    /** Points from here on, at most this many. */
    abstract List<Vec2> ahead(int points);
    abstract void store(SavedTask to);
    /** What this is and how far it is, for showing. */
    abstract Job job();
    /** The place it was sent to and is on the way to, or waits at, or null. */
    Vec2 goal() { return null; }
    /** Whether it goes on where it was by itself after something else has flown it away. */
    boolean findsBack() { return true; }
    /** Blocks until it is where it was sent, or the box is done. NaN when there is no end. */
    double left(Vec2 from) { return Double.NaN; }

    /** Not while holding our lock, because saving asks for {@link #store} on another thread. */
    @Override public final void save() { save.run(); }

    /** Blocks to turn a quarter, and how far an elytra keeps sliding the old way. */
    final double radius() { return speed / Math.toRadians(TURN); }
    final double drift() { return speed * 20; }

    final void event(Kind kind, Vec2 at, double followed) { events.add(new Event(kind, at, followed)); }

    /** What happened since the last time. */
    final synchronized List<Event> events() {
        List<Event> l = List.copyOf(events);
        events.clear();
        return l;
    }

    static float towards(Vec2 from, Vec2 to) { return (float) Math.toDegrees(Math.atan2(from.x() - to.x(), to.z() - from.z())); }

    static String text(Vec2 v) { return "X " + Math.round(v.x()) + ", Z " + Math.round(v.z()); }
}
