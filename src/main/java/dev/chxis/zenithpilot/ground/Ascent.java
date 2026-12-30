package dev.chxis.zenithpilot.ground;

/**
 * Taking off with few rockets: they only bring the account so far above the ground that Pitch40 has room to climb on by
 * itself, which is slow but free.
 */
public final class Ascent {
    /** What Pitch40 needs below it is about 67. */
    public static final int ROOM = 100;
    public static final int ROCKETS = 6;
    /** With less than this below it, it goes up with rockets again: after a cut in a take-off, or when there is a hill. */
    private static final int TOO_LOW = 50;
    private static final int[] SOON = {0, 20, 40, 60};

    private Ascent() { }

    /**
     * @param room  blocks above the ground
     * @param speed up or down, in blocks per tick
     * @param used  rockets since it left the ground
     */
    public static boolean highEnough(double room, double speed, int used, boolean pushed) {
        // Never in the middle of a rocket: what it still gives would be lost by looking down.
        return !pushed && room >= ROOM && (speed < 0.6 || room >= 2 * ROOM) || used >= ROCKETS && !pushed;
    }

    /** Whether the ground is too close, here or where it is in the next three seconds. Speeds are in blocks per tick. */
    public static boolean tooLow(Blocks blocks, double x, double y, double z, double vx, double vz) {
        for (int t : SOON) {
            Cell c = Site.surface(blocks, (int) Math.floor(x + vx * t), (int) Math.floor(z + vz * t));
            if (c != null && y - c.y() < TOO_LOW) return true;
        }
        return false;
    }
}
