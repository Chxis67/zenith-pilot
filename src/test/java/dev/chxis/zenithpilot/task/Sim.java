package dev.chxis.zenithpilot.task;

import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;

/** An account in the air. */
final class Sim extends Air implements Pilot {
    boolean online = true, queue;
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

    Sim(double x, double z, double yaw) { super(x, z, yaw); }

    Runnable onFollow = () -> { };
    @Override public void follow(Course c) {
        course = c;
        onFollow.run();
    }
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
