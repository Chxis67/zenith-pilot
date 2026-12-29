package dev.chxis.stashfinder.flight;

import dev.chxis.stashfinder.core.Vec2;

/**
 * Steers along a pattern. A leg is finished by how far along it the player is, never by hitting a point,
 * so overshooting a corner can't cause circling.
 */
final class Navigator {
    /** Moving further than this while not steering (or in one tick) means flying back to where we were. */
    private static final double OFF_COURSE = 64;
    private static final double LINED_UP = 8;

    private final Pattern pattern;
    private long leg;
    private Vec2 spot;
    private double distance;
    private Vec2 last;
    private double speed = 2;
    /** Flying back to the lane, a little before the spot. */
    private boolean joining;
    /** On the lane again, but the spot is still ahead. */
    private boolean catchingUp;

    Navigator(Pattern pattern, long leg, Vec2 spot, double distance) {
        this.pattern = pattern;
        this.leg = leg;
        this.spot = spot;
        this.distance = distance;
    }

    /** A new pattern, for a player who may already have flown part of the first leg while the gap was measured. */
    static Navigator begin(Pattern p, Vec2 player) {
        double done = p.progress(0, player);
        boolean onFirstLeg = done > 0 && done < p.length(0) && player.distance(p.point(0, done)) < p.gap() / 4;
        boolean box = p.kind() == Pattern.Kind.BOX; // searched completely, so also what is behind the player
        if (onFirstLeg && !box) return new Navigator(p, 0, player, done);
        Navigator n = new Navigator(p, 0, p.start(), 0);
        // Flying in at an angle would miss the corner of the box.
        n.joining = box && player.distance(p.start()) > LINED_UP;
        return n;
    }

    Pattern pattern() { return pattern; }
    long leg() { return leg; }
    Vec2 spot() { return spot; }
    double distance() { return distance; }

    /** Call when not flying, so the way back is taken if the player ends up elsewhere. */
    void pause() { last = null; }

    /**
     * @param turnSpeed    degrees per tick
     * @param turnDistance blocks before a corner to start turning
     * @return the yaw for this tick
     */
    float steer(Vec2 pos, float yaw, double turnSpeed, double turnDistance) {
        double moved = last == null ? 0 : pos.distance(last);
        if (last == null || moved > OFF_COURSE) {
            if (pos.distance(spot) > OFF_COURSE) joining = true;
            moved = 0;
        } else {
            speed += (moved - speed) * 0.1;
        }
        last = pos;

        double radius = speed / Math.toRadians(turnSpeed);
        double drift = speed * 20; // an elytra keeps sliding the old way for about a second

        if (joining) {
            double near = Math.max(50, 2 * radius + drift); // wider than a full turn, so it can't be orbited
            // Aim before the spot, so we are lined up again when passing it.
            Vec2 target = pattern.point(leg, pattern.progress(leg, spot) - 2 * near);
            if (pos.distance(target) > near) return turn(pos, target, yaw, turnSpeed);
            joining = false;
            catchingUp = true;
        }

        double progress = pattern.progress(leg, pos);
        if (catchingUp && progress >= pattern.progress(leg, spot)) catchingUp = false;
        if (!catchingUp) {
            spot = pos;
            distance += moved;
        }
        double length = pattern.length(leg);
        if (progress >= length - Math.min(turnDistance, length / 2)) {
            leg++;
            catchingUp = false;
            progress = pattern.progress(leg, pos);
        }
        return turn(pos, pattern.point(leg, progress + Math.max(40, radius + drift)), yaw, turnSpeed);
    }

    private static float turn(Vec2 pos, Vec2 target, float yaw, double turnSpeed) {
        double wanted = Math.toDegrees(Math.atan2(pos.x() - target.x(), target.z() - pos.z()));
        double diff = Math.IEEEremainder(wanted - yaw, 360);
        return (float) (yaw + Math.max(-turnSpeed, Math.min(turnSpeed, diff)));
    }
}
