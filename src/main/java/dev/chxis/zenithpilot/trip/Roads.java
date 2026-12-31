package dev.chxis.zenithpilot.trip;

/**
 * Where others are in the nether: around spawn, and along the highways on both axes and both diagonals. Withers are mostly
 * there too. Everything in blocks of the nether.
 * @param keep  how far to stay away from a highway, or 0
 * @param spawn how far from spawn, or 0
 */
public record Roads(int keep, int spawn) {
    public static final Roads NONE = new Roads(0, 0);
    private static final int STEP = 25;
    /** A way may get this much longer so that it doesn't follow a highway, and this much along one is no more than crossing it. */
    private static final double LONGER = 1.15, CROSSES = 3;
    private static final double[] PARTS = {0.25, 0.5, 0.75};
    private static final double WORTH = 0.8;

    /** Blocks to the nearest highway. */
    static double off(double x, double z) {
        double a = Math.abs(x), b = Math.abs(z);
        return Math.min(Math.min(a, b), Math.abs(a - b) / Math.sqrt(2));
    }

    public boolean near(double x, double z) { return Math.hypot(x, z) < spawn || off(x, z) < keep; }

    /** How much of a straight line is near one. */
    double along(double x, double z, double toX, double toZ) {
        double far = Math.hypot(toX - x, toZ - z);
        int n = (int) Math.ceil(far / STEP), near = 0;
        for (int i = 0; i < n; i++) if (near(x + (toX - x) * (i + 0.5) / n, z + (toZ - z) * (i + 0.5) / n)) near++;
        return n == 0 ? 0 : far * near / n;
    }

    /** A place to fly over on the way there, or null when straight is good enough. Crossing one straight is. */
    Trip.Spot by(double x, double z, double toX, double toZ) {
        double far = Math.hypot(toX - x, toZ - z), along = along(x, z, toX, toZ), best = WORTH * (far + along);
        if (along <= CROSSES * keep) return null;
        Trip.Spot by = null;
        for (double part : PARTS) for (int off = keep; off <= far / 2; off += Math.max(STEP, keep / 2)) for (int side = -1; side <= 1; side += 2) {
            double mx = x + (toX - x) * part - (toZ - z) / far * off * side, mz = z + (toZ - z) * part + (toX - x) / far * off * side;
            double way = Math.hypot(mx - x, mz - z) + Math.hypot(toX - mx, toZ - mz);
            if (way > LONGER * far) continue;
            double cost = way + along(x, z, mx, mz) + along(mx, mz, toX, toZ);
            if (cost >= best) continue;
            best = cost;
            by = new Trip.Spot(mx, mz);
        }
        return by;
    }

    /** What to tell before a trip, or null. In blocks of the overworld. */
    public String warn(double x, double z, double toX, double toZ) {
        double s = Trip.SCALE;
        String where = near(toX / s, toZ / s) ? "ends" : near(x / s, z / s) ? "starts" : null;
        if (where != null) return "The way " + where + " close to spawn or a highway of the nether. Players and withers are mostly there.";
        double dx = toX - x, dz = toZ - z, len = dx * dx + dz * dz, t = len == 0 ? 0 : Math.max(0, Math.min(1, -(x * dx + z * dz) / len));
        return Math.hypot(x + dx * t, z + dz * t) / s < spawn ? "The way passes close to spawn. Players and withers are mostly there." : null;
    }
}
