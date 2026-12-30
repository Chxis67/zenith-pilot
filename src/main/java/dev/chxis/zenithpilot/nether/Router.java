package dev.chxis.zenithpilot.nether;

/** Looks for ways somewhere else, so the bot's tick never waits for one. */
interface Router {
    /** Only one at a time. Does nothing while the last one isn't taken yet. */
    void ask(RouteSearch.Want want);

    /** The answer once it is there, and only once. Otherwise null. */
    RouteSearch.Route take();

    boolean busy();

    default void close() { }
}
