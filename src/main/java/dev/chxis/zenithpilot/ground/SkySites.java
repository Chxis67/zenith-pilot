package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Looks for open space in the nether to hang a portal in, a bit at a time while the account circles. It has to be high up:
 * the height carries over to the overworld, and the way out of a high one is hardly ever a cave.
 */
public final class SkySites {
    /** Of the block it comes down on. The higher ones are better. Where it circles below one it may hang down to LOWER, as long as that is free too. */
    static final int LOWEST = 70, LOWER = 65, HIGHEST = 110;
    /** Free space around that: for turning on the spot, for the portal, and below for the tries that fail. */
    static final int WIDE = 5, ABOVE = 13;
    /** No lava or fire this close, also not under the free space, and none in the rock above it, where it could begin to run. */
    private static final int LAVA = 9, LAVA_ABOVE = 16, UNDER = 4, STEP = 3, ROOF = 126;
    private static final int REACH = 96, GRID = 6, LAYER = 5, PER_TICK = 6, MOST = 24;
    /** From here up the portal hardly ever leads into a cave. A lower place is only for when there is no such one. */
    public static final int GOOD = 90;

    /** Blazes shoot from one that is this far below, and come up. */
    private static final int FORTRESS = (int) Danger.BLAZE;

    private final int below;
    private final List<Cell> found = new ArrayList<>();
    private int cx, cz, at = -1, rounds;

    /** @param below free blocks under it, for tries that fail */
    public SkySites(int below) { this.below = below; }

    /** For what somebody has built, or a fortress. Not beside that. */
    void built(Predicate<Cell> facts) { this.facts = facts; }
    private Predicate<Cell> facts = c -> false;

    /** Best first. */
    public List<Cell> found() { return found; }
    /** How often everything around has been looked at. */
    public int rounds() { return rounds; }

    public void restart() {
        found.clear();
        at = -1;
        rounds = 0;
    }

    public void look(Blocks b, double x, double z) {
        if (at < 0) {
            cx = Math.floorDiv((int) Math.floor(x), GRID) * GRID;
            cz = Math.floorDiv((int) Math.floor(z), GRID) * GRID;
            at = 0;
            found.removeIf(c -> Math.hypot(c.x() - x, c.z() - z) > REACH + GRID || !good(b, c));
        }
        int side = 2 * (REACH / GRID) + 1;
        for (int i = 0; i < PER_TICK; i++, at++) {
            if (at >= side * side) {
                at = -1;
                rounds++;
                return;
            }
            int n = at * 101 % (side * side);
            column(b, cx + (n % side - side / 2) * GRID, cz + (n / side - side / 2) * GRID);
        }
    }

    private void column(Blocks b, int x, int z) {
        Cell best = null;
        for (int y = HIGHEST; y >= LOWEST; y -= LAYER) {
            Cell c = new Cell(x, y, z);
            if ((best == null || cost(c) < cost(best)) && good(b, c)) best = c;
        }
        if (best == null || found.contains(best) || NetherSites.built(facts, best, FORTRESS)) return;
        found.add(best);
        // So many blocks further away are as bad as one block of height: all of them together less than from the best to the worst good one.
        found.sort(Comparator.comparingDouble(f -> cost(f) + Math.hypot(f.x() - cx, f.z() - cz) / 12));
        if (found.size() > MOST) found.removeLast();
    }

    /** The game takes the way out that is nearest to this height, and on land the free places high up are under the sky. */
    private static int cost(Cell c) { return HIGHEST - c.y(); }

    boolean good(Blocks b, Cell c) {
        // From the edges, where most of them are ruled out.
        for (int y = c.y() + ABOVE; y >= c.y() - below; y--) for (int dx = -WIDE; dx <= WIDE; dx++) for (int dz = -WIDE; dz <= WIDE; dz++)
            if (round(dx, dz) && b.at(c.x() + dx, y, c.z() + dz) != Kind.AIR) return false;
        for (int y = c.y() - below - UNDER; y <= c.y() + LAVA_ABOVE; y++) for (int dx = -LAVA; dx <= LAVA; dx += STEP) for (int dz = -LAVA; dz <= LAVA; dz += STEP) {
            Kind k = b.at(c.x() + dx, y, c.z() + dz);
            if (k == Kind.LAVA || k == Kind.FIRE || k == Kind.UNKNOWN) return false;
        }
        for (int dx = -WIDE; dx <= WIDE; dx++) for (int dz = -WIDE; dz <= WIDE; dz++) for (int y = c.y() + ABOVE; y < ROOF && round(dx, dz); y++)
            if (b.at(c.x() + dx, y, c.z() + dz) == Kind.LAVA) return false;
        return true;
    }

    private static boolean round(int dx, int dz) { return dx * dx + dz * dz <= WIDE * WIDE + 1; }
}
