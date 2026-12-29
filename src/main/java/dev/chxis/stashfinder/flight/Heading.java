package dev.chxis.stashfinder.flight;

/** The four flight directions, in clockwise order as seen on a map with north up. */
public enum Heading {
    NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);

    public final int dx;
    public final int dz;

    Heading(int dx, int dz) { this.dx = dx; this.dz = dz; }

    /** Heading after this many right turns (negative for left). */
    Heading turned(long rightTurns) { return values()[(int) Math.floorMod(ordinal() + rightTurns, 4L)]; }

    /** The heading closest to a Minecraft yaw (0 is south, 90 is west). */
    static Heading ofYaw(float yaw) { return SOUTH.turned(Math.round(yaw / 90.0)); }
}
