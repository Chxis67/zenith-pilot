package dev.chxis.zenithpilot.task;

/** Hears what happens, for Discord. Must return at once and never throw. */
@FunctionalInterface
public interface News {
    enum Tone { INFO, GOOD, WARNING, PROBLEM }

    /** @param x NaN when it isn't about a place */
    void tell(boolean ping, Tone tone, String title, String text, String dimension, double x, double z);
}
