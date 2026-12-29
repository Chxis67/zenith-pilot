package dev.chxis.stashfinder.guard;

import java.util.*;

/**
 * Decides when a danger means logging out. A danger only counts after it has been seen gone, so joining or starting in
 * the middle of one doesn't log the player out over and over.
 */
final class SafetyLogic {
    enum Danger { PLAYER, HEALTH, HEIGHT }

    private final Set<Danger> armed = EnumSet.noneOf(Danger.class);
    private final Set<Danger> told = EnumSet.noneOf(Danger.class);

    /** @param logOut the danger to log out for, or null; @param ignored dangers there from the start, each given once */
    record Result(Danger logOut, List<Danger> ignored) { }

    void reset() {
        armed.clear();
        told.clear();
    }

    /**
     * @param watched dangers that are turned on
     * @param present dangers there right now
     */
    Result check(Set<Danger> watched, Set<Danger> present) {
        armed.retainAll(watched);
        List<Danger> ignored = new ArrayList<>();
        for (Danger d : watched) {
            if (!present.contains(d)) armed.add(d);
            else if (armed.contains(d)) return new Result(d, List.of());
            else if (told.add(d)) ignored.add(d);
        }
        return new Result(null, ignored);
    }
}
