package dev.chxis.stashfinder.finder;

import dev.chxis.stashfinder.finder.Storage.Container;
import dev.chxis.stashfinder.finder.Structure.Heights;

import java.util.*;
import java.util.function.Consumer;

/** Finds places with a lot of storage. */
final class StashTracker extends PlaceTracker<List<Container>, StashTracker.Find> {
    /** Structure blocks this many chunks from a place's storage count as being there. */
    private static final int MARKER_RADIUS = 2;

    /**
     * A place to log. Position is that of a real container.
     * @param share how many times the limit it is, with only the storage that points to players
     */
    record Find(int x, int y, int z, Map<String, Integer> counts, Verdict verdict, double share, boolean big, Set<Long> place) { }

    private final Map<Long, Map<String, Heights>> markers = bounded();
    private Limits limits;
    private Consumer<Find> skipped;
    /** Finds from this round that are probably natural. */
    private final List<Find> unsure = new ArrayList<>();
    /** Where those were logged before. They are not claimed, so a real stash there is still found when more arrives. */
    private final List<ReportedPlace> unsurePlaces = new ArrayList<>();
    private Consumer<ReportedPlace> saveUnsure = p -> { };

    StashTracker(List<ReportedPlace> reported, Consumer<ReportedPlace> save, Limits limits) {
        super(reported, save, Storage.Group.values().length, limits.radius());
        this.limits = limits;
    }

    void setLimits(Limits limits) {
        this.limits = limits;
        radius = limits.radius();
    }

    /** @param save called for each new place that is probably natural */
    void setUnsure(List<ReportedPlace> known, Consumer<ReportedPlace> save) {
        unsurePlaces.addAll(known);
        saveUnsure = save;
    }

    void addChunk(int x, int z, List<Container> containers, long now) {
        markers.remove(Chunks.key(x, z));
        store(x, z, containers.isEmpty() ? null : containers, amounts(containers), now);
    }

    private static int[] amounts(List<Container> containers) {
        int[] amounts = new int[Storage.Group.values().length];
        for (Container c : containers) amounts[c.type().group.ordinal()]++;
        return amounts;
    }

    /** Whether there is enough storage around this chunk to be worth looking for structure blocks. */
    boolean worthScanning(int x, int z) { return score(Chunks.key(x, z)) >= 0.5; }

    boolean isScanned(int x, int z) { return markers.containsKey(Chunks.key(x, z)); }

    void setMarkers(int x, int z, Map<String, Heights> seen) { markers.put(Chunks.key(x, z), seen); }

    /**
     * @param skipped receives places left out because they look natural
     * @return also the unsure ones, see {@link Verdict#sure}
     */
    List<Find> poll(long now, boolean flush, Consumer<Find> skipped) {
        this.skipped = skipped;
        List<Find> finds = poll(now, flush);
        finds.addAll(unsure);
        unsure.clear();
        return finds;
    }

    @Override double share(int[] amounts) {
        double share = 0;
        for (var limit : limits.amounts().entrySet()) {
            share = Math.max(share, (double) amounts[limit.getKey().ordinal()] / limit.getValue());
        }
        return share;
    }

    @Override Find judge(Set<Long> place, boolean more) {
        List<Container> all = new ArrayList<>();
        for (long k : place) all.addAll(chunks.get(k).data());
        int spawnerChunks = (int) around(place).stream().filter(k -> markers.getOrDefault(k, Map.of()).containsKey("spawner")).count();
        Map<String, Heights> seen = markersAround(place);
        Verdict verdict = Verdict.of(all, seen, spawnerChunks, limits);
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Storage type : Storage.values()) {
            int n = (int) all.stream().filter(c -> c.type() == type).count();
            if (n > 0) counts.put(type.label, n);
        }
        Container middle = middle(verdict.evidence());
        double share = share(amounts(verdict.evidence()));
        Find find = new Find(middle.x(), middle.y(), middle.z(), counts, verdict, share, share >= bigFactor, Set.copyOf(place));
        if (!verdict.log()) {
            if (!more) skipped.accept(find);
            return null;
        }
        if (!verdict.sure()) {
            int x = find.x() >> 4, z = find.z() >> 4;
            if (!more && unsurePlaces.stream().noneMatch(p -> Chunks.distance(Chunks.key(x, z), p.chunkX(), p.chunkZ()) <= REACH)) {
                ReportedPlace added = new ReportedPlace(x, z, Set.of(Chunks.key(x, z)));
                unsurePlaces.add(added);
                saveUnsure.accept(added);
                unsure.add(find);
            }
            return null;
        }
        if (more) verdict.reasons().add("This is more storage at a place that was already logged");
        return find;
    }

    private static Set<Long> around(Set<Long> place) {
        Set<Long> around = new HashSet<>();
        for (long k : place) for (int dx = -MARKER_RADIUS; dx <= MARKER_RADIUS; dx++) for (int dz = -MARKER_RADIUS; dz <= MARKER_RADIUS; dz++) {
            around.add(Chunks.key(Chunks.x(k) + dx, Chunks.z(k) + dz));
        }
        return around;
    }

    private Map<String, Heights> markersAround(Set<Long> place) {
        Map<String, Heights> seen = new HashMap<>();
        for (long k : around(place)) markers.getOrDefault(k, Map.of()).forEach((block, h) -> seen.merge(block, h, Heights::merge));
        return seen;
    }

    /** The structures in and around a place in words, or null. */
    String structure(Set<Long> place) { return Structure.names(markersAround(place)); }

    /** Whether every chunk around a place was received, so nothing next to it was missed. */
    boolean sawAround(Set<Long> place) { return markers.keySet().containsAll(around(place)); }

    /** The container closest to the average position. */
    private static Container middle(List<Container> list) {
        double x = list.stream().mapToInt(Container::x).average().orElseThrow();
        double y = list.stream().mapToInt(Container::y).average().orElseThrow();
        double z = list.stream().mapToInt(Container::z).average().orElseThrow();
        return Collections.min(list, Comparator.comparingDouble(
                c -> Math.pow(c.x() - x, 2) + Math.pow(c.y() - y, 2) + Math.pow(c.z() - z, 2)));
    }
}
