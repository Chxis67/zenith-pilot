package dev.chxis.zenithpilot.search;

/**
 * Where the trail of another player goes through a strip of land we have seen. In chunks.
 * @param x     the middle of what we see of it, as z
 * @param dx    the way it runs, as dz. It has no front, so the other way is just as right
 * @param slack how far off the direction may be, in radians. A short piece says little
 * @param ahead how far from the middle it leaves what we have seen in this direction, or NaN when it doesn't
 * @param back  the same the other way
 */
record Crossing(double x, double z, double dx, double dz, double slack, int wide, double ahead, double back) {
    boolean open(int side) { return !Double.isNaN(side == 0 ? ahead : back); }
    /** The way out on this side, 0 is ahead and 1 is back. */
    double outX(int side) { return side == 0 ? dx : -dx; }
    double outZ(int side) { return side == 0 ? dz : -dz; }
    double endX(int side) { return x + outX(side) * (side == 0 ? ahead : back); }
    double endZ(int side) { return z + outZ(side) * (side == 0 ? ahead : back); }
}
