package dev.chxis.stashfinder.finder;

import java.util.*;

/**
 * Natural structures, recognised by a combination of blocks.
 * The amounts are the highest seen when generating 60-150 of each with Minecraft 1.21.11's own generator, plus some
 * headroom. Structures with three natural chests or fewer (shipwrecks, outposts, igloos...) can't reach a sensible limit.
 */
enum Structure {
    // Trial spawners and vaults can't be obtained by players.
    TRIAL_CHAMBER("trial chamber", 45, 3, 12, 35, 25, 80, 0, false,
            "trial_spawner|vault",
            "tuff_bricks|chiseled_tuff_bricks|polished_tuff",
            "waxed_copper_block|waxed_oxidized_copper|waxed_oxidized_cut_copper"),
    ANCIENT_CITY("ancient city", 0, 4, 42, 0, 0, 0, 0, false,
            "reinforced_deepslate|sculk_shrieker",
            "deepslate_tiles|deepslate_bricks",
            "gray_wool",
            "soul_lantern|polished_basalt",
            "sculk|sculk_vein|sculk_catalyst"),
    VILLAGE("village", 320, 4, 15, 12, 0, 0, 0, false,
            "bell",
            "dirt_path|smooth_sandstone",
            "farmland|hay_block|composter",
            "white_bed|yellow_bed|cyan_bed|green_bed|lime_bed|blue_bed|purple_bed|red_bed|orange_bed",
            "blast_furnace|smoker|lectern|brewing_stand|cartography_table|fletching_table|smithing_table|grindstone"
                    + "|loom|stonecutter|cauldron|water_cauldron"),
    // Mineshaft loot is in chest minecarts, which are entities and not counted.
    MINESHAFT("mineshaft", 320, 4, 0, 0, 0, 0, 0, false,
            "rail", "cobweb", "oak_planks|dark_oak_planks", "oak_fence|dark_oak_fence"),
    DUNGEON("dungeon", 320, 3, 2, 0, 0, 0, 0, false,
            "spawner", "mossy_cobblestone", "cobblestone"),
    STRONGHOLD("stronghold", 70, 4, 14, 0, 0, 0, 0, false,
            "end_portal_frame|infested_stone_bricks",
            "stone_bricks", "cracked_stone_bricks|mossy_stone_bricks", "iron_bars|iron_door"),
    // Has no unobtainable block, so nearly the whole material list must be there.
    // The amount is without its rooms full of chests, see mansionRoomChests.
    MANSION("woodland mansion", 320, 8, 14, 0, 0, 0, 0, true,
            "dark_oak_log", "dark_oak_planks", "birch_planks", "cobblestone_stairs", "cobblestone_wall",
            "red_carpet|white_carpet", "white_wool|light_gray_wool|black_wool", "polished_andesite|smooth_stone_slab",
            "dark_oak_stairs"),
    DESERT_TEMPLE("desert temple", 320, 5, 4, 0, 0, 0, 0, false,
            "tnt", "stone_pressure_plate", "chiseled_sandstone", "orange_terracotta", "blue_terracotta"),
    BASTION("bastion", 320, 4, 18, 0, 0, 0, 0, true,
            "gilded_blackstone|gold_block", "polished_blackstone_bricks", "cracked_polished_blackstone_bricks",
            "blackstone", "basalt|polished_basalt"),
    FORTRESS("nether fortress", 320, 3, 14, 0, 0, 0, 0, false,
            "nether_bricks", "nether_brick_fence", "spawner|nether_wart|nether_brick_stairs"),
    END_CITY("end city", 320, 4, 14, 0, 0, 0, 5, false,
            "purpur_block", "purpur_pillar", "end_stone_bricks", "purpur_stairs", "magenta_stained_glass|end_rod");

    /** Height of the blocks seen, from the chunk sections they are in. */
    record Heights(int min, int max) {
        Heights merge(Heights o) { return new Heights(Math.min(min, o.min), Math.max(max, o.max)); }
    }

    static final Set<String> MARKER_BLOCKS = new HashSet<>();
    static {
        for (Structure s : values()) for (String[] group : s.groups) MARKER_BLOCKS.addAll(List.of(group));
    }

    final String label;
    /** Blocks above this height never belong to it. */
    final int maxY;
    /** How many of the groups must be present. The first is always required. */
    final int needed;
    final int chests, barrels, hoppers, dispensers, enderChests;
    final boolean hasDoubleChests;
    final String[][] groups;

    Structure(String label, int maxY, int needed, int chests, int barrels, int hoppers, int dispensers,
              int enderChests, boolean hasDoubleChests, String... groups) {
        this.label = label;
        this.maxY = maxY;
        this.needed = needed;
        this.chests = chests;
        this.barrels = barrels;
        this.hoppers = hoppers;
        this.dispensers = dispensers;
        this.enderChests = enderChests;
        this.hasDoubleChests = hasDoubleChests;
        this.groups = Arrays.stream(groups).map(g -> g.split("\\|")).toArray(String[][]::new);
    }

    /**
     * How many of these chests can be a mansion's chest rooms. There are two kinds, each always the same: 14 chests on
     * each of three levels two blocks apart, or 26 on one level.
     *
     * @param heights Y of each chest
     */
    static int mansionRoomChests(List<Integer> heights) {
        Map<Integer, Integer> levels = new TreeMap<>();
        for (int y : heights) levels.merge(y, 1, Integer::sum);
        int inRooms = 0;
        for (int y : levels.keySet()) {
            int rooms = Math.min(levels.get(y), Math.min(levels.getOrDefault(y + 2, 0), levels.getOrDefault(y + 4, 0))) / 14;
            if (rooms == 0) continue;
            for (int level = y; level <= y + 4; level += 2) levels.merge(level, -14 * rooms, Integer::sum);
            inRooms += 42 * rooms;
        }
        for (int n : levels.values()) inRooms += n / 26 * 26;
        return inRooms;
    }

    /** One seen block name per matching group; null for a group that is missing. */
    String[] match(Map<String, Heights> seen) {
        String[] found = new String[groups.length];
        for (int i = 0; i < groups.length; i++) {
            for (String block : groups[i]) {
                Heights h = seen.get(block);
                if (h != null && h.min <= maxY) { found[i] = block; break; }
            }
        }
        return found;
    }

    /** Whether enough of its blocks are there. */
    private boolean isIn(Map<String, Heights> seen) {
        String[] match = match(seen);
        return match[0] != null && Arrays.stream(match).filter(Objects::nonNull).count() >= needed;
    }

    /** The structures among these blocks in words, or null. */
    static String names(Map<String, Heights> seen) {
        List<String> names = Arrays.stream(values()).filter(s -> s.isIn(seen)).map(s -> s.label).toList();
        return names.isEmpty() ? null : String.join(" and ", names);
    }

    /** Heights where its natural containers can be. */
    Heights span(Map<String, Heights> seen) {
        Heights span = null;
        for (String[] group : groups) for (String block : group) {
            Heights h = seen.get(block);
            if (h != null && h.min <= maxY) span = span == null ? h : span.merge(h);
        }
        return new Heights(span.min - 4, Math.min(span.max + 4, maxY));
    }
}
