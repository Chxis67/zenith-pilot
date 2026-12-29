package dev.chxis.stashfinder.finder;

import java.util.Map;

/**
 * @param amounts limit per storage group; groups that are turned off are left out
 * @param radius  chunks around a chunk that are counted together with it
 */
record Limits(Map<Storage.Group, Integer> amounts, int radius) {
}
