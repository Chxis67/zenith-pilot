package dev.chxis.stashfinder.core;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One logged find.
 *
 * @param kind      what was found
 * @param big       well above the limits, so worth a ping
 * @param unsure    probably natural
 * @param score     how sure it is, from 1 to 100
 * @param counts    block type label (e.g. "chests") to amount, in display order
 * @param reasons   plain-language reasons why it was logged
 * @param structure suspected natural structure, or null when none was recognised
 */
public record StashHit(Kind kind, boolean big, boolean unsure, int score, Instant time, String server, String dimension, int x, int y, int z,
                       Map<String, Integer> counts, List<String> reasons, String structure) {
    public enum Kind {
        STASH("stash"), BASE("base"), FARM("farm"), RUIN("ruin"),
        /** Made by players, but it isn't clear what it is. */
        BUILT("unknown build");

        public final String label;
        Kind(String label) { this.label = label; }
    }

    /** The coordinates on the other side of a portal in words, or null. */
    public String otherSide() { return Portal.otherSide(dimension, x, z); }
}
