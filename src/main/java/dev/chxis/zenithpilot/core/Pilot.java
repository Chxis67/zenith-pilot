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
    /** The task went over to something else by itself. Nobody gave an order, so it still lands when it runs low. */
    default void nextByItself() { takeOff(); }
    /** Someone started the account again. It goes on with what it did, in the air or on the ground, and gets every try again. */
    default void startAgain() { takeOff(); }
    /** It came back by itself after it left for a while. Like {@link #startAgain}, but it still knows how often it has left, or it would come back for ever. */
    default void comeBack() { takeOff(); }
    /** Lands at the next good place and stays there. */
    default Tasks.Answer land() { return new Tasks.Answer(false, "This can't land."); }
    /** Lands and builds a portal. @param through whether it goes to the other side */
    default Tasks.Answer portal(boolean through) { return land(); }
    /** @return why it can't go to these overworld blocks through the nether, or null */
    default String refuseTrip(double x, double z) { return "This can't fly in the nether."; }
    /** What speaks against that mark without making it impossible, or null. Reads the map from the disk. */
    default String warnTrip(double x, double z) { return null; }
    /** Through the nether to about there. The course is flown before and after it. Only when {@link #refuseTrip} has nothing against it. */
    default void beginTrip(double x, double z) {}
    /** Whether it makes obsidian out of ender chests when a trip needs more than it has. */
    default boolean minesEnderChests() { return false; }
    /**
     * When such a trip needs that first: it lands, makes the obsidian, and then begins the trip by itself. Until then it keeps its course.
     * @return null when nothing is needed, and then {@link #beginTrip} is next
     */
    default Tasks.Answer mineFirst(double x, double z, Tasks.There there) { return null; }
    default Tasks.Answer stopTrip() { return new Tasks.Answer(false, "It isn't on a trip through the nether."); }
    /** In the nether it logs out after a totem went off when fewer than this many are left. -1 is after every one. */
    default void totems(int limit) {}
    /** How many totems a trip needs at the start. */
    default int totemsNeeded() { return 3; }
    /** Which part of a trip it is on, or null when it is on none. */
    default String trip() { return null; }
    /** Whether a trip has it on the other side. Then it can't follow a course or stop. */
    default boolean inTheNether() { return false; }
    /** What a trip still has too little of to go on, or null. */
    default String stillLow() { return null; }
    /** Whether a pause does anything now. After the first portal of a trip it can't wait. */
    default boolean canPause() { return !inTheNether(); }
    /** Whether it takes the orders to land. */
    default void groundWork(boolean on) {}
    /** Whether it wears the chestplate while it glides, so that the elytra hardly wears. That it may, not that it does right now. */
    default boolean savesElytra() { return true; }
    /** Off, it wears the elytra all the time. Never makes the account fall. */
    default Tasks.Answer saveElytra(boolean on) { return new Tasks.Answer(false, "This can't be changed here."); }
    /** Whether it builds portals in the air. Blocks that save its life in the nether don't depend on it. */
    default boolean airPortals() { return true; }
    /** Refused while it is on a trip, lands or builds: it may stand on such a portal, and has to know that. */
    default Tasks.Answer airPortals(boolean on) { return new Tasks.Answer(false, "This can't be changed here."); }
    /** Whether it also chooses its way through the nether by the land it saw on earlier trips. */
    default boolean remembersNether() { return false; }
    /** Refused during a trip: a way it is on may lead through such land. */
    default Tasks.Answer rememberNether(boolean on) { return new Tasks.Answer(false, "This can't be changed here."); }
    /** The bad moments that were recorded, the newest first. */
    default List<Moment> moments() { return List.of(); }
    /** Whether it records them. */
    default boolean recordsMoments() { return false; }
    /** Changes nothing about the flight. */
    default Tasks.Answer recordMoments(boolean on) { return new Tasks.Answer(false, "This can't be changed here."); }
    /** Logs out for a while when a stranger is closer than this many blocks. 0 turns it off. */
    default void strangers(int blocks) {}
    /** What the account has with it. Only for looking. */
    default List<Item> items() { return List.of(); }
    /** The slot of what it holds, 36-44, or -1 if that isn't known. */
    default int heldSlot() { return -1; }
    PilotState state();
}
