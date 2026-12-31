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
    private static final int REACH = 186, GRID = 6, LAYER = 5, PER_TICK = 48, MOST = 32;
    /** So far around it has seen all of it when {@link #complete}, but for land further away than LOADED that doesn't come. */
    private static final int INNER = 150, LOADED = 64;
    /** Every column, the nearest first. */
    private static final int[][] COLUMNS = columns();
    /** From here up the portal hardly ever leads into a cave. A lower place is only for when there is no such one. */
    public static final int GOOD = 90;

    /** Blazes shoot from one that is this far below, and come up. */
    private static final int FORTRESS = (int) Danger.BLAZE;

    private final int below;
    private final List<Cell> found = new ArrayList<>();
    private int cx, cz, at = -1, rounds;
    private boolean gaps, complete;
    /** Columns that weren't there, this time and the time before. */
    private int missing, before = Integer.MAX_VALUE;

    /** @param below free blocks under it, for tries that fail */
    public SkySites(int below) { this.below = below; }

    /** For what it only passes, with the same free space below as where it goes down. */
    public static SkySites onTheWay(Predicate<Cell> built) {
        var s = new SkySites(SkyDown.BELOW);
        s.built(built);
        return s;
    }

    /** For what somebody has built, or a fortress. Not beside that. */
    void built(Predicate<Cell> facts) { this.facts = facts; }
    private Predicate<Cell> facts = c -> false;

    /** Best first. */
    public List<Cell> found() { return found; }
    /** How often everything around has been looked at. */
    public int rounds() { return rounds; }
    /** Whether it has seen all of the land around, so that waiting doesn't bring more. */
    public boolean complete() { return complete; }

    public void restart() {
        found.clear();
        at = -1;
        rounds = 0;
        complete = false;
        before = Integer.MAX_VALUE;
    }

    public void look(Blocks b, double x, double z) {
        if (at < 0) {
            cx = Math.floorDiv((int) Math.floor(x), GRID) * GRID;
            cz = Math.floorDiv((int) Math.floor(z), GRID) * GRID;
            at = 0;
            gaps = false;
            missing = 0;
            found.removeIf(c -> Math.hypot(c.x() - x, c.z() - z) > REACH + GRID || !good(b, c));
        }
        for (int i = 0; i < PER_TICK; i++, at++) {
            if (at == inner) {
                // As long as more of it comes it is worth waiting for the rest.
                complete = !gaps && (missing == 0 || missing >= before);
                before = missing;
            }
            if (at >= COLUMNS.length) {
                at = -1;
                rounds++;
                return;
            }
            column(b, cx + COLUMNS[at][0], cz + COLUMNS[at][1]);
        }
    }

    private static int inner;
    private static int[][] columns() {
        List<int[]> all = new ArrayList<>();
        for (int x = -REACH; x <= REACH; x += GRID) for (int z = -REACH; z <= REACH; z += GRID) if (x * x + z * z <= REACH * REACH) all.add(new int[]{x, z});
        all.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        inner = (int) all.stream().filter(c -> c[0] * c[0] + c[1] * c[1] <= INNER * INNER).count();
        return all.toArray(int[][]::new);
    }

    private void column(Blocks b, int x, int z) {
        if (b.at(x, HIGHEST, z) == Kind.UNKNOWN) {
            missing++;
            gaps |= Math.max(Math.abs(x - cx), Math.abs(z - cz)) <= LOADED;
            return;
        }
        Cell best = null;
        for (int y = HIGHEST; y >= LOWEST; y -= LAYER) {
            Cell c = new Cell(x, y, z);
            if ((best == null || cost(c) < cost(best)) && good(b, c)) best = c;
        }
        if (best == null || found.contains(best) || NetherSites.built(facts, best, FORTRESS)) return;
        found.add(best);
        // So many blocks further away are as bad as one block of height.
        found.sort(Comparator.comparingDouble(f -> cost(f) + Math.hypot(f.x() - cx, f.z() - cz) / FURTHER));
        if (found.size() > MOST) found.removeLast();
    }

    /** The game takes the way out that is nearest to this height, and on land the free places high up are under the sky. */
    private static int cost(Cell c) { return HIGHEST - c.y(); }
    private static final int FURTHER = 4;

    /** The same for a place that isn't one of those it found. */
    boolean fine(Blocks b, Cell c) { return good(b, c) && !NetherSites.built(facts, c, FORTRESS); }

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
