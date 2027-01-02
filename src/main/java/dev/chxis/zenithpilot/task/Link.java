package dev.chxis.zenithpilot.task;

/** What the tasks need from the game connection. */
public interface Link {
    void logOut();
    /** Does nothing when it's already connected. */
    void logIn();
    boolean chunkLoaded(int chunkX, int chunkZ);
    /** Whether the server shows a player who isn't a friend. */
    default boolean strangerNear() { return false; }
}
