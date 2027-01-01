package dev.chxis.zenithpilot.ground;

/** The account and the world, as the work on the ground sees and changes them. Blocks we have put or dug count at once. */
public interface Game extends Blocks {
    double x();
    /** Of the feet. */
    double y();
    double z();
    double vx();
    double vz();
    /** Where the server knows us to look. */
    float yaw();
    float pitch();
    double eye();
    boolean onGround();
    int has(Stuff what);
    /** @return whether it is in the hand now. Otherwise it may take a few ticks. */
    boolean hold(Stuff what);
    /**
     * Right-clicks a block. Must be right for where the server knows us to be and to look.
     * @param put where what we hold ends up, or null when it isn't a block
     */
    void click(Reach.Spot spot, Cell put, Kind as);
    /** Hits a monster with what is in the hand. Must be right for where the server knows us to be and to look. */
    void hit(int id);
    /** Whether that is into the eyes of an enderman, which makes it angry after a few ticks. */
    default boolean stares(float yaw, float pitch) { return false; }
    /** Whether someone else stands in there, so that no block can go there. */
    default boolean taken(Cell c) { return false; }
    /** Where to look for hitting something that doesn't fill its block, such as a flower. */
    default double[] middle(Cell c) { return new double[]{c.middleX(), c.y() + 0.5, c.middleZ()}; }
    /** Whether an ender chest stands there. */
    default boolean enderChest(Cell c) { return false; }
    /** Obsidian that still fits into the bag. */
    default int fits() { return 0; }
    /** Where obsidian lies around, as x, y and z. */
    default java.util.List<double[]> obsidian() { return java.util.List.of(); }
    /** Whether a chest or something like it is open. */
    default boolean window() { return false; }
    default void closeWindow() { }
    /** The number of the last thing we did to a block. */
    int sequence();
    /** Whether the server has dealt with everything up to that number, so that the world is what the server says. */
    boolean answered(int sequence);
}
