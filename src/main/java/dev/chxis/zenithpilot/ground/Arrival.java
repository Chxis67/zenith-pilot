package dev.chxis.zenithpilot.ground;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Whether the other side of a portal is a place to go on from, and where to stand for that. */
public final class Arrival {
    /** COMPANY may go away by itself. CAVE is bad too, but there may be a way up from it. */
    public enum How { GOOD, BAD, CAVE, COMPANY, UNKNOWN }

    /**
     * @param out   where to stand for taking off, or when it isn't good, for a moment before going back in. Null without such a place
     * @param start where there would be room to take off although it isn't good, for when there is no way back, or null
     * @param sea   whether it is somewhere under the sea. Then the next place has to be far from there
     * @param soon  whether the portal is out and lava can run in where it stands, so that nothing is left to wait for
     */
    public record Verdict(How how, Cell out, String why, Cell start, boolean sea, boolean soon) {
        public Verdict(How how, Cell out, String why, Cell start, boolean sea) { this(how, out, why, start, sea, false); }
        public Verdict(How how, Cell out, String why, Cell start) { this(how, out, why, start, false); }
        public Verdict(How how, Cell out, String why) { this(how, out, why, null); }
    }

    private static final int STEPS = 20, HURTS = 2, LOOK = 6, BUILT = 40, MOB = 16;
    /** Free blocks around that a take-off in the nether needs. The flyer finds its own way from there. */
    private static final int ROOM = 160, ROOM_REACH = 7, HEAD = 4;
    private static final int AWAY = 4;

    private Arrival() { }

    /**
     * @param feet  where it stands, mostly in the portal
     * @param sky   whether it has to be under the open sky, as in the overworld
     * @param mobs  that can see it
     * @param built whether people or the game built that block, other than the portal
     */
    public static Verdict judge(Blocks b, Cell feet, boolean sky, List<Site.Thing> mobs, Predicate<Cell> built) { return judge(b, feet, sky, mobs, built, c -> open(b, c)); }

    /** @param runway whether it can take off from there under the open sky, so that it doesn't step out below a tree */
    public static Verdict judge(Blocks b, Cell feet, boolean sky, List<Site.Thing> mobs, Predicate<Cell> built, Predicate<Cell> runway) {
        for (int dx = -LOOK; dx <= LOOK; dx += LOOK) for (int dz = -LOOK; dz <= LOOK; dz += LOOK)
            if (b.at(feet.add(dx, 0, dz)) == Kind.UNKNOWN) return new Verdict(How.UNKNOWN, null, "the world isn't loaded");
        for (Site.Thing m : mobs) if (Math.hypot(Math.hypot(m.x() - feet.middleX(), m.z() - feet.middleZ()), m.y() - feet.y()) < MOB) return new Verdict(How.COMPANY, aside(b, feet), "something dangerous is near");
        if (!sky) {
            int n = 0;
            for (int dx = -LOOK; dx <= LOOK; dx++) for (int dz = -LOOK; dz <= LOOK; dz++) for (int dy = -2; dy <= LOOK; dy++)
                if (built.test(feet.add(dx, dy, dz)) && ++n >= BUILT) return bad(b, feet, "something is built here");
        }
        List<Cell> ways = Walk.around(b, Walk.exits(b, feet), STEPS);
        if (ways.isEmpty()) return bad(b, feet, "the portal is closed in");
        boolean hurts = false;
        // The nearest one, but where lava is on its way the one that it reaches last.
        Cell out = null;
        int most = -1;
        for (Cell c : ways) {
            if (hurts(b, c, HURTS)) {
                hurts = true;
                continue;
            }
            int dry = dry(b, c);
            if (dry <= most || !(sky ? runway.test(c) : roomy(b, c))) continue;
            out = c;
            most = dry;
            if (dry == FAR) break;
        }
        if (out != null) return new Verdict(How.GOOD, out, "");
        Cell aside = aside(b, feet);
        if (sky && aside != null && !hurts(b, aside, 1)) return new Verdict(How.CAVE, aside, sea(b, feet) ? "it came out in a cave under the sea" : "it came out in a cave", null, sea(b, feet));
        return bad(b, feet, hurts ? "lava or fire is at the portal" : sky ? "it came out in a cave" : "there is no room to take off", sky && sea(b, feet));
    }

    /** The nearest place in the nether that can be walked to from there and has room for a take-off, or null. */
    static Cell start(Blocks b, Cell from) {
        for (Cell c : Walk.around(b, List.of(from), STEPS)) if (!hurts(b, c, HURTS) && roomy(b, c)) return c;
        return null;
    }

    /** Whether most of what is above around there is water, also below ice. */
    private static boolean sea(Blocks b, Cell feet) {
        int wet = 0;
        for (int dx = -LOOK; dx <= LOOK; dx += LOOK) for (int dz = -LOOK; dz <= LOOK; dz += LOOK) {
            int x = feet.x() + dx, z = feet.z() + dz, y = b.top(x, z) - 1;
            while (y > feet.y() && b.at(x, y, z) == Kind.ICE) y--;
            if (y > feet.y() && b.at(x, y, z) == Kind.WATER) wet++;
        }
        return wet >= 5;
    }

    private static Verdict bad(Blocks b, Cell feet, String why) { return bad(b, feet, why, false); }
    private static Verdict bad(Blocks b, Cell feet, String why, boolean sea) {
        Cell start = null, second = null;
        for (Cell c : Walk.around(b, Walk.exits(b, feet), STEPS)) {
            if (!roomy(b, c)) continue;
            if (start == null && !hurts(b, c, 1)) start = c;
            if (second == null && !flows(b, c)) second = c;
        }
        // With the lava only below, on a block that it has put into it.
        return new Verdict(How.BAD, aside(b, feet), why, start != null ? start : second, sea, b.at(feet) != Kind.PORTAL && flows(b, feet));
    }

    /** Right beside the portal, for a moment. Lava level with the floor next to it is fine when there is nothing better, and so is a wall of magma. */
    public static Cell aside(Blocks b, Cell feet) {
        Cell best = null, second = null;
        int most = -1, more = -1;
        List<Cell> exits = Walk.exits(b, feet), ways = b.at(feet) == Kind.PORTAL ? exits : new ArrayList<>(Walk.around(b, exits, 1));
        if (b.at(feet) != Kind.PORTAL && dry(b, feet) < FAR) for (Side s : Side.FLAT) if (b.at(feet.to(s)) == Kind.PORTAL) ways.addAll(Walk.exits(b, feet.to(s)));
        // A portal that went out has nobody standing in it any more, but the ways out are the same. Lava that comes from one side is slower than the way through to the other.
        for (Cell c : ways) {
            int far = dry(b, c);
            if (far > most && !hurts(b, c, 1)) {
                best = c;
                most = far;
            }
            if (far > more && !flows(b, c)) {
                second = c;
                more = far;
            }
        }
        return best != null ? best : second;
    }

    private static final int FAR = 6;

    /** Blocks that lava or fire still has to go to get there, up to some. It can't go through a portal or its frame. */
    static int dry(Blocks b, Cell c) {
        Set<Cell> seen = new HashSet<>(List.of(c, c.up(1)));
        List<Cell> edge = List.copyOf(seen);
        for (int far = 0; far < FAR; far++) {
            List<Cell> next = new ArrayList<>();
            for (Cell e : edge) {
                if (hot(b.at(e))) return far;
                if (b.at(e).full() || b.at(e) == Kind.PORTAL) continue;
                for (Side s : Side.FLAT) if (seen.add(e.to(s))) next.add(e.to(s));
                // It falls by itself.
                if (e.y() < c.y() + 2 && seen.add(e.up(1))) next.add(e.up(1));
            }
            edge = next;
        }
        return FAR;
    }

    private static boolean hot(Kind k) { return k == Kind.LAVA || k == Kind.FIRE; }

    private static boolean flows(Blocks b, Cell c) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int up = 0; up <= 2; up++) {
            Kind k = b.at(c.add(dx, up, dz));
            if (k == Kind.LAVA || k == Kind.FIRE) return true;
        }
        return false;
    }

    private static boolean hurts(Blocks b, Cell c, int reach) {
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) for (int dy = -1; dy <= reach + 1; dy++) {
            Kind k = b.at(c.add(dx, dy, dz));
            // Magma beside it only hurts whoever steps on it.
            if (k == Kind.LAVA || k == Kind.FIRE || k == Kind.HARM && dy >= 0 && Math.abs(dx) + Math.abs(dz) < 2) return true;
        }
        return false;
    }

    /** Nothing above it, and nothing high to one side. On a platform there is no place away from the portal. */
    private static boolean open(Blocks b, Cell c) {
        if (!lower(b, c, 0, 0, c.y())) return false;
        for (Side s : Side.FLAT) {
            boolean free = true;
            for (int d = 1; d <= AWAY && free; d++) for (int w = -1; w <= 1 && free; w++) free = lower(b, c, s.x * d + s.z * w, s.z * d + s.x * w, c.y() + 1);
            if (free) return true;
        }
        return false;
    }

    private static boolean lower(Blocks b, Cell c, int dx, int dz, int y) {
        Cell top = Site.surface(b, c.x() + dx, c.z() + dz);
        return top != null && top.y() <= y;
    }

    private static boolean roomy(Blocks b, Cell c) {
        for (int up = 0; up < HEAD; up++) if (!b.at(c.up(up)).free()) return false;
        return Walk.space(b, c.up(2), ROOM_REACH, ROOM) >= ROOM;
    }
}
