package dev.chxis.zenithpilot.search;

/**
 * Looks along a straight trail as far as what we have seen agrees with it. Our flights only show pieces of a trail that
 * crosses them, so land we haven't seen counts neither for nor against it.
 */
final class Sight {
    /** Chunks without the trail before it has ended. */
    private static final int MISSES = 4;
    private static final double SLACK = 0.05;
    private static final int LOOSE = 2, LOOSEST = 7;
    /** Where all is old around it, nobody can say whether it's still the same trail. After this many chunks we stop. */
    private static final int BLURRED = 30, BESIDE = 14;
    /** How much the first direction counts, as if it had been right for about 20 chunks already. */
    private static final double TRUST = 3000;

    /** The furthest place with the trail, in chunks from the start. */
    int reach;
    /** Where it was missed, or 0 when it never was. */
    int missed;
    /** Of the land beside it, how much is old. */
    double busy;
    /** The direction, corrected with all that was seen on the way. */
    double dx, dz;
    private int seenBeside, oldBeside;

    /**
     * @param wide the width of the trail
     * @param gap  the most unseen chunks in a row
     */
    void look(Land land, double x, double z, double dx, double dz, int wide, int most, int gap) {
        reach = missed = seenBeside = oldBeside = 0;
        double sum = 0, square = TRUST, slope = 0;
        int misses = 0, unseen = 0, blurred = 0;
        for (int s = 1; s <= most && unseen <= gap && blurred <= BLURRED; s++) {
            double here = slope * s, off = Double.NaN;
            int loose = (int) Math.min(LOOSEST, LOOSE + s * SLACK), seen = 0;
            for (int i = 0; i <= loose * 2; i++) {
                double o = here + (i % 2 == 0 ? i / 2 : -(i + 1) / 2);
                byte cell = land.at((int) Math.round(x + dx * s - dz * o), (int) Math.round(z + dz * s + dx * o));
                if (cell != Land.UNSEEN) seen++;
                if (cell < Land.OLD) continue;
                off = o;
                break;
            }
            if (!Double.isNaN(off)) {
                misses = unseen = 0;
                if (across(land, x + dx * s - dz * off, z + dz * s + dx * off, dx, dz) > wide * 1.5 + 2) {
                    blurred++;
                    continue;
                }
                blurred = 0;
                sum += s * off;
                square += (double) s * s;
                slope = sum / square;
                reach = s;
            } else if (seen > loose) { // more than half, so it would have been here
                unseen = 0;
                if (++misses < MISSES) continue;
                missed = s - MISSES + 1;
                break;
            } else unseen++;
        }
        busy = seenBeside == 0 ? 0 : oldBeside / (double) seenBeside;
        double length = Math.hypot(1, slope);
        this.dx = (dx - dz * slope) / length;
        this.dz = (dz + dx * slope) / length;
    }

    /** How many old chunks lie side by side here, across the way we look. Also counts what is beyond them. */
    private int across(Land land, double x, double z, double dx, double dz) {
        int n = 1;
        for (int side = -1; side <= 1; side += 2) {
            boolean trail = true;
            for (int o = 1; o <= BESIDE; o++) {
                byte cell = land.at((int) Math.round(x - dz * o * side), (int) Math.round(z + dx * o * side));
                trail &= cell >= Land.OLD;
                if (trail) n++;
                else {
                    if (cell != Land.UNSEEN) seenBeside++;
                    if (cell >= Land.OLD) oldBeside++;
                }
            }
        }
        return n;
    }
}
