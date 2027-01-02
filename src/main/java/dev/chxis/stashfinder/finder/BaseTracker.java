package dev.chxis.stashfinder.finder;

import dev.chxis.stashfinder.finder.Sign.Group;

import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Finds places with blocks that only players put there. Places that already count as a stash are left out. */
final class BaseTracker extends PlaceTracker<BaseTracker.Spot[], BaseTracker.Find> {
    /** Where a block of some sign is. */
    record Spot(int x, int y, int z) { }

    /** A place to log. Position is that of a real sign block. @param amounts blocks per {@link Sign}, by ordinal */
    record Find(int x, int y, int z, Map<String, Integer> counts, List<String> reasons, boolean big, int[] amounts, Set<Long> place) { }

    private final StashTracker stashes;
    private Map<Group, Integer> limits;

    BaseTracker(List<ReportedPlace> reported, Consumer<ReportedPlace> save, Map<Group, Integer> limits, int radius, StashTracker stashes) {
        super(reported, save, Sign.COUNT, radius);
        this.limits = limits;
        this.stashes = stashes;
    }

    /** @param limits groups that are turned off are left out */
    void setLimits(Map<Group, Integer> limits, int radius) {
        this.limits = limits;
        this.radius = radius;
    }

    /**
     * @param amounts blocks per {@link Sign}, by ordinal
     * @param spots   one block of each sign that is there
     */
    void addChunk(int x, int z, int[] amounts, Spot[] spots, long now) {
        boolean empty = Arrays.stream(amounts).allMatch(n -> n == 0);
        store(x, z, empty ? null : spots, amounts, now);
    }

    @Override double share(int[] amounts) {
        double share = 0;
        for (var limit : limits.entrySet()) share = Math.max(share, share(amounts, limit.getKey()));
        return share;
    }

    private double share(int[] amounts, Group group) { return (double) Sign.points(amounts, group) / limits.get(group); }

    @Override boolean hold(long centre) { return stashes.waitingNear(Chunks.x(centre), Chunks.z(centre)); }

    @Override Find judge(Set<Long> place, boolean more) {
        if (place.stream().anyMatch(k -> stashes.reportedNear(Chunks.x(k), Chunks.z(k)))) return null;
        int[] amounts = sum(place);
        // The whole place can include a village that wasn't in view from its densest chunk.
        if (share(amounts) < 1) return null;
        // Valuables say most about a base, so they are named first when they reach their limit.
        List<Group> groups = limits.keySet().stream().filter(g -> Sign.points(amounts, g) > 0)
                .sorted(Comparator.comparing((Group g) -> g != Group.VALUABLES || share(amounts, g) < 1)
                        .thenComparing(g -> -share(amounts, g))).toList();
        Map<String, Integer> counts = new LinkedHashMap<>();
        List<String> reasons = new ArrayList<>();
        for (Group g : groups) {
            List<Sign> signs = counted(amounts, g);
            signs.forEach(s -> counts.put(s.label, amounts[s.ordinal()]));
            if (share(amounts, g) < 1) continue;
            String found = signs.stream().map(s -> s.label + ": " + amounts[s.ordinal()]).collect(Collectors.joining(", "));
            String notes = signs.stream().filter(s -> s.weight > 1).map(s -> s.label + " count double").collect(Collectors.joining(", "));
            reasons.add("Enough " + g.label + " (" + found + "; limit " + limits.get(g) + (notes.isEmpty() ? "" : ", " + notes) + ")");
            for (Sign s : signs) {
                if (s.natural(amounts) > 0) reasons.add("Natural structures have at most about " + s.natural(amounts) + " " + s.label + ", and only the rest was counted");
            }
        }
        if (groups.stream().filter(g -> share(amounts, g) >= 1).anyMatch(g -> counted(amounts, g).stream().anyMatch(s -> s.natural(amounts) == 0))) {
            reasons.add("These blocks never generate naturally" + (reasons.stream().anyMatch(r -> r.startsWith("Natural")) ? ", except where noted" : ""));
        }
        if (more) reasons.add("This is more of a place that was already logged");
        Spot middle = middle(place, counted(amounts, groups.getFirst()).getFirst());
        return new Find(middle.x, middle.y, middle.z, counts, reasons, share(amounts) >= bigFactor, amounts, Set.copyOf(place));
    }

    /** The signs in a group that there are more of than nature explains, most telling first. */
    private static List<Sign> counted(int[] amounts, Group group) {
        return Arrays.stream(Sign.values()).filter(s -> s.group == group && amounts[s.ordinal()] > s.natural(amounts))
                .sorted(Comparator.comparingInt((Sign s) -> -s.weight).thenComparingInt(s -> s.natural(amounts) - amounts[s.ordinal()])).toList();
    }

    private Spot middle(Set<Long> place, Sign sign) {
        List<Spot> spots = place.stream().map(k -> chunks.get(k).data()[sign.ordinal()]).filter(Objects::nonNull).toList();
        double x = spots.stream().mapToInt(Spot::x).average().orElseThrow();
        double z = spots.stream().mapToInt(Spot::z).average().orElseThrow();
        return Collections.min(spots, Comparator.comparingDouble(s -> Math.hypot(s.x - x, s.z - z)));
    }
}
