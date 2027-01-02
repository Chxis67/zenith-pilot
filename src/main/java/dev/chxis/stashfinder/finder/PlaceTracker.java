package dev.chxis.stashfinder.finder;

import java.util.*;
import java.util.function.Consumer;

/**
 * Groups what was seen in received chunks into places and reports each once. It keeps its own copy of what it needs,
 * so chunks may unload at any time. Times are in milliseconds.
 *
 * @param <D> what is kept per chunk, next to the amounts
 * @param <F> a place to log
 */
abstract class PlaceTracker<D, F> {
    /** Wait until a place has had nothing new for this long, but no longer than MAX_WAIT in total. */
    static final long QUIET = 5_000, MAX_WAIT = 20_000;
    /** A place extends at most this many chunks from its densest chunk. */
    static final int REACH = 10;
    private static final int MAX_CHUNKS = 20_000;

    /** @param amounts per kind, in an order the subclass chooses */
    record Stored<D>(D data, int[] amounts, long arrived) { }

    protected final Map<Long, Stored<D>> chunks = bounded();
    /** Chunks whose content hasn't been judged yet, and since when. */
    private final Map<Long, Long> fresh = new HashMap<>();
    private final List<ReportedPlace> reported;
    /** Size of the largest find announced per place. Places from earlier sessions count as just at the limit. */
    private final Map<ReportedPlace, Double> largest = new IdentityHashMap<>();
    private final Set<Long> reportedChunks = new HashSet<>();
    private final Consumer<ReportedPlace> save;
    private final int kinds;
    /** Chunks around a chunk that are counted together with it. */
    protected int radius;
    /** Finds this many times the limit are big. */
    protected double bigFactor = 3;

    /** @param save called when a place is new or has grown */
    PlaceTracker(List<ReportedPlace> reported, Consumer<ReportedPlace> save, int kinds, int radius) {
        this.reported = new ArrayList<>(reported);
        reported.forEach(p -> reportedChunks.addAll(p.chunks()));
        this.save = save;
        this.kinds = kinds;
        this.radius = radius;
    }

    /** These amounts as a share of the limit they are closest to. */
    abstract double share(int[] amounts);

    /**
     * @param more whether it belongs to a place that was already logged
     * @return null when it should not be logged
     */
    abstract F judge(Set<Long> place, boolean more);

    /** Whether to judge this place later. */
    boolean hold(long centre) { return false; }

    void setBigFactor(double factor) { bigFactor = factor; }

    /** @param data null when there is nothing in this chunk */
    protected final void store(int x, int z, D data, int[] amounts, long now) {
        long key = Chunks.key(x, z);
        chunks.remove(key);
        if (data == null || reportedChunks.contains(key)) {
            fresh.remove(key);
            return;
        }
        chunks.put(key, new Stored<>(data, amounts, now));
        fresh.putIfAbsent(key, now);
    }

    /** Judges the places that have settled, or all of them when flushing. */
    protected final List<F> poll(long now, boolean flush) {
        List<F> finds = new ArrayList<>();
        Set<Long> waiting = new HashSet<>();
        Map<Long, Double> scores = new HashMap<>();
        while (true) {
            Long best = densest(waiting, scores);
            if (best == null) break;
            Set<Long> place = placeAround(best);
            if (!flush && (!settled(place, now) || hold(best))) {
                waiting.addAll(place);
                continue;
            }
            scores.clear();
            ReportedPlace known = knownPlace(best, place);
            if (known != null) {
                place.removeIf(k -> Chunks.distance(k, known.chunkX(), known.chunkZ()) > REACH);
                // Otherwise a big find would hide behind its small, already reported edge.
                double size = share(sum(place)), announced = largest.getOrDefault(known, 1.0);
                F more = size > 2 * announced ? judge(place, true) : null;
                claim(known, place);
                if (more != null) {
                    largest.put(known, size);
                    finds.add(more);
                }
                continue;
            }
            fresh.keySet().removeAll(place);
            F find = judge(place, false);
            if (find == null) continue;
            finds.add(find);
            ReportedPlace added = new ReportedPlace(Chunks.x(best), Chunks.z(best), new HashSet<>());
            reported.add(added);
            largest.put(added, share(sum(place)));
            claim(added, place);
        }
        // The rest is below the limits. It stays in `chunks` and is counted again when a neighbour arrives.
        fresh.keySet().retainAll(waiting);
        return finds;
    }

    /** Whether a place was reported within reach of this chunk. */
    boolean reportedNear(int x, int z) {
        return reported.stream().anyMatch(p -> Chunks.distance(Chunks.key(x, z), p.chunkX(), p.chunkZ()) <= REACH);
    }

    /** Whether something that reaches a limit within reach of this chunk still has to be judged. */
    boolean waitingNear(int x, int z) {
        return fresh.keySet().stream().anyMatch(k -> Chunks.distance(k, x, z) <= REACH && score(k) >= 1);
    }

    private void claim(ReportedPlace place, Set<Long> keys) {
        place.chunks().addAll(keys);
        reportedChunks.addAll(keys);
        chunks.keySet().removeAll(keys);
        fresh.keySet().removeAll(keys);
        save.accept(place);
    }

    /** The chunk with the most around it that reaches a limit and has something new nearby, or null. */
    private Long densest(Set<Long> except, Map<Long, Double> scores) {
        Long best = null;
        double bestScore = 0;
        for (long k : fresh.keySet()) {
            if (except.contains(k)) continue;
            for (long c : stored(k)) {
                if (except.contains(c)) continue;
                double score = scores.computeIfAbsent(c, this::score);
                if (score >= 1 && score > bestScore) { best = c; bestScore = score; }
            }
        }
        return best;
    }

    /** The share of what is in and around a chunk. */
    protected final double score(long key) { return share(sum(stored(key))); }

    protected final int[] sum(Collection<Long> keys) {
        int[] sum = new int[kinds];
        for (long k : keys) {
            int[] amounts = chunks.get(k).amounts;
            for (int i = 0; i < sum.length; i++) sum[i] += amounts[i];
        }
        return sum;
    }

    /** What is in and around these chunks. */
    final int[] near(Set<Long> place) {
        Set<Long> near = new HashSet<>();
        for (long k : place) near.addAll(stored(k));
        return sum(near);
    }

    /** All connected chunks within reach. */
    private Set<Long> placeAround(long start) {
        Set<Long> place = new HashSet<>(Set.of(start));
        Deque<Long> todo = new ArrayDeque<>(place);
        while (!todo.isEmpty()) {
            for (long k : stored(todo.pop())) {
                if (Chunks.distance(k, Chunks.x(start), Chunks.z(start)) <= REACH && place.add(k)) todo.add(k);
            }
        }
        return place;
    }

    private boolean settled(Set<Long> place, long now) {
        long last = Long.MIN_VALUE, first = Long.MAX_VALUE;
        for (long k : place) {
            last = Math.max(last, chunks.get(k).arrived);
            first = Math.min(first, fresh.getOrDefault(k, Long.MAX_VALUE));
        }
        return now - last >= QUIET || now - first >= MAX_WAIT;
    }

    /** The reported place this is a late part of: connected to it, and within its reach. */
    private ReportedPlace knownPlace(long centre, Set<Long> place) {
        for (ReportedPlace p : reported) {
            if (Chunks.distance(centre, p.chunkX(), p.chunkZ()) > REACH) continue;
            for (long k : place) for (long c : p.chunks()) {
                if (Chunks.distance(k, Chunks.x(c), Chunks.z(c)) <= radius) return p;
            }
        }
        return null;
    }

    /** Known chunks within the radius, including the chunk itself. */
    private List<Long> stored(long key) {
        List<Long> found = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
            long k = Chunks.key(Chunks.x(key) + dx, Chunks.z(key) + dz);
            if (chunks.containsKey(k)) found.add(k);
        }
        return found;
    }

    protected static <V> Map<Long, V> bounded() {
        return new LinkedHashMap<>() {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, V> eldest) { return size() > MAX_CHUNKS; }
        };
    }
}
