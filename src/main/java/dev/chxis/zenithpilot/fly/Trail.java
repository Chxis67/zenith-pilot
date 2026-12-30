package dev.chxis.zenithpilot.fly;

/** The last movement the server got, so whoever takes over goes on just as fast. */
final class Trail {
    /** Nobody moves this far in a tick, so it was a teleport. */
    private static final double JUMP = 6;

    record Speed(double x, double y, double z) { }

    private double x, y, z;
    private Speed speed;
    private boolean known, onGround;

    synchronized void forget() {
        known = false;
        speed = null;
    }

    /** The next position comes from a teleport and says nothing about the speed. */
    synchronized void teleported() { known = false; }

    synchronized void moved(double nx, double ny, double nz, boolean ground) {
        var step = new Speed(nx - x, ny - y, nz - z);
        if (known && Math.abs(step.x) + Math.abs(step.y) + Math.abs(step.z) < JUMP) speed = step;
        x = nx;
        y = ny;
        z = nz;
        known = true;
        onGround = ground;
    }

    /** Null when nothing moved, or on the ground. */
    synchronized Speed speed() { return onGround ? null : speed; }
}
