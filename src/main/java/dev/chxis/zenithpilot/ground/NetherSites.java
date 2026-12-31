package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Looks for places in the nether to land and build on, a bit at a time while the account circles. The height carries over to
 * the overworld, and the server takes the place nearest to that. So higher is better: lower down it is a cave more often. Of 39
 * places on land, half of them mountains, that were 18 from Y 60, 13 from 80, 7 from 100 and 1 from 115.
 */
public final class NetherSites {
    private static final int REACH = 56, PER_TICK = 60, MOST = 12, SAME = 10;
    private static final int HIGH = 110, LOWEST = 45, HIGHEST = 112;
    /** Below this the ground of the overworld is hardly ever the nearest place. */
    private static final int ENOUGH = 64;
    private static final int ROOM = 10, LAVA = 4;
    /** Blocks around where nobody may have built anything, looked at every second one. Fortress bridges are flat, high up and free above, and full of blazes. */
    private static final int BUILT = 8, BUILT_DOWN = 4, BUILT_UP = 6, FEW = 2;
    /** Blocks of height that a forest is worth. No ghasts come into being there. */
    private static final int FOREST = 8;

    /** What only the game knows about a block. */
    public interface Facts {
        /** Of a fortress, a bastion or a base. */
        boolean built(Cell c);
        /** The ground of a crimson or warped forest. */
        boolean forest(Cell c);
    }
    public static final Facts NONE = new Facts() {
        @Override public boolean built(Cell c) { return false; }
        @Override public boolean forest(Cell c) { return false; }
    };

    private final Facts facts;
    private final Map<Cell, Integer> costs = new HashMap<>();

    public NetherSites() { this(NONE); }
    public NetherSites(Facts facts) { this.facts = facts; }

    private final List<Cell> found = new ArrayList<>();
    private int cx, cz, at = -1, rounds;

    /** Best first. */
    public List<Cell> found() { return found; }
    /** How often everything around has been looked at. */
    public int rounds() { return rounds; }

    public void restart() {
        found.clear();
        at = -1;
        rounds = 0;
    }

    /** @param low whether low places will do as well */
    public void look(Blocks b, double x, double z, boolean low) { look(b, x, z, low, true); }

    /** @param frame whether a portal has to fit there */
    public void look(Blocks b, double x, double z, boolean low, boolean frame) {
        int lowest = low ? LOWEST : ENOUGH;
        if (at < 0) {
            cx = (int) Math.floor(x);
            cz = (int) Math.floor(z);
            at = 0;
            found.removeIf(c -> Math.hypot(c.x() - x, c.z() - z) > REACH || !good(b, c, frame));
            costs.keySet().retainAll(found);
        }
        int wide = REACH + 1;
        for (int i = 0; i < PER_TICK; i++, at++) {
            if (at >= wide * wide) {
                at = -1;
                rounds++;
                return;
            }
            // Every second column, in an order that jumps around, so that the first ones aren't all in one corner.
            int n = (int) ((long) at * 1009 % ((long) wide * wide));
            column(b, frame, lowest, cx - REACH + n % wide * 2, cz - REACH + n / wide * 2);
        }
    }

    private void column(Blocks b, boolean frame, int lowest, int x, int z) {
        for (int y = HIGHEST, free = 0; y >= lowest; y--) {
            Kind k = b.at(x, y, z);
            if (k == Kind.UNKNOWN) return;
            if (k == Kind.AIR) {
                free++;
                continue;
            }
            Cell c = new Cell(x, y + 1, z);
            if (free >= ROOM && !found.contains(c) && good(b, c, frame) && !built(c)) {
                costs.put(c, Math.max(0, HIGH - c.y()) + (facts.forest(c.up(-1)) ? 0 : FOREST));
                // One for each spot, so that they don't all have the same thing in the way.
                if (found.stream().anyMatch(o -> o.distance(c) < SAME && cost(o) <= cost(c))) {
                    free = 0;
                    continue;
                }
                found.removeIf(o -> o.distance(c) < SAME);
                found.add(c);
                found.sort(Comparator.comparingInt(this::cost));
                if (found.size() > MOST) found.removeLast();
            }
            free = 0;
        }
    }

    private int cost(Cell c) { return costs.getOrDefault(c, Math.max(0, HIGH - c.y()) + FOREST); }

    private boolean built(Cell c) { return built(facts::built, c, BUILT_DOWN); }

    static boolean built(Predicate<Cell> facts, Cell c, int down) {
        int n = 0;
        for (int dx = -BUILT; dx <= BUILT; dx += 2) for (int dz = -BUILT; dz <= BUILT; dz += 2) for (int dy = -down; dy <= BUILT_UP; dy++)
            if (facts.test(c.add(dx, dy, dz)) && ++n > FEW) return true;
        return false;
    }

    /** Whether it can still land there. */
    public static boolean good(Blocks b, Cell feet, boolean frame) {
        int built = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Kind under = b.at(feet.add(dx, -1, dz));
            // A whole floor of what doesn't grow there is a fortress, with its monsters, or somebody's.
            if (under == Kind.BLOCK && ++built == 9) return false;
            if (under != Kind.GROUND && under != Kind.BLOCK) return false;
            for (int up = 0; up < ROOM; up++) if (!b.at(feet.add(dx, up, dz)).free()) return false;
        }
        for (int dx = -LAVA; dx <= LAVA; dx++) for (int dz = -LAVA; dz <= LAVA; dz++) for (int dy = -2; dy <= ROOM; dy++) {
            Kind k = b.at(feet.add(dx, dy, dz));
            if (k == Kind.LAVA || k == Kind.FIRE || k == Kind.HARM) return false;
        }
        return !frame || Frame.near(b, feet, Frame.REACH) != null;
    }
}
