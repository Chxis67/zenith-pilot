package dev.chxis.stashfinder.core;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One logged find.
 *
 * @param kind      what was found
 * @param big       well above the limits, so worth a ping
 * @param unsure    probably natural, so only for the log unless the user wants more
 * @param counts    block type label (e.g. "chests") to amount, in display order
 * @param reasons   plain-language reasons why it was logged
 * @param structure suspected natural structure, or null when none was recognised
 */
public record StashHit(Kind kind, boolean big, boolean unsure, Instant time, String server, String dimension, int x, int y, int z,
                       Map<String, Integer> counts, List<String> reasons, String structure) {
    public enum Kind { STASH, BASE }

    /** A sure find. */
    public StashHit(Kind kind, boolean big, Instant time, String server, String dimension, int x, int y, int z,
                    Map<String, Integer> counts, List<String> reasons, String structure) {
        this(kind, big, false, time, server, dimension, x, y, z, counts, reasons, structure);
    }

    /** The coordinates on the other side of a portal in words, or null. */
    public String otherSide() { return Portal.otherSide(dimension, x, z); }
}
