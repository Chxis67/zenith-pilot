package dev.chxis.zenithpilot.search;

import dev.chxis.zenithpilot.core.LikelyTrails;
import dev.chxis.zenithpilot.search.Courses.Course;
import dev.chxis.zenithpilot.search.Joins.End;
import dev.chxis.zenithpilot.search.Joins.Join;
import dev.chxis.zenithpilot.search.Squares.Place;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Works out where trails run between our flights, on a thread of its own that rests most of the time. After the first
 * time only what changed is looked at again. Everyone else only gets the lines from the last time.
 */
public final class GapTrails implements LikelyTrails {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final List<String> DIMENSIONS = List.of("overworld", "the_nether", "the_end");
    /** After the suggestions had time to look through the map, so not both at once. */
    private static final long FIRST = 4 * 60_000, EVERY = 2 * 60_000;
    /** It rests this many times as long as it worked, so it takes at most a quarter of one core. */
    private static final int REST = 3;

    /** What was found in a square, and the stamp of it and those around it at that time. */
    private record Seen(int stamp, List<Crossing> crossings) { }
    /** What starts in a square. */
    private record Links(List<Join> joins, List<End> outermost) { }

    private final Squares from;
    private final Map<String, Map<Place, Seen>> seen = new HashMap<>();
    private final Map<String, Map<Place, Links>> links = new HashMap<>();
    /** Squares whose joins have to be made again. Only empty when that went well. */
    private final Map<String, Set<Place>> changed = new HashMap<>();
    /** Always replaced and never changed, so reading it needs no lock. */
    private final Map<String, List<Piece>> pieces = new ConcurrentHashMap<>();
    private volatile boolean ready;
    private final Shift shift = new Shift("likely trails", FIRST, EVERY, () -> look(REST));
    private long worked;

    public GapTrails(Squares from) { this.from = from; }

    public void start() { shift.start(); }
    public void stop() { shift.stop(); }

    /** Looks at all that changed, on this thread. @param rest how many times as long as the work to rest in between */
    public void look(int rest) throws IOException {
        worked = 0;
        for (String dimension : DIMENSIONS) if (!look(dimension, rest)) return;
        if (!ready) LOG.info("Looked for likely trails between the flights, {} ms of work", worked / 1_000_000);
        ready = true;
    }

    /** @return false when it was stopped */
    private boolean look(String dimension, int rest) throws IOException {
        Map<Place, String> stamps = from.stamps(dimension);
        Map<Place, Seen> before = seen.computeIfAbsent(dimension, d -> new HashMap<>());
        Map<Place, Links> linked = links.computeIfAbsent(dimension, d -> new HashMap<>());
        Set<Place> anew = changed.computeIfAbsent(dimension, d -> new HashSet<>());
        for (Place gone : before.keySet().stream().filter(p -> !stamps.containsKey(p)).toList()) {
            before.remove(gone);
            linked.remove(gone);
            around(gone, anew);
        }
        Around land = null;
        Crossings crossings = null;
        for (Place at : inOrder(stamps.keySet())) {
            if (shift.stopped()) return false;
            int now = Around.stamp(at, stamps);
            Seen last = before.get(at);
            if (last != null && last.stamp() == now) continue;
            long start = System.nanoTime();
            if (land == null) crossings = new Crossings((land = new Around(from, dimension)).land);
            List<Crossing> found = new ArrayList<>();
            if (land.look(at, stamps)) crossings.find(found);
            before.put(at, new Seen(now, List.copyOf(found)));
            around(at, anew);
            rest(start, rest);
        }
        if (anew.isEmpty() && pieces.containsKey(dimension)) return true;
        anew.retainAll(before.keySet());
        for (Place at : inOrder(anew)) {
            if (shift.stopped()) return false;
            long start = System.nanoTime();
            if (land == null) land = new Around(from, dimension);
            linked.remove(at);
            if (before.get(at).crossings().isEmpty() || !land.look(at, stamps)) continue;
            linked.put(at, link(before.get(at).crossings(), near(at, before), land.land));
            rest(start, rest);
        }
        long start = System.nanoTime();
        List<Join> joins = new ArrayList<>();
        List<End> outermost = new ArrayList<>();
        for (Links one : linked.values()) {
            joins.addAll(one.joins());
            outermost.addAll(one.outermost());
        }
        pieces.put(dimension, Courses.of(joins, outermost).stream().map(GapTrails::piece).sorted(Comparator.comparing(Piece::kind)).toList());
        anew.clear();
        rest(start, rest);
        return true;
    }

    private void rest(long start, int rest) {
        long took = System.nanoTime() - start;
        worked += took;
        if (rest > 0) shift.rest(1 + took * rest / 1_000_000);
    }

    private static List<Place> inOrder(Set<Place> all) { return all.stream().sorted(Comparator.comparingInt(Place::z).thenComparingInt(Place::x)).toList(); }

    private static void around(Place at, Set<Place> into) {
        for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) into.add(new Place(at.x() + x, at.z() + z));
    }

    private static List<Crossing> near(Place at, Map<Place, Seen> all) {
        Set<Place> places = new HashSet<>();
        around(at, places);
        List<Crossing> near = new ArrayList<>();
        for (Place place : places) if (all.containsKey(place)) near.addAll(all.get(place).crossings());
        return near;
    }

    private static Links link(List<Crossing> own, List<Crossing> near, Land land) {
        List<Join> joins = new ArrayList<>();
        List<End> outermost = new ArrayList<>();
        for (Crossing one : own) {
            Joins.of(one, near, land, joins);
            for (int side = 0; side < 2; side++) if (Joins.isOutermost(new End(one, side), land)) outermost.add(new End(one, side));
        }
        return new Links(joins, outermost);
    }

    private static Piece piece(Course c) { return new Piece(block(c.x1()), block(c.z1()), block(c.x2()), block(c.z2()), c.kind()); }
    private static int block(double chunk) { return (int) Math.round(chunk * 16) + 8; }

    @Override public boolean ready() { return ready; }

    @Override public List<Piece> in(String dimension, double west, double north, double east, double south, double shortest, int most) {
        return pieces.getOrDefault(dimension.substring(dimension.indexOf(':') + 1), List.of()).stream()
            .filter(p -> Math.max(p.x1(), p.x2()) >= west && Math.min(p.x1(), p.x2()) <= east && Math.max(p.z1(), p.z2()) >= north && Math.min(p.z1(), p.z2()) <= south
                && Math.hypot(p.x2() - p.x1(), p.z2() - p.z1()) >= shortest)
            .limit(most).toList();
    }
}
