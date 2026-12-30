package dev.chxis.zenithpilot.ground;

/** A side of a block, in the order the game counts them. */
public enum Side {
    DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1), WEST(-1, 0, 0), EAST(1, 0, 0);

    static final Side[] FLAT = {NORTH, SOUTH, WEST, EAST};

    public final int x, y, z;

    Side(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    Side opposite() { return values()[ordinal() ^ 1]; }
}
