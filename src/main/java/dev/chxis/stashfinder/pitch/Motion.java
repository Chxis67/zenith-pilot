package dev.chxis.stashfinder.pitch;

/** Speed of a player in the air, as Minecraft 1.21.11 changes it each tick. Straight ahead, in blocks per tick. */
final class Motion {
    double speed, vy;

    Motion(double speed, double vy) {
        this.speed = speed;
        this.vy = vy;
    }

    /** LivingEntity.updateFallFlyingMovement */
    void glide(double pitch) {
        double angle = Math.toRadians(pitch), cos = Math.cos(angle), flat = cos * cos, before = speed;
        vy += 0.08 * (-1 + flat * 0.75);
        if (vy < 0) {
            double push = vy * -0.1 * flat;
            speed += push;
            vy += push;
        }
        if (angle < 0) {
            double lift = before * -Math.sin(angle) * 0.04;
            speed -= lift;
            vy += lift * 3.2;
        }
        speed = Math.abs(speed + (before - speed) * 0.1) * 0.99;
        vy *= 0.98;
    }

    void fall() {
        speed *= 0.91;
        vy = (vy - 0.08) * 0.98;
    }

    double distance(double speed, double vy) { return Math.hypot(this.speed - speed, this.vy - vy); }
}
