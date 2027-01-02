package dev.chxis.stashfinder.finder;

import dev.chxis.stashfinder.core.StashHit.Kind;
import dev.chxis.stashfinder.finder.Sign.Group;
import dev.chxis.stashfinder.finder.Storage.Container;

import java.util.*;
import java.util.stream.Collectors;

/**
 * What a find is, and how sure it is that players left something worth a look there. Fixed points are added up, and the
 * reasons say which. They are chosen so that a big find always gets at least 40.
 *
 * @param reasons why it is called that, and the points
 */
record Rating(Kind kind, int score, List<String> reasons) {
    /** Chests and barrels near a base from which on they count as its storage. Smaller structures have up to three. */
    private static final int CHESTS = 6;

    /** @param signs blocks per {@link Sign} in and around it, by ordinal */
    static Rating of(StashTracker.Find f, int[] signs, Map<Group, Integer> limits) {
        Points points = new Points();
        if (!f.verdict().sure()) {
            points.add(20, "a few containers too many for a natural structure");
            return new Rating(Kind.STASH, points.total(), List.of(points.text()));
        }
        double valuables = share(signs, Group.VALUABLES, limits), built = share(signs, Group.BUILT, limits), farm = farm(signs, limits);
        int kinds = (valuables >= 1 ? 1 : 0) + (built >= 1 ? 1 : 0) + (farm >= 1 ? 1 : 0);
        List<Container> evidence = f.verdict().evidence();
        boolean shulkers = has(evidence, Storage.SHULKER), natural = f.verdict().structure() != null;
        boolean doubles = evidence.stream().filter(Container::half).count() >= 4;
        // A structure's own containers are in the evidence when none of them stands out. End cities have ender chests, and can be close together.
        boolean players = shulkers || natural && (doubles || has(evidence, Storage.ENDER_CHEST) && !f.verdict().structure().contains(Structure.END_CITY.label));

        points.add(50, "enough storage");
        if (shulkers) points.add(20, "shulker boxes");
        if (doubles) points.add(10, "double chests");
        if (f.big()) points.add(30, "three times the limit");
        else if (f.share() >= 2 && (!natural || players)) points.add(10, "twice the limit");
        if (kinds > 0) points.add(10, "other blocks of players around it");
        if (natural) points.add(players ? -10 : -20, "the blocks of a natural structure (" + f.verdict().structure() + ")");
        else if (f.verdict().nearly()) points.add(-10, "some blocks of a natural structure");

        if (kinds >= 2) return points.rate(Kind.BASE, "Called a base, because there is storage and also " + String.join(" and ", groups(valuables, built, farm)));
        if (farm >= 1 && !f.big() && !shulkers) return points.rate(Kind.FARM, "Called a farm, because there are many farm blocks around the storage");
        return points.rate(Kind.STASH, "Called a stash, because it is mostly storage");
    }

    /**
     * @param storage containers per {@link Storage.Group} in and around it, by ordinal
     * @param structure natural structures there, or null
     * @param sawAll  every chunk around it was received
     */
    static Rating of(BaseTracker.Find f, int[] storage, String structure, boolean sawAll, Map<Group, Integer> limits) {
        int[] signs = f.amounts();
        double valuables = share(signs, Group.VALUABLES, limits), built = share(signs, Group.BUILT, limits), farm = farm(signs, limits);
        long kinds = limits.keySet().stream().filter(g -> share(signs, g, limits) >= 1).count();
        int shulkers = storage[Storage.Group.SHULKERS.ordinal()], ender = storage[Storage.Group.ENDER_CHESTS.ordinal()], chests = storage[Storage.Group.CHESTS.ordinal()];
        // Chests and ender chests can belong to the structure.
        boolean stored = shulkers > 0 || structure == null && (ender > 0 || chests >= CHESTS);
        boolean never = limits.keySet().stream().anyMatch(g -> Sign.surePoints(signs, g) >= limits.get(g));

        Points points = new Points();
        points.add(30, "enough blocks of players");
        if (never) points.add(20, "enough of them never generate");
        if (kinds > 1) points.add(Math.min(20, 10 * ((int) kinds - 1)), "more than one sort of them");
        if (f.big()) points.add(30, "three times the limit");
        else if (limits.keySet().stream().anyMatch(g -> share(signs, g, limits) >= 2)) points.add(10, "twice the limit");
        if (stored) points.add(10, "storage around it");
        if (structure != null) points.add(never ? -10 : -20, "the blocks of a natural structure (" + structure + ")");

        if (farm >= 1 && farm >= valuables && farm >= built) return points.rate(Kind.FARM, "Called a farm, because it is mostly pistons, observers, slime or farmland");
        if (stored && (valuables >= 1 || built >= 1)) return points.rate(Kind.BASE, "Called a base, because there is storage around these blocks");
        if (home(signs) && structure == null && sawAll && shulkers + ender + chests == 0) {
            return points.rate(Kind.RUIN, "Called a ruin, because there are blocks of a home but no chest, barrel, shulker box or ender chest");
        }
        return points.rate(Kind.BUILT, "Someone built something here, but it isn't clear what");
    }

    /** These reasons, and then its own. */
    List<String> with(List<String> first) {
        List<String> all = new ArrayList<>(first);
        all.addAll(reasons);
        return all;
    }

    private static double share(int[] signs, Group g, Map<Group, Integer> limits) { return (double) Sign.points(signs, g) / limits.get(g); }

    /** Only what moves or grows. Hoppers, comparators and repeaters sort storage as well. */
    private static double farm(int[] signs, Map<Group, Integer> limits) {
        int moving = 0;
        for (Sign s : List.of(Sign.PISTONS, Sign.OBSERVERS, Sign.SLIME)) moving += Math.max(0, signs[s.ordinal()] - s.natural(signs));
        return Math.max((double) moving / limits.get(Group.REDSTONE), share(signs, Group.FARMLAND, limits));
    }

    private static boolean home(int[] signs) { return signs[Sign.ENCHANTING_TABLE.ordinal()] + signs[Sign.ANVIL.ordinal()] + signs[Sign.JUKEBOX.ordinal()] > 0; }

    private static boolean has(List<Container> in, Storage type) { return in.stream().anyMatch(c -> c.type() == type); }

    private static List<String> groups(double valuables, double built, double farm) {
        List<String> names = new ArrayList<>();
        if (valuables >= 1) names.add(Group.VALUABLES.label);
        if (built >= 1) names.add(Group.BUILT.label);
        if (farm >= 1) names.add("farm blocks");
        return names;
    }

    private static final class Points {
        private final Map<String, Integer> parts = new LinkedHashMap<>();

        void add(int points, String why) { parts.put(why, points); }

        int total() { return Math.clamp(parts.values().stream().mapToInt(Integer::intValue).sum(), 1, 100); }

        /** e.g. "Score 60 of 100 (enough storage 50, double chests 10)" */
        String text() { return "Score " + total() + " of 100 (" + parts.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", ")) + ")"; }

        Rating rate(Kind kind, String why) { return new Rating(kind, total(), List.of(why, text())); }
    }
}
