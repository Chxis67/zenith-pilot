package dev.chxis.stashfinder.follow;

import dev.chxis.stashfinder.core.Vec2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Tells a trail that travels somewhere from one that goes back and forth.
 *
 * <p>Measured on 40 real trails from 2b2t: those of travellers get 95 to 100% as far as they are long, and those that
 * zigzag only 20 to 45%. Hardly any lie in between.
 */
final class TrailShape {
    enum Kind { UNSURE, TRAVEL, ZIGZAG }

    /** Blocks of trail that are looked at. A single leg of a zigzag can be 3000 long and looks like travel. */
    static final double WINDOW = 9600;
    private static final double ZIGZAG = 0.45, TRAVEL = 0.8;
    /** Fewer turns than this are a detour or someone who went back, not a zigzag. */
    private static final int TURNS = 6;
    /** Blocks before and after a place that say which way the trail goes there. */
    private static final double ARM = 200;

    private final Deque<Vec2> points = new ArrayDeque<>();
    private double length;

    void add(Vec2 at) {
        if (!points.isEmpty()) length += points.peekLast().distance(at);
        points.addLast(at);
        while (points.size() > 2) {
            Vec2 first = points.pollFirst();
            double d = first.distance(points.peekFirst());
            if (length - d < WINDOW) { points.addFirst(first); return; }
            length -= d;
        }
    }

    void reset() {
        points.clear();
        length = 0;
    }

    Kind kind() {
        if (length < WINDOW) return Kind.UNSURE;
        double share = points.peekFirst().distance(points.peekLast()) / length;
        if (share > TRAVEL) return Kind.TRAVEL;
        return share < ZIGZAG && turns() >= TURNS ? Kind.ZIGZAG : Kind.UNSURE;
    }

    /** Places where the trail bends by more than 60 degrees. */
    int turns() {
        List<Vec2> p = new ArrayList<>(points);
        int turns = 0, before = 0, after = 0;
        double last = -ARM, way = 0;
        for (int i = 1; i < p.size() - 1; i++) {
            way += p.get(i - 1).distance(p.get(i));
            while (p.get(before).distance(p.get(i)) > ARM && before < i - 1) before++;
            after = Math.max(after, i + 1);
            while (after < p.size() - 1 && p.get(i).distance(p.get(after)) < ARM) after++;
            double ax = p.get(i).x() - p.get(before).x(), az = p.get(i).z() - p.get(before).z();
            double bx = p.get(after).x() - p.get(i).x(), bz = p.get(after).z() - p.get(i).z();
            if (way - last < ARM || ax * bx + az * bz > 0.5 * Math.hypot(ax, az) * Math.hypot(bx, bz)) continue;
            turns++;
            last = way;
        }
        return turns;
    }
}
