package dev.chxis.zenithpilot.trip;

import dev.chxis.zenithpilot.ground.Cell;

import java.util.List;

/** Whoever flies in the nether. */
public interface Wings {
        /** Logs out, and comes back by itself as long as that isn't too often. */
        void leave(String why);

    /**
     * One tick, from the air or from solid ground, toward x and z in nether blocks. It moves the account and keeps itself out
     * of trouble. Once there it stays around in the air until someone else goes on.
     * @param near how near is near enough. Most of the nether is rock, so right there may be nowhere to fly.
     * @return DONE when it is there, FAILED when there is no way there, NEVER when it has to log out
     */
    Trip.Work tick(double x, double z, double near);
    /**
     * The same to a place on the ground, so that it arrives above it and not on another floor.
     * @param calm whether it does without rockets as far as it can, so that someone else can take over
     */
    Trip.Work above(double x, double y, double z, boolean calm);
    String why();
    /**
     * Whether the last flight ended because it is too narrow there to fly. It is on the ground then, or nearly. With monsters on the
     * floor it is still in the air, and wants a block under it out of their reach.
     */
    default boolean tight() { return false; }
    /** Whether it was too narrow to fly near there, so that it is no place to go to. */
    default boolean bad(double x, double z) { return false; }
    /** Those places, as x, y and z, to be kept with the trip. */
    default List<double[]> badPlaces() { return List.of(); }
    default void badPlaces(List<double[]> all) { }
    /** Once per tick while someone else flies who has to know {@link #pushed}. */
    default void waits() { }
    /** What has nearly run out for flying, or null. */
    String low();
    /** Whether lava is going to run near a place, as soon as someone comes near enough that the server moves it. */
    boolean lavaComes(int x, int y, int z);
    /** Whether the next places are behind a gap that is too narrow to find from far away. */
    default void gaps(boolean on) { }
    /** Whether a place is in open space and not behind a gap that is too narrow to find from far away. */
    default boolean roomy(Cell c) { return true; }
    /** Whether the land there has arrived. */
    default boolean knows(double x, double z) { return true; }
    /** Whether a rocket pushes or may do so soon. Nobody can take over before that is done. */
    boolean pushed();
    /** Like the first, but it lets its speed go and uses a rocket only when nothing else keeps it off the ground. */
    default Trip.Work slowly(double x, double z, double near) { return tick(x, z, near); }
    /** Someone else flies or walks from here on. */
    void stop();
    /** It is another connection, or the other side of a portal. What was seen before still counts. */
    void joined();
    /** A new trip. */
    void begin();
}
