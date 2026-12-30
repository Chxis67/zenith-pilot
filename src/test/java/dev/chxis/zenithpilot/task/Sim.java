package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;

import java.util.HashSet;
import java.util.Set;

/** An account in the air: turns 1.5 degrees a tick at most, flies 30 blocks a second and slides a little in turns. */
final class Sim implements Pilot {
    static final double SPEED = 1.5;

    double x, z, vx, vz, yaw;
    /** Chunks to each side that are seen. */
    int view = 6;
    boolean online = true, queue, paused;
    String dimension = "overworld";
    int above;
    Course course;
    final Set<Long> seen = new HashSet<>();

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
        for (int dx = -view; dx <= view; dx++) for (int dz = -view; dz <= view; dz++) seen.add(key(cx + dx, cz + dz));
    }

    void fly(int ticks) { for (int i = 0; i < ticks; i++) tick(); }

    static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    boolean saw(int cx, int cz) { return seen.contains(key(cx, cz)); }
    Vec2 at() { return new Vec2(x, z); }

    @Override public void follow(Course c) { course = c; }
    @Override public Course course() { return course; }
    @Override public void pause(boolean p) { paused = p; }
    @Override public boolean paused() { return paused; }
    @Override public void flyAbove(int y) { above = y; }
    @Override public PilotState state() {
        return new PilotState("Some_One", online, queue, 7, false, online && !queue, paused, dimension, x, 200, z, (float) yaw, Math.hypot(vx, vz) * 20, 20, 20, 5, 400, 128, 1, "", "");
    }
}
