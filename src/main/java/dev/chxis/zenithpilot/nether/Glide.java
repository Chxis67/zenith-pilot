package dev.chxis.zenithpilot.nether;

/** Where a gliding player is and how fast, moved on tick by tick as the game does it. */
final class Glide {
    /** A direction to look in, with what the game needs of it. */
    static final class Look {
        float yaw, pitch;
        double x, y, z;
        private double flat, lift, up;

        Look at(double yaw, double pitch) {
            this.yaw = (float) yaw;
            this.pitch = (float) pitch;
            double a = Math.toRadians(-this.yaw), p = Math.toRadians(this.pitch);
            flat = Math.cos(p);
            up = -Math.sin(p);
            lift = flat * flat;
            x = Math.sin(a) * flat;
            y = up;
            z = Math.cos(a) * flat;
            return this;
        }
    }

    /** A player this slow in one direction stands still in it. */
    private static final double STILL = 0.003;
    private static final double GRAVITY = 0.08, DRAG = 0.99, DRAG_Y = 0.98;

    double x, y, z, vx, vy, vz;

    Glide set(double x, double y, double z, double vx, double vy, double vz) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        return this;
    }

    Glide set(Glide o) { return set(o.x, o.y, o.z, o.vx, o.vy, o.vz); }

    double speed() { return Math.sqrt(vx * vx + vy * vy + vz * vz); }
    double yaw() { return Math.toDegrees(Math.atan2(-vx, vz)); }

    /** One tick without a rocket. Hitting something isn't looked at. */
    void step(Look look) {
        if (Math.abs(vx) < STILL) vx = 0;
        if (Math.abs(vy) < STILL) vy = 0;
        if (Math.abs(vz) < STILL) vz = 0;
        double fast = Math.sqrt(vx * vx + vz * vz), flat = look.flat;
        vy += GRAVITY * (-1 + look.lift * 0.75);
        if (flat > 1e-9) {
            double lx = look.x / flat, lz = look.z / flat;
            if (vy < 0) {
                double lift = vy * -0.1 * look.lift;
                vx += lx * lift;
                vy += lift;
                vz += lz * lift;
            }
            if (look.up > 0) {
                double climb = fast * look.up * 0.04;
                vx -= lx * climb;
                vy += climb * 3.2;
                vz -= lz * climb;
            }
            vx += (lx * fast - vx) * 0.1;
            vz += (lz * fast - vz) * 0.1;
        }
        vx *= DRAG;
        vy *= DRAG_Y;
        vz *= DRAG;
        x += vx;
        y += vy;
        z += vz;
    }

    /** What a burning rocket adds after each tick. */
    void push(Look look) {
        vx += look.x * 0.1 + (look.x * 1.5 - vx) * 0.5;
        vy += look.y * 0.1 + (look.y * 1.5 - vy) * 0.5;
        vz += look.z * 0.1 + (look.z * 1.5 - vz) * 0.5;
    }
}
