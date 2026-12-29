package dev.chxis.stashfinder.follow;

/** The ways to search around the last point of a trail. All in chunks. */
final class Search {
    enum Kind { RING, SPIRAL, SWEEP }

    /** Between the turns of the spiral. */
    static final double SPACING = 16;
    private static final double SWEEP_WIDTH = 48;

    final double x, z, radius;
    private final double dirX, dirZ;
    Kind kind = Kind.RING;
    /** Heading straight out to the ring first. */
    private boolean out = true;
    private int side = 1;
    private double angle, turned;
    private int leg;

    Search(double x, double z, double dirX, double dirZ, double radius) {
        this.x = x; this.z = z; this.dirX = dirX; this.dirZ = dirZ; this.radius = radius;
    }

    void start(Kind k) {
        kind = k;
        if (k == Kind.RING) { out = true; turned = 0; }
        if (k == Kind.SPIRAL) turned = 0;
        if (k == Kind.SWEEP) leg = 1;
    }

    double turned() { return Math.toDegrees(turned); }

    /** How far out it has come. */
    double reach() {
        return switch (kind) {
            case RING -> radius;
            case SPIRAL -> radius + SPACING * turned / (2 * Math.PI);
            case SWEEP -> leg < 2 ? 0 : (leg - 1) * SWEEP_WIDTH * 2 - SWEEP_WIDTH;
        };
    }

    /**
     * Where to aim now.
     * @param unseenSide 1 or -1: the side with more unseen chunks, used when the ring begins
     * @param fresh      chunks are arriving; otherwise it stays where it is instead of searching blindly
     */
    double[] aim(double px, double pz, double ahead, int unseenSide, boolean fresh) {
        double dx = px - x, dz = pz - z, d = Math.hypot(dx, dz);
        if (kind == Kind.SWEEP) {
            double[] t = corner(leg);
            if (Math.hypot(t[0] - px, t[1] - pz) < 5) {
                if (fresh) t = corner(++leg);
            }
            return t;
        }
        if (kind == Kind.RING && out) {
            if (d < radius) return new double[]{x + dirX * (radius + 6), z + dirZ * (radius + 6)};
            out = false;
            side = unseenSide;
            angle = Math.atan2(dz, dx);
        }
        double now = Math.atan2(dz, dx), step = Math.IEEEremainder(now - angle, 2 * Math.PI) * side;
        angle = now;
        if (fresh && d > radius / 3) turned = Math.max(0, turned + step);
        double r = reach(), a = now + side * Math.min(1, ahead / r);
        return new double[]{x + Math.cos(a) * r, z + Math.sin(a) * r};
    }

    /** Corners of a zigzag in the direction the trail was going. */
    private double[] corner(int n) {
        double along = n * SWEEP_WIDTH * 2 - SWEEP_WIDTH, across = n % 2 == 0 ? SWEEP_WIDTH : -SWEEP_WIDTH;
        return new double[]{x + dirX * along - dirZ * across, z + dirZ * along + dirX * across};
    }
}
