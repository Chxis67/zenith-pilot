package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/** An account in the air: turns 1.5 degrees a tick at most, flies 30 blocks a second and slides a little in turns. */
final class Sim implements Pilot {
    static final double SPEED = 1.5;

    double x, z, vx, vz, yaw;
    /** Chunks to each side that are seen. */
    int view = 6;
    boolean online = true, queue, paused;
    String dimension = "overworld";
    int above;
    /** Null when it can go through the nether. */
    String refuses;
    String trip;
    java.util.List<dev.chxis.zenithpilot.core.Item> items = java.util.List.of();
    int tookOff;
    /** Someone plays on it, and how many rockets it has. */
    boolean player;
    int rockets = 128;
    boolean saves = true;
    Course course;
    /** Chunks along x for each z, counted from FAR west of zero. */
    private static final int FAR = 8192;
    private Map<Integer, BitSet> seen = new HashMap<>();
    private int lastX = Integer.MIN_VALUE, lastZ, lastView;

    Sim(double x, double z, double yaw) {
        this.x = x;
        this.z = z;
        this.yaw = yaw;
        vx = -Math.sin(Math.toRadians(yaw)) * SPEED;
        vz = Math.cos(Math.toRadians(yaw)) * SPEED;
    }

    void tick() {
        float wanted = course == null || paused ? Float.NaN : course.yaw(x, z, Math.hypot(vx, vz) * 20);
        if (!Float.isNaN(wanted)) yaw += Math.max(-1.5, Math.min(1.5, Math.IEEEremainder(wanted - yaw, 360)));
        double r = Math.toRadians(yaw);
        vx += (-Math.sin(r) * SPEED - vx) * 0.1;
        vz += (Math.cos(r) * SPEED - vz) * 0.1;
        x += vx;
        z += vz;
        int cx = (int) Math.floor(x / 16), cz = (int) Math.floor(z / 16);
        if (cx == lastX && cz == lastZ && view == lastView) return;
        for (int dz = -view; dz <= view; dz++) seen.computeIfAbsent(cz + dz, k -> new BitSet()).set(FAR + cx - view, FAR + cx + view + 1);
        lastX = cx;
        lastZ = cz;
        lastView = view;
    }

    void fly(int ticks) { for (int i = 0; i < ticks; i++) tick(); }

    boolean saw(int cx, int cz) { return seen.getOrDefault(cz, new BitSet()).get(FAR + cx); }
    /** The same flight, continued by another program. */
    void remember(Sim before) { seen = before.seen; }
    Vec2 at() { return new Vec2(x, z); }

    @Override public void follow(Course c) { course = c; }
    @Override public Course course() { return course; }
    @Override public void pause(boolean p) { paused = p; }
    @Override public boolean paused() { return paused; }
    @Override public void flyAbove(int y) { above = y; }
    @Override public void takeOff() { tookOff++; }
    int byItself;
    @Override public void nextByItself() { byItself++; }
    @Override public String refuseTrip(double tx, double tz) { return refuses; }
    @Override public void beginTrip(double tx, double tz) { trip = "to the first portal"; }
    @Override public java.util.List<dev.chxis.zenithpilot.core.Item> items() { return items; }
    @Override public String trip() { return trip; }
    @Override public boolean inTheNether() { return trip != null && dimension.equals("the_nether"); }
    @Override public void startAgain() { }
    @Override public boolean savesElytra() { return saves; }
    @Override public PilotState state() {
        return new PilotState("Some_One", online, queue, 7, player, online && !queue, paused, dimension, x, 200, z, (float) yaw, Math.hypot(vx, vz) * 20, 20, 20, 5, 400, rockets, 1, "", "");
    }
}
