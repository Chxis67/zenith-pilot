package dev.chxis.stashfinder.core;

import java.util.List;

/**
 * Immutable view of the flight pattern, for the map and status messages.
 *
 * @param revision    changes whenever the drawn lines would change, so the map can cache
 * @param dimension   e.g. "minecraft:overworld"
 * @param flown       corner points already flown, oldest first, ending where the current lane starts
 * @param current     the current lane as two points (start, end), or empty
 * @param upcoming    corner points after the current lane, starting at its end
 * @param distanceFlown blocks flown in this pattern
 */
public record PatternSnapshot(long revision, String dimension, List<Vec2> flown, List<Vec2> current,
                              List<Vec2> upcoming, double distanceFlown) {
}
