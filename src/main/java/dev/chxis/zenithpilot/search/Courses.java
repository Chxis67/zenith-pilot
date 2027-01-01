package dev.chxis.zenithpilot.search;

import dev.chxis.zenithpilot.core.LikelyTrails.Kind;
import dev.chxis.zenithpilot.search.Joins.End;
import dev.chxis.zenithpilot.search.Joins.Join;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Chooses which joins are drawn. Each way out has one at most, and trails that go straight on over several flights come
 * first. The limits were tried on real flights: with every second one hidden, 95 of 100 likely ones were right.
 */
final class Courses {
    /** From end to end, in chunks. */
    record Course(double x1, double z1, double x2, double z2, Kind kind) { }

    /** How sure it has to be among all there are, up to 1. */
    private static final double LIKELY = 0.9, MAYBE = 0.5, EITHER = 0.25;
    /** What speaks for no join at all, as if it were one more with this fit. */
    private static final double NONE = Math.exp(2);
    /** Radians. How well both directions have to match when only two flights saw it, how well those have to be known, and how straight three or more have to lie. */
    private static final double MATCH = Math.toRadians(12), KNOWN = Math.toRadians(18), IN_LINE = Math.toRadians(10);
    /** How straight a trail stays that was seen on three flights. */
    private static final double STRAIGHT = Math.toRadians(5);
    /** Chunks to draw beyond the outermost flight, about up to where the next one would be. */
    private static final double FURTHER = 80;

    private final Map<End, List<Join>> at = new HashMap<>();
    private final Map<Join, Double> points = new HashMap<>();
    private final Map<End, Join> chosen = new HashMap<>();
    private final List<Course> found = new ArrayList<>();

    private Courses(Collection<Join> joins) {
        for (Join j : joins) for (End end : List.of(j.a(), j.b())) at.computeIfAbsent(end, e -> new ArrayList<>()).add(j);
        for (Join j : joins) points.put(j, Math.exp(j.fit() + goesOn(j, j.a()) + goesOn(j, j.b())));
    }

    /** @param outermost ways out into land where nothing was ever seen */
    static List<Course> of(Collection<Join> joins, Collection<End> outermost) {
        Courses all = new Courses(joins);
        all.choose();
        all.further(outermost);
        all.either();
        return all.found;
    }

    private void choose() {
        Set<End> taken = new HashSet<>();
        List<Join> good = new ArrayList<>();
        for (Join j : points.keySet().stream().sorted(Comparator.comparingDouble((Join j) -> points.get(j)).reversed().thenComparingDouble(j -> j.a().x()).thenComparingDouble(j -> j.a().z())).toList()) {
            if (taken.contains(j.a()) || taken.contains(j.b())) continue;
            taken.add(j.a());
            taken.add(j.b());
            if (sure(j) < MAYBE) continue;
            good.add(j);
            chosen.put(j.a(), j);
            chosen.put(j.b(), j);
        }
        for (Join j : good) add(j, isLikely(j) ? Kind.LIKELY : Kind.MAYBE);
    }

    private boolean isLikely(Join j) {
        if (sure(j) < LIKELY) return false;
        boolean match = j.offA() < MATCH && j.offB() < MATCH && j.offA() + j.a().at().slack() < KNOWN && j.offB() + j.b().at().slack() < KNOWN;
        return match || inLine(j, j.a()) || inLine(j, j.b());
    }

    private boolean inLine(Join j, End end) {
        Join next = chosen.get(end.other());
        return next != null && turn(j, next, end) < IN_LINE;
    }

    /** The outermost flight only saw it go. Three times out of four it is where this says when the next one comes by. */
    private void further(Collection<End> outermost) {
        for (End end : outermost) {
            Join j = chosen.get(end.other());
            if (j == null || chosen.containsKey(end) || !isLikely(j)) continue;
            End from = j.a().equals(end.other()) ? j.b() : j.a();
            double x = end.other().x() - from.x(), z = end.other().z() - from.z(), length = Math.hypot(x, z);
            found.add(new Course(end.x(), end.z(), end.x() + x / length * FURTHER, end.z() + z / length * FURTHER, Kind.GOES_ON));
        }
    }

    /** Where two ways fit about as well, both are shown and marked as such. */
    private void either() {
        Set<Join> added = new HashSet<>();
        for (var one : at.entrySet()) {
            if (chosen.containsKey(one.getKey())) continue;
            List<Join> ways = one.getValue().stream().filter(j -> !chosen.containsKey(j.a()) && !chosen.containsKey(j.b()) && part(j, one.getKey()) > EITHER).toList();
            if (ways.size() > 1) for (Join j : ways) if (added.add(j)) add(j, Kind.EITHER);
        }
    }

    private void add(Join j, Kind kind) { found.add(new Course(j.a().x(), j.a().z(), j.b().x(), j.b().z(), kind)); }

    /** What the best join on the other side of a crossing says about this one. */
    private double goesOn(Join j, End end) {
        double best = 0;
        for (Join next : at.getOrDefault(end.other(), List.of())) best = Math.max(best, Math.min(next.fit(), Math.log(Joins.chance(turn(j, next, end), STRAIGHT) * Math.PI)));
        return best;
    }

    /** How much a trail turns at a crossing, if it goes along both. */
    private static double turn(Join j, Join next, End end) {
        double x = j.b().x() - j.a().x(), z = j.b().z() - j.a().z(), nx = next.b().x() - next.a().x(), nz = next.b().z() - next.a().z();
        double turn = Joins.angle(x, z, nx, nz);
        // Both lead away from the crossing, or both towards it.
        return j.a().equals(end) == next.a().equals(end.other()) ? Math.PI - turn : turn;
    }

    private double sure(Join j) { return part(j, j.a()) * part(j, j.b()); }

    private double part(Join j, End end) {
        double sum = NONE;
        for (Join one : at.get(end)) sum += points.get(one);
        return points.get(j) / sum;
    }
}
