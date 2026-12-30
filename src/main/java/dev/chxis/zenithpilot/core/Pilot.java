package dev.chxis.zenithpilot.core;

import java.util.List;

/** The flying part. It keeps the account in the air and follows the course it's given. */
public interface Pilot {
    /** Null flies straight on. Never makes the account fall. */
    void follow(Course course);
    Course course();
    /** Paused means circling in the air, not standing still. */
    void pause(boolean paused);
    boolean paused();
    void flyAbove(int y);
    /** Someone told it to fly, so it may take off if it stands on the ground. It never does that by itself. */
    default void takeOff() {}
    /** Logs out for a while when a stranger is closer than this many blocks. 0 turns it off. */
    default void strangers(int blocks) {}
    /** What the account has with it. Only for looking. */
    default List<Item> items() { return List.of(); }
    /** The slot of what it holds, 36-44, or -1 if that isn't known. */
    default int heldSlot() { return -1; }
    PilotState state();
}
