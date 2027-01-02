package dev.chxis.stashfinder.finder;

import dev.chxis.stashfinder.finder.Storage.Container;
import dev.chxis.stashfinder.finder.Structure.Heights;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Decides whether a cluster is a stash or just a structure's natural containers. When unsure it is logged.
 *
 * @param sure      false when only a few containers don't fit the structure, so it is probably natural
 * @param structure recognised structures, or null
 * @param nearly    some of the blocks of a structure are there, but too few to treat it as one
 * @param evidence  the containers that point to players, or all of them
 */
record Verdict(boolean log, boolean sure, String structure, boolean nearly, List<String> reasons, List<Container> evidence) {
    /** Containers beyond what a structure explains, before it may be a sign of players. Only reaching a limit is a sure sign. */
    private static final int EXTRA = 6;

    /**
     * @param markers       heights of the structure blocks seen in and around the cluster
     * @param spawnerChunks chunks with a monster spawner, each allowing one dungeon
     */
    static Verdict of(List<Container> all, Map<String, Heights> markers, int spawnerChunks, Limits limits) {
        List<String> reasons = new ArrayList<>();
        for (var limit : limits.amounts().entrySet()) {
            long n = all.stream().filter(c -> c.type().group == limit.getKey()).count();
            if (n >= limit.getValue()) reasons.add(n + " " + limit.getKey().label + " (limit " + limit.getValue() + ")");
        }

        List<Structure> found = new ArrayList<>();
        String nearMiss = null;
        for (Structure s : Structure.values()) {
            String[] match = s.match(markers);
            List<String> seen = Arrays.stream(match).filter(Objects::nonNull).map(Verdict::words).toList();
            if (match[0] != null && seen.size() >= s.needed) found.add(s);
            else if (nearMiss == null && seen.size() >= 2 && seen.size() >= s.needed - 1) {
                nearMiss = "Some blocks also occur in " + a(s.label) + " (" + String.join(", ", seen) + "), but "
                        + (match[0] == null ? "there is no " + Arrays.stream(s.groups[0]).map(Verdict::words)
                                .collect(Collectors.joining(" or ")) : "too few of its other blocks")
                        + ", so it was not treated as one";
            }
        }
        if (found.isEmpty()) {
            reasons.add(nearMiss != null ? nearMiss : "No natural structure recognised here");
            return new Verdict(true, true, null, nearMiss != null, reasons, all);
        }

        String label = found.stream().map(s -> s.label).collect(Collectors.joining(" and "));
        String name = found.stream().map(s -> a(s.label)).collect(Collectors.joining(" and "));
        List<Container> evidence = new ArrayList<>();
        List<String> signs = new ArrayList<>();

        List<Container> shulkers = only(all, Storage.SHULKER);
        if (!shulkers.isEmpty()) {
            signs.add("Shulker boxes never generate naturally (" + shulkers.size() + " here)");
            evidence.addAll(shulkers);
        }
        List<Container> enderChests = only(all, Storage.ENDER_CHEST);
        if (enderChests.size() > found.stream().mapToInt(s -> s.enderChests).sum()) {
            signs.add("More ender chests (" + enderChests.size() + ") than generate in " + name);
            evidence.addAll(enderChests);
        }
        List<Container> halves = all.stream().filter(Container::half).toList();
        if (halves.size() >= 4 && found.stream().noneMatch(s -> s.hasDoubleChests)) {
            signs.add(halves.size() / 2 + " double chests, but " + name + " only generates single ones");
            evidence.addAll(halves);
        }

        // What is left without the structure's own containers has to reach a limit by itself.
        boolean sure = !signs.isEmpty();

        List<Heights> spans = found.stream().map(s -> s.span(markers)).toList();
        List<Container> inside = new ArrayList<>(), outside = new ArrayList<>();
        for (Container c : all) {
            if (c.type() == Storage.SHULKER || c.type() == Storage.ENDER_CHEST) continue;
            if (spans.stream().anyMatch(h -> c.y() >= h.min() && c.y() <= h.max())) inside.add(c);
            else if (c.type().group == Storage.Group.CHESTS) outside.add(c);
        }
        int chests = 0, barrels = 0, hoppers = 0, dispensers = 0;
        for (Structure s : found) {
            chests += s == Structure.DUNGEON ? s.chests * Math.max(1, spawnerChunks) : s.chests;
            barrels += s.barrels;
            hoppers += s.hoppers;
            dispensers += s.dispensers;
        }
        if (found.contains(Structure.MANSION)) {
            chests += Structure.mansionRoomChests(only(inside, Storage.CHEST).stream().map(Container::y).toList());
        }
        int extraChests = Math.max(0, only(inside, Storage.CHEST, Storage.TRAPPED_CHEST).size() - chests);
        int extraBarrels = Math.max(0, only(inside, Storage.BARREL).size() - barrels);
        int left = outside.size() + extraChests + extraBarrels;
        Integer chestLimit = limits.amounts().get(Storage.Group.CHESTS);
        if (left >= (chestLimit == null ? EXTRA : Math.min(EXTRA, chestLimit))) {
            sure |= chestLimit != null && left >= chestLimit;
            if (!outside.isEmpty()) {
                signs.add(outside.size() + " chests or barrels are well above or below what belongs to " + name);
                evidence.addAll(outside);
            }
            if (extraChests > 0) signs.add(extraChests + " more chests than " + name + " generates (at most about " + chests + ")");
            if (extraBarrels > 0) signs.add(extraBarrels + " more barrels than " + name + " generates (at most about " + barrels + ")");
        }
        // Only when these limits are on; a stash isn't recognised by its hoppers otherwise.
        sure |= extra(signs, limits, all, inside, Storage.HOPPER, hoppers, name);
        sure |= extra(signs, limits, all, inside, Storage.DISPENSER, dispensers, name);

        if (signs.isEmpty()) {
            reasons.add("The blocks look like " + name + ", and the containers fit what generates there");
            return new Verdict(false, true, label, false, reasons, all);
        }
        reasons.add("The blocks look like " + name + (sure ? ", but there are signs of players" : ", and only a few containers don't fit"));
        reasons.addAll(signs);
        return new Verdict(true, sure, label, false, reasons, evidence.isEmpty() ? all : evidence);
    }

    /** @return whether these alone reach their limit */
    private static boolean extra(List<String> signs, Limits limits, List<Container> all, List<Container> inside,
                              Storage type, int natural, String name) {
        Integer limit = limits.amounts().get(type.group);
        int extra = only(all, type).size() - Math.min(natural, only(inside, type).size());
        if (limit != null && extra >= Math.min(EXTRA, limit)) {
            signs.add(extra + " more " + type.label + " than " + name + " generates (at most about " + natural + ")");
        }
        return limit != null && extra >= limit;
    }

    private static List<Container> only(List<Container> all, Storage... types) {
        return all.stream().filter(c -> List.of(types).contains(c.type())).toList();
    }

    private static String a(String label) { return ("aeiou".indexOf(label.charAt(0)) >= 0 ? "an " : "a ") + label; }

    private static String words(String block) { return block.replace('_', ' '); }
}
