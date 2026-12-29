package dev.chxis.stashfinder.core;

/** A horizontal block position (world X and Z). */
public record Vec2(double x, double z) {
    public double distance(Vec2 o) { return Math.hypot(x - o.x, z - o.z); }
}
