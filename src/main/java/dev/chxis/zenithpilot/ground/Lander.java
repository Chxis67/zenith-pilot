package dev.chxis.zenithpilot.ground;

/**
 * Glides to a point and spirals down onto it. High up it dives in wide, calm turns. For the last blocks it levels out and
 * turns tighter, which gives a slow, nearly vertical descent (about 3 blocks per second) without fall damage.
 */
public final class Lander {
    /** This close to the target it may dive. Further out it stays above whatever is in between. */
    static final double NEAR = 12;
    private static final double LEVEL_OUT = 9, TURN_TIGHTER = 18, SLOW_SINK = 0.15, FAST_SINK = 1.8;
    private static final double TURN_HIGH = 8, TURN_LOW = 18, TILT = 6, MAX_PITCH = 60;

    public record Look(float yaw, float pitch) { }

    private Lander() { }

    /**
     * @param dx,dz     target minus position
     * @param height    blocks above the target
     * @param vx,vy,vz  current speed in blocks per tick
     * @param yaw,pitch where the player looks now
     */
    static Look look(double dx, double dz, double height, double vx, double vy, double vz, float yaw, float pitch) {
        // Where we'd drift to if we stopped steering counts as already there, so it brakes in time.
        double want = Math.toDegrees(Math.atan2(-(dx - 6 * vx), dz - 6 * vz));
        double spare = height - (Math.hypot(dx, dz) < NEAR ? LEVEL_OUT : 45 + 0.25 * Math.hypot(dx, dz));
        double sink = clamp(SLOW_SINK + 0.1 * spare, SLOW_SINK, FAST_SINK);
        double wantPitch = spare <= 0 ? 0 : clamp((vy + sink) * 80, 0, MAX_PITCH);
        double turn = height > TURN_TIGHTER ? TURN_HIGH : TURN_LOW;
        return new Look((float) (yaw + clamp(wrap(want - yaw), -turn, turn)), (float) (pitch + clamp(wantPitch - pitch, -TILT, TILT)));
    }

    private static double wrap(double degrees) { return degrees - 360 * Math.floor((degrees + 180) / 360); }
    private static double clamp(double v, double min, double max) { return Math.max(min, Math.min(max, v)); }
}
