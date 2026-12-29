package dev.chxis.zenithpilot.core;

/** The flying part. It keeps the account in the air and follows the course it's given. */
public interface Pilot {
    /** Null flies straight on. Never makes the account fall. */
    void follow(Course course);
    Course course();
    /** Paused means circling in the air, not standing still. */
    void pause(boolean paused);
    boolean paused();
    void flyAbove(int y);
    PilotState state();
}
