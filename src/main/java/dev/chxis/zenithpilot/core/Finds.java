package dev.chxis.zenithpilot.core;

import java.util.List;

/** Stashes, bases and trail notes, newest last. */
public interface Finds {
    record Find(long time, String dimension, int x, int y, int z, String title, String why, boolean big) {}
    List<Find> all();
}
