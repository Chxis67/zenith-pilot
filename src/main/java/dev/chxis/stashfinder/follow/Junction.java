package dev.chxis.stashfinder.follow;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/** The ways out of a place on a trail: two on an ordinary one, more where it splits or another one crosses. */
final class Junction {
    /** @param angle direction out of the crossing, in radians from +x towards +z
     *  @param ancient share of its chunks from before 1.17 */
    record Arm(double angle, double ancient) { }

    /** Points around the ring. */
    private static final int STEPS = 72;
    /** The largest rings are the clearest, but not always received. */
    private static final double[] RINGS = {9.5, 8.5, 7.5, 6.5};

    private Junction() { }

    /** The ways out of a place, or an empty list when too little of it was seen.
     *  @param cells 0 unseen, 1 new, 2 old, 3 from before 1.17 */
    static List<Arm> arms(double cx, double cz, double width, IntBinaryOperator cells) {
        for (double r : RINGS) {
            int[] ring = new int[STEPS];
            int unseen = 0;
            for (int i = 0; i < STEPS; i++) {
                double a = 2 * Math.PI * i / STEPS;
                ring[i] = cells.applyAsInt((int) Math.floor(cx + Math.cos(a) * r), (int) Math.floor(cz + Math.sin(a) * r));
                if (ring[i] == 0) unseen++;
            }
            if (unseen <= STEPS / 12) return arms(ring, r, width);
        }
        return List.of();
    }

    /** The ways out at just one distance. */
    static List<Arm> arms(double cx, double cz, double r, double width, IntBinaryOperator cells) {
        int[] ring = new int[STEPS];
        for (int i = 0; i < STEPS; i++) {
            double a = 2 * Math.PI * i / STEPS;
            ring[i] = cells.applyAsInt((int) Math.floor(cx + Math.cos(a) * r), (int) Math.floor(cz + Math.sin(a) * r));
        }
        return arms(ring, r, width);
    }

    /** How many ways out there are at some distance.
     *  @param hidden count what may hide in the parts we have not seen, too */
    static int count(double cx, double cz, double r, double width, boolean hidden, IntBinaryOperator cells) {
        int[] ring = new int[STEPS];
        int more = 0, run = 0;
        double usual = 2 * Math.asin(Math.min(.95, width / 2 / r)) * STEPS / (2 * Math.PI);
        for (int i = 0; i < STEPS; i++) {
            double a = 2 * Math.PI * i / STEPS;
            ring[i] = cells.applyAsInt((int) Math.floor(cx + Math.cos(a) * r), (int) Math.floor(cz + Math.sin(a) * r));
            if (ring[i] == 0) run++;
            if ((ring[i] != 0 || i == STEPS - 1) && run > 0) { more += (int) Math.ceil(run / usual - .4); run = 0; }
        }
        return arms(ring, r, width).size() + (hidden ? more : 0);
    }

    private static List<Arm> arms(int[] ring, double r, double width) {
        int first = 0;
        while (first < STEPS && ring[first] >= 2) first++;
        List<Arm> found = new ArrayList<>();
        if (first == STEPS) return found;
        double step = 2 * Math.PI / STEPS, usual = 2 * Math.asin(Math.min(.95, width / 2 / r));
        for (int i = 1; i <= STEPS; i++) {
            int from = i, ancient = 0;
            while (i <= STEPS && ring[(first + i) % STEPS] >= 2) if (ring[(first + i++) % STEPS] == 3) ancient++;
            int n = i - from;
            if (n * step < usual * .45) continue;
            double low = (first + from - .5) * step, high = low + n * step, share = ancient / (double) n;
            // Two that lie close together look like one that is too wide.
            if (n * step > usual * 1.45) {
                found.add(new Arm(low + usual / 2, share));
                found.add(new Arm(high - usual / 2, share));
            } else found.add(new Arm((low + high) / 2, share));
        }
        return found;
    }
}
