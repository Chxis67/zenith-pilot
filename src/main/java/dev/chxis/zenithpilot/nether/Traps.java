package dev.chxis.zenithpilot.nether;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What outlives one flight: the places where it was too tight to fly, and the way it came. Without this each new flight finds out
 * the same again, and pays for it each time. Only the bot's thread uses it.
 */
public final class Traps {
    /** Around a place like that nothing is good either. */
    static final double NEAR = 24;
    private static final int MOST = 64, STEPS = 120;
    private static final double APART = 3, JUMPED = 12, WIDE = 2.5, SAME = 8;

    private final List<double[]> all = new ArrayList<>();
    /** Where it flew: x, y, z, and 1 where there was room all around. */
    private final ArrayDeque<double[]> trail = new ArrayDeque<>();

    /** Every place, as x, y and z, to be kept with a trip. */
    public List<double[]> all() { return List.copyOf(all); }

    public void set(List<double[]> places) {
        all.clear();
        all.addAll(places);
    }

    /** Whether it was too tight to fly near there. */
    public boolean near(double x, double z) { return all.stream().anyMatch(p -> Math.hypot(p[0] - x, p[2] - z) < NEAR); }

    void add(double x, double y, double z) {
        if (at(x, y, z, SAME)) return;
        if (all.size() >= MOST) all.removeFirst();
        all.add(new double[]{x, y, z});
    }

    boolean at(double x, double y, double z, double near) { return all.stream().anyMatch(p -> away(p, x, y, z) < near); }

    /** Those that matter for a way from there, in the form the search wants them. */
    List<double[]> around(double x, double z, double far) { return all.stream().filter(p -> Math.hypot(p[0] - x, p[2] - z) < far).toList(); }

    void came(Land land, double x, double y, double z) {
        double[] last = trail.peekLast();
        if (last != null && away(last, x, y, z) < APART) return;
        if (last != null && away(last, x, y, z) > JUMPED) trail.clear();
        trail.add(new double[]{x, y, z, land.clear(x, y, z, WIDE) ? 1 : 0});
        if (trail.size() > STEPS) trail.poll();
    }

    /** The way it came, back to the last place with room, or null. After this it isn't used again. */
    double[][] back(double x, double y, double z) {
        double[][] came = trail.toArray(new double[0][]);
        trail.clear();
        int i = came.length - 1;
        while (i >= 0 && came[i][3] == 0) i--;
        // From where it is now it may have gone back and forth, so it begins at the point nearest to it.
        int from = i;
        for (int k = i; k >= 0 && k < came.length; k++) if (away(came[k], x, y, z) <= away(came[from], x, y, z)) from = k;
        if (i < 0 || away(came[i], x, y, z) < APART || away(came[from], x, y, z) > JUMPED) return null;
        double[][] back = new double[from - i + 1][];
        for (int k = 0; k < back.length; k++) back[k] = Arrays.copyOf(came[from - k], 3);
        return back;
    }

    private static double away(double[] p, double x, double y, double z) { return Math.hypot(Math.hypot(p[0] - x, p[2] - z), p[1] - y); }
}
