package dev.chxis.zenithpilot.fly;

/**
 * Minecraft looks sines up in a table with 65536 steps, but Zenith's bot calculates them. The difference makes an
 * anti-cheat expect a slightly different speed, so only use directions where both give the same.
 */
final class Yaw {
    private static final double STEPS = 65536 / 360.0;
    private static final float RADIANS = (float) (Math.PI / 180), SCALE = 10430.378f, QUARTER = 16384;
    private static final int TRIES = 6, NEAR = 7;

    private Yaw() { }

    /** A close one, mostly within 0.003 degrees. The bot turns there from another direction. */
    static float exact(float yaw, float from) {
        long closest = Math.round(-yaw * STEPS);
        for (int n = 0; n < NEAR; n++) {
            long step = closest + (n % 2 == 0 ? n / 2 : -(n + 1) / 2);
            float up = (float) (-step / STEPS), down = up;
            for (int i = 0; i < TRIES; i++) {
                if (fits(from + (up - from), step)) return up;
                if (fits(from + (down - from), step)) return down;
                up = Math.nextUp(up);
                down = Math.nextDown(down);
            }
        }
        return yaw;
    }

    private static boolean fits(float yaw, long step) {
        float r = -yaw * RADIANS * SCALE;
        return ((int) r - step & 0xFFFF) == 0 && ((int) (r + QUARTER) - step - (int) QUARTER & 0xFFFF) == 0;
    }
}
