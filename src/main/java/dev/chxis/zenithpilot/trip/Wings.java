package dev.chxis.zenithpilot.trip;

/** Whoever flies in the nether. */
public interface Wings {
    /**
     * One tick, from the air or from solid ground, toward x and z in nether blocks. It moves the account and keeps itself out
     * of trouble. Once there it stays around in the air until someone else goes on.
     * @return DONE when it is there, FAILED when it has to log out
     */
    Trip.Work tick(double x, double z);
    String why();
    /** Someone else flies or walks from here on. */
    void stop();
    /** It is another connection, or the other side of a portal. What was seen before still counts. */
    void joined();
    /** A new trip. */
    void begin();
}
