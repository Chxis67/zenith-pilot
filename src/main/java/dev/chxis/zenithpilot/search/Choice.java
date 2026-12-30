package dev.chxis.zenithpilot.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Picks the places worth telling about from all that were found in one dimension, best first. */
final class Choice {
    /**
     * @param both   it's a trail that crossed our flight and goes out on the other side too
     * @param row    one of several side by side
     * @param points up to about 100, without the distance to the account
     */
    record Picked(Spot spot, boolean both, boolean row, int points) { }

    /** Chunks. Closer together than this it's the same thing for whoever flies there. */
    static final int SAME = 100;
    static final int LEAST = 30;
    /** Two ends this close that lead to each other are one trail that turned where we didn't look. */
    private static final int CORNER = 64, FOLLOWED = 40;
    /** Someone's search: many trails side by side in the same direction, over a wide area or close together. */
    private static final int WIDE_ROW = 900, CLOSE_ROW = 130, IN_WIDE_ROW = 2, IN_CLOSE_ROW = 3, APART = 12, STRAIGHT = 60;
    private static final int CELL = WIDE_ROW;

    private final List<Spot> all;
    private final double scale;
    private final Map<Long, List<Spot>> near = new HashMap<>();

    /** @param scale overworld blocks for each block here */
    private Choice(List<Spot> all, double scale) {
        this.all = all;
        this.scale = scale;
        for (Spot s : all) near.computeIfAbsent(cell(s.x(), s.z()), k -> new ArrayList<>()).add(s);
    }

    static List<Picked> of(List<Spot> all, double scale, int most) { return new Choice(all, scale).pick(most); }

    private static long cell(int x, int z) { return (long) Math.floorDiv(x, CELL) << 32 | Math.floorDiv(z, CELL) & 0xffffffffL; }

    private interface Look { void at(Spot other, double far); }

    private void around(Spot s, double within, Look look) {
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) for (Spot o : near.getOrDefault(cell(s.x() + dx * CELL, s.z() + dz * CELL), List.of())) {
            double far = s.far(o);
            if (o != s && far <= within) look.at(o, far);
        }
    }

    private List<Picked> pick(int most) {
        List<Picked> sorted = new ArrayList<>();
        for (Spot s : all) {
            Picked p = judge(s);
            if (p != null && p.points() >= LEAST) sorted.add(p);
        }
        sorted.sort(Comparator.comparingInt(Picked::points).reversed().thenComparingInt(p -> p.spot().x()).thenComparingInt(p -> p.spot().z()));
        List<Picked> picked = new ArrayList<>();
        for (Picked p : sorted) {
            if (picked.size() == most) break;
            if (picked.stream().noneMatch(o -> same(p, o))) picked.add(p);
        }
        return picked;
    }

    private static boolean same(Picked a, Picked b) {
        double far = a.spot().far(b.spot());
        return far <= SAME || a.row() && b.row() && far <= WIDE_ROW && Math.abs(a.spot().along(b.spot())) > 0.95;
    }

    private Picked judge(Spot s) {
        if (s.isPatch()) return new Picked(s, false, false, Score.of(s, false, false, scale));
        int[] rows = new int[2];
        boolean[] is = new boolean[2]; // turned, both
        around(s, WIDE_ROW, (o, far) -> {
            if (o.isPatch()) return;
            double along = s.along(o), beside = Math.abs((o.x() - s.x()) * s.dz() - (o.z() - s.z()) * s.dx());
            if (far <= CORNER && turns(s, o) || along < -0.98 && facing(s, o, far)) is[0] = true;
            if (far <= SAME && along < -0.9 && beside <= 5) is[1] = true;
            if (beside < APART) return;
            if (Math.abs(along) > 0.999 && Math.min(s.straight(), o.straight()) >= STRAIGHT) rows[0]++;
            if (Math.abs(along) > 0.95 && far <= CLOSE_ROW) rows[1]++;
        });
        if (is[0]) return null;
        boolean row = rows[0] >= IN_WIDE_ROW || rows[1] >= IN_CLOSE_ROW;
        return new Picked(s, is[1], row, Score.of(s, is[1], row, scale));
    }

    /** Whether we have seen the same trail again further on, coming back out of the unseen land. */
    private static boolean facing(Spot a, Spot b, double far) {
        double x = b.x() - a.x(), z = b.z() - a.z(), off = 3 + far * 0.03;
        return x * a.dx() + z * a.dz() > 0 && Math.abs(x * a.dz() - z * a.dx()) < off && Math.abs(x * b.dz() - z * b.dx()) < off;
    }

    /** Whether two ends of a trail we flew along lead to the same place just outside of what we saw. */
    private static boolean turns(Spot a, Spot b) {
        if (a.length() < FOLLOWED || b.length() < FOLLOWED) return false;
        double cross = a.dx() * b.dz() - a.dz() * b.dx(), x = b.x() - a.x(), z = b.z() - a.z();
        // Side by side, they are the two legs of a turn further out.
        if (Math.abs(cross) < 0.4) return a.along(b) > 0 && Math.abs(x * a.dx() + z * a.dz()) < CORNER / 2.0;
        double fromA = (x * b.dz() - z * b.dx()) / cross, fromB = (x * a.dz() - z * a.dx()) / cross;
        return fromA > -4 && fromB > -4 && fromA < CORNER && fromB < CORNER;
    }
}
