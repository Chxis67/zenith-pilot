package dev.chxis.zenithpilot.fly;

/**
 * Minecraft looks sines up in a table with 65536 steps, but Zenith's bot calculates them. The difference makes an
 * anti-cheat expect a slightly different speed, so only use directions where both give the same.
 */
final class Yaw {
    private static final double STEPS = 65536 / 360.0;
    private static final float RADIANS = (float) (Math.PI / 180), SCALE = 10430.378f, QUARTER = 16384;
    private static final int TRIES = 40;

    private Yaw() { }

    /** The closest such direction, at most 0.003 degrees away. The bot turns there from another one. */
    static float exact(float yaw, float from) {
        long step = Math.round(-yaw * STEPS);
        float up = (float) (-step / STEPS), down = up;
        for (int i = 0; i < TRIES; i++) {
            if (fits(from + (up - from), step)) return up;
            if (fits(from + (down - from), step)) return down;
            up = Math.nextUp(up);
            down = Math.nextDown(down);
        }
        return yaw;
    }

    private static boolean fits(float yaw, long step) {
        float r = -yaw * RADIANS * SCALE;
        return ((int) r - step & 0xFFFF) == 0 && ((int) (r + QUARTER) - step - (int) QUARTER & 0xFFFF) == 0;
    }
}
