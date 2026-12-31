package dev.chxis.zenithpilot.ground;

/**
 * When the elytra doesn't open, the last thing left is a block of obsidian in the air right below the feet. There is no time
 * to wait for the server, so it counts as there at once. The sooner the better: after ten blocks a fall breaks bones.
 */
public final class LastBlock {
    /** With this many ticks without a glide it isn't just the server's late word any more. */
    private static final int NO_GLIDE = 10, SERVER = 3;
    /** Faster than this it would be the block that kills it. */
    private static final double SINKS = -0.3, TOO_FAST = -1.4, FAR = 4.45;

    private int fallen, since = 1000;

    /** Once per tick in the air. @return the block it has just put, or null */
    public Cell tick(Sky g) {
        since++;
        fallen = g.gliding() || g.onGround() ? 0 : fallen + 1;
        if (fallen <= NO_GLIDE || g.vy() > SINKS || g.vy() < TOO_FAST || since < g.answerTicks() + SERVER || !g.hold(Stuff.OBSIDIAN)) return null;
        // Just below where it is one tick later.
        Cell c = Cell.at(g.x() + 2 * g.vx(), g.y() + 1.2 * g.vy() - 0.1, g.z() + 2 * g.vz()).up(-1);
        if (g.eye() - c.y() - 0.5 > FAR || g.at(c) != Kind.AIR || Reach.overlaps(c, g.x(), g.y(), g.z())) return null;
        since = 0;
        g.putInAir(c, AirStep.against(g.vx(), g.vz()), true);
        return c;
    }
}
