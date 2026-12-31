package dev.chxis.zenithpilot.ground;

/** Which sides of blocks can be seen and clicked from somewhere, and where exactly to look for that. */
public final class Reach {
    /** The server allows 4.5 blocks. */
    static final double FAR = 4.4;
    /** For choosing one. It is looked for from the middle of a block, and it may stand a bit beside that. */
    private static final double SURE = FAR - Walk.MIDDLE;
    private static final double[] ACROSS = {0.5, 0.3, 0.7, 0.15, 0.85};
    private static final double HALF_WIDE = 0.3, TALL = 1.8;

    /** One point on one side of a block. */
    public record Spot(Cell on, Side side, double x, double y, double z) {
        float yaw(double ex, double ez) { return (float) Math.toDegrees(Math.atan2(-(x - ex), z - ez)); }
        float pitch(double ex, double ey, double ez) { return (float) Math.toDegrees(-Math.atan2(y - ey, Math.hypot(x - ex, z - ez))); }
    }

    private Reach() { }

    /** Where to click so that a block ends up in this cell, or null when no neighbour can be seen. */
    static Spot put(Blocks b, double ex, double ey, double ez, Cell cell) {
        Spot best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Side s : Side.values()) {
            Cell on = cell.to(s);
            if (!b.at(on).firm()) continue;
            Spot spot = side(b, ex, ey, ez, on, s.opposite());
            if (spot == null) continue;
            double d = distance(spot, ex, ey, ez);
            if (d < nearest) {
                nearest = d;
                best = spot;
            }
        }
        return best;
    }

    /** The middle of an empty place with nothing beside it, clicked on the side of the portal that looks at us. Null when something is in between. */
    static Spot air(Blocks b, double ex, double ey, double ez, Cell c, boolean alongX) {
        Side s = alongX ? ez > c.middleZ() ? Side.SOUTH : Side.NORTH : ex > c.middleX() ? Side.EAST : Side.WEST;
        Spot spot = new Spot(c, s, c.middleX(), c.y() + 0.5, c.middleZ());
        double d = distance(spot, ex, ey, ez);
        if (d > FAR || Math.abs(alongX ? ez - c.middleZ() : ex - c.middleX()) < 0.55) return null;
        Spot hit = ray(b, ex, ey, ez, spot.x - ex, spot.y - ey, spot.z - ez);
        return hit != null && distance(hit, ex, ey, ez) < d ? null : spot;
    }

    /** Any point of this block that can be seen, or null. */
    static Spot any(Blocks b, double ex, double ey, double ez, Cell on) {
        Spot best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Side s : Side.values()) {
            Spot spot = side(b, ex, ey, ez, on, s);
            if (spot == null || distance(spot, ex, ey, ez) >= nearest) continue;
            nearest = distance(spot, ex, ey, ez);
            best = spot;
        }
        return best;
    }

    /** The most central point that can be seen on this side of a block, or null. */
    static Spot side(Blocks b, double ex, double ey, double ez, Cell on, Side s) {
        double off = s.x * (ex - on.middleX()) + s.y * (ey - on.y() - 0.5) + s.z * (ez - on.middleZ());
        if (off < 0.55) return null; // it faces away, or nearly so
        for (int ring = 0; ring < ACROSS.length; ring += 2) for (int i = 0; i <= ring; i++) for (int j = 0; j <= ring; j++) {
            if (ring > 0 && i < ring - 1 && j < ring - 1) continue;
            double u = ACROSS[i], v = ACROSS[j];
            double x = on.x() + (s.x == 0 ? u : s.x > 0 ? 1 : 0), y = on.y() + (s.y == 0 ? s.x == 0 ? v : u : s.y > 0 ? 1 : 0), z = on.z() + (s.z == 0 ? v : s.z > 0 ? 1 : 0);
            Spot spot = new Spot(on, s, x, y, z);
            if (distance(spot, ex, ey, ez) > SURE) continue;
            Spot hit = ray(b, ex, ey, ez, x - ex, y - ey, z - ez);
            if (hit != null && hit.on.equals(on) && hit.side == s) return spot;
        }
        return null;
    }

    static double distance(Spot s, double ex, double ey, double ez) { return Math.sqrt((s.x - ex) * (s.x - ex) + (s.y - ey) * (s.y - ey) + (s.z - ez) * (s.z - ez)); }

    /** What is hit when looking this way. */
    static Spot looking(Blocks b, double ex, double ey, double ez, float yaw, float pitch) {
        double p = Math.toRadians(pitch), a = Math.toRadians(yaw);
        return ray(b, ex, ey, ez, -Math.sin(a) * Math.cos(p), -Math.sin(p), Math.cos(a) * Math.cos(p));
    }

    /** The first thing that isn't air within reach. Everything counts as a full block, which can only hide something. */
    static Spot ray(Blocks b, double ex, double ey, double ez, double dx, double dy, double dz) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= length;
        dy /= length;
        dz /= length;
        Cell c = Cell.at(ex, ey, ez);
        double t = 0;
        Side in = null;
        while (t <= FAR + 0.05) {
            if (in != null && b.at(c) != Kind.AIR) return new Spot(c, in, keep(ex + dx * t, c.x()), keep(ey + dy * t, c.y()), keep(ez + dz * t, c.z()));
            double tx = next(ex, dx, c.x()), ty = next(ey, dy, c.y()), tz = next(ez, dz, c.z());
            t = Math.min(tx, Math.min(ty, tz));
            in = t == ty ? dy > 0 ? Side.DOWN : Side.UP : t == tx ? dx > 0 ? Side.WEST : Side.EAST : dz > 0 ? Side.NORTH : Side.SOUTH;
            c = c.to(in.opposite());
        }
        return null;
    }

    private static double keep(double v, int cell) { return Math.max(cell, Math.min(cell + 1, v)); }

    private static double next(double from, double d, int cell) {
        return Math.abs(d) < 1e-9 ? Double.POSITIVE_INFINITY : ((d > 0 ? cell + 1 : cell) - from) / d;
    }

    /** Whether someone standing there is in the way of a block. */
    static boolean overlaps(Cell c, double x, double y, double z) {
        return x + HALF_WIDE > c.x() && x - HALF_WIDE < c.x() + 1 && z + HALF_WIDE > c.z() && z - HALF_WIDE < c.z() + 1 && y + TALL > c.y() && y < c.y() + 1;
    }
}
