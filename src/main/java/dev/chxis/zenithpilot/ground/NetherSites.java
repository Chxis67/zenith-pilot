package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Looks for places in the nether to land and build on, a bit at a time while the account circles. The height carries over to
 * the overworld, so the good ones are where the ground is there. Lower down comes out in a cave more often.
 */
public final class NetherSites {
    private static final int REACH = 56, PER_TICK = 24, MOST = 8;
    private static final int LOW = 70, HIGH = 100, LOWEST = 45, HIGHEST = 112;
    private static final int ROOM = 10, LAVA = 4;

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

    public void look(Blocks b, double x, double z) {
        if (at < 0) {
            cx = (int) Math.floor(x);
            cz = (int) Math.floor(z);
            at = 0;
            found.removeIf(c -> Math.hypot(c.x() - x, c.z() - z) > REACH || !good(b, c));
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
            column(b, cx - REACH + n % wide * 2, cz - REACH + n / wide * 2);
        }
    }

    private void column(Blocks b, int x, int z) {
        for (int y = HIGHEST, free = 0; y >= LOWEST; y--) {
            Kind k = b.at(x, y, z);
            if (k == Kind.UNKNOWN) return;
            if (k == Kind.AIR) {
                free++;
                continue;
            }
            Cell c = new Cell(x, y + 1, z);
            if (free >= ROOM && !found.contains(c) && good(b, c)) {
                found.add(c);
                found.sort(Comparator.comparingInt(NetherSites::cost));
                if (found.size() > MOST) found.removeLast();
            }
            free = 0;
        }
    }

    private static int cost(Cell c) { return c.y() < LOW ? LOW - c.y() : Math.max(0, c.y() - HIGH); }

    static boolean good(Blocks b, Cell feet) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Kind under = b.at(feet.add(dx, -1, dz));
            if (under != Kind.GROUND && under != Kind.BLOCK) return false;
            for (int up = 0; up < ROOM; up++) if (!b.at(feet.add(dx, up, dz)).free()) return false;
        }
        for (int dx = -LAVA; dx <= LAVA; dx++) for (int dz = -LAVA; dz <= LAVA; dz++) for (int dy = -2; dy <= ROOM; dy++) {
            Kind k = b.at(feet.add(dx, dy, dz));
            if (k == Kind.LAVA || k == Kind.FIRE || k == Kind.HARM) return false;
        }
        return Frame.near(b, feet, Frame.REACH) != null;
    }
}
