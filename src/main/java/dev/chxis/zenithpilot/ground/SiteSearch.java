package dev.chxis.zenithpilot.ground;

import java.util.List;
import java.util.function.Predicate;

/** Looks for a landing place a bit at a time while the account flies on, and starts over around where it has got to. */
public final class SiteSearch {
    private static final int REACH = 112, STEP = 3;
    /** Places looked at in one tick, and how many of them with everything around, which takes long. */
    private static final int PER_TICK = 60, AROUND = 3;
    /** So that the way down has room for turning and getting slow. */
    static final int ROOM = 90;

    private int cx, cz, ring, side, at;
    private boolean started;

    public void restart() { started = false; }

    /**
     * @param ahead   where it will be in a second or two, since turning round costs speed
     * @param allowed for what only the game knows, such as old portals. Asked last.
     * @return a good place, or null when none has been found yet
     */
    public Cell look(Blocks b, double aheadX, double aheadZ, double y, List<Site.Thing> mobs, Predicate<Cell> allowed) {
        if (!started) {
            cx = (int) Math.floor(aheadX);
            cz = (int) Math.floor(aheadZ);
            ring = side = at = 0;
            started = true;
        }
        int looked = 0;
        for (int i = 0; i < PER_TICK; i++) {
            int r = ring * STEP, d = -r + at * STEP;
            int x = cx + (side == 0 ? d : side == 1 ? r : side == 2 ? -d : -r), z = cz + (side == 0 ? -r : side == 1 ? d : side == 2 ? r : -d);
            next();
            Cell c = Site.surface(b, x, z);
            if (c != null && y - c.y() >= ROOM && Site.ground(b, c, mobs) == null) {
                if (Site.around(b, c) == null && allowed.test(c)) return c;
                if (++looked == AROUND) return null;
            }
            if (!started) return null;
        }
        return null;
    }

    private void next() {
        if (++at < 2 * ring) return;
        at = 0;
        if (++side < 4 && ring > 0) return;
        side = 0;
        if (++ring * STEP > REACH) started = false;
    }
}
