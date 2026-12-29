package dev.chxis.stashfinder.finder;

import java.util.Map;
import java.util.stream.Collectors;

/** Block types that hold items. Types in the same group are counted together against one limit. */
enum Storage {
    CHEST("chests", Group.CHESTS),
    TRAPPED_CHEST("trapped chests", Group.CHESTS),
    BARREL("barrels", Group.CHESTS),
    SHULKER("shulker boxes", Group.SHULKERS),
    ENDER_CHEST("ender chests", Group.ENDER_CHESTS),
    HOPPER("hoppers", Group.HOPPERS),
    DISPENSER("dispensers and droppers", Group.DISPENSERS);

    enum Group {
        CHESTS("chests and barrels"), SHULKERS("shulker boxes"), ENDER_CHESTS("ender chests"),
        HOPPERS("hoppers"), DISPENSERS("dispensers and droppers");

        final String label;
        Group(String label) { this.label = label; }
    }

    final String label;
    final Group group;

    Storage(String label, Group group) {
        this.label = label;
        this.group = group;
    }

    /** e.g. "chests: 30, shulker boxes: 5". */
    static String describe(Map<String, Integer> counts) {
        return counts.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).collect(Collectors.joining(", "));
    }

    /** @param half whether this block is one half of a double chest */
    record Container(Storage type, int x, int y, int z, boolean half) { }
}
