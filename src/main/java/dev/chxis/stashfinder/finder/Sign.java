package dev.chxis.stashfinder.finder;

import java.util.*;

/**
 * Blocks that point to a base. Most never generate. Of the others only the amount above {@link #natural} counts, which
 * is more than any structure had when generating 150 of each with Minecraft 1.21.11's own generator.
 */
enum Sign {
    BEACON("beacons", Group.VALUABLES, 2, 0, "beacon"),
    ENCHANTING_TABLE("enchanting tables", Group.VALUABLES, 2, 0, "enchanting_table"),
    CONDUIT("conduits", Group.VALUABLES, 2, 0, "conduit"),
    DRAGON_EGG("dragon eggs", Group.VALUABLES, 2, 0, "dragon_egg"),
    NETHERITE("netherite blocks", Group.VALUABLES, 2, 0, "netherite_block"),
    RESPAWN_ANCHOR("respawn anchors", Group.VALUABLES, 1, 0, "respawn_anchor"),
    LODESTONE("lodestones", Group.VALUABLES, 1, 0, "lodestone"),
    // Damaged anvils generate, the others don't.
    ANVIL("anvils", Group.VALUABLES, 1, 0, "anvil|chipped_anvil"),
    JUKEBOX("jukeboxes", Group.VALUABLES, 1, 0, "jukebox"),
    MINERALS("mineral blocks", Group.VALUABLES, 1, 0, "emerald_block|iron_block"),
    HEADS("heads", Group.VALUABLES, 1, 0, "creeper_head|zombie_head|player_head|player_wall_head|dragon_head"
            + "|wither_skeleton_skull|wither_skeleton_wall_skull|piglin_head"),

    PISTONS("pistons", Group.REDSTONE, 1, 8, "piston|sticky_piston"),
    OBSERVERS("observers", Group.REDSTONE, 1, 0, "observer"),
    HOPPERS("hoppers", Group.REDSTONE, 1, 30, "hopper"),
    COMPARATORS("comparators", Group.REDSTONE, 1, 14, "comparator"),
    REPEATERS("repeaters", Group.REDSTONE, 1, 20, "repeater"),
    CRAFTERS("crafters", Group.REDSTONE, 1, 0, "crafter"),
    SLIME("slime and honey blocks", Group.REDSTONE, 1, 0, "slime_block|honey_block"),
    LAMPS("redstone lamps", Group.REDSTONE, 1, 36, "redstone_lamp|daylight_detector"),

    CONCRETE("concrete", Group.BUILT, 1, 50, colours("concrete") + "|" + colours("concrete_powder")),
    // Without the colours that structures have a lot of: a mansion alone has up to 1300 wool and 900 plain glass.
    GLASS("stained glass", Group.BUILT, 1, 40, "tinted_glass|" + coloursExcept("stained_glass", "light_gray", "magenta")
            + "|" + coloursExcept("stained_glass_pane", "brown", "yellow", "white")),
    WOOL("wool", Group.BUILT, 1, 70, "magenta_wool|pink_wool|purple_wool|lime_wool|yellow_wool|green_wool|red_wool"),
    GLAZED("glazed terracotta", Group.BUILT, 1, 30,
            coloursExcept("glazed_terracotta", "black", "light_gray", "orange", "yellow", "light_blue")),
    QUARTZ("quartz", Group.BUILT, 1, 20, "quartz_block|quartz_bricks|quartz_pillar|chiseled_quartz_block|smooth_quartz"
            + "|quartz_stairs|quartz_slab|smooth_quartz_stairs|smooth_quartz_slab"),
    WOOD("wood that never generates", Group.BUILT, 1, 0, wood("cherry", "mangrove", "bamboo", "pale_oak", "crimson", "warped")),

    FARMLAND("farmland", Group.FARMLAND, 1, 0, "farmland"),
    /** Counts for nothing itself, but tells whether fields can belong to a village. */
    VILLAGE("village blocks", null, 0, 0, "dirt_path|bell");

    enum Group {
        VALUABLES("valuable blocks"), REDSTONE("farm and redstone blocks"), BUILT("player-built blocks"), FARMLAND("farmland");

        final String label;
        Group(String label) { this.label = label; }
    }

    /** A savanna village had up to 870. Without a village, a mansion has the most: 160. */
    private static final int VILLAGE_FARMLAND = 1200;
    static final int COUNT = values().length;
    private static final Sign[] ALL = values();

    final String label;
    final Group group;
    /** How much one block counts towards the limit. */
    final int weight;
    private final int natural;
    final List<String> blocks;

    Sign(String label, Group group, int weight, int natural, String blocks) {
        this.label = label;
        this.group = group;
        this.weight = weight;
        this.natural = natural;
        this.blocks = List.of(blocks.split("\\|"));
    }

    /** How many of these structures can explain, given everything seen there. */
    int natural(int[] amounts) {
        return this == FARMLAND && amounts[VILLAGE.ordinal()] > 0 ? VILLAGE_FARMLAND : natural;
    }

    /** Points per group for these amounts per sign. */
    static int points(int[] amounts, Group group) {
        int points = 0;
        for (Sign s : ALL) if (s.group == group) points += s.weight * Math.max(0, amounts[s.ordinal()] - s.natural(amounts));
        return points;
    }

    /** The part of those points from blocks that never generate. Farmland does, in villages. */
    static int surePoints(int[] amounts, Group group) {
        int points = 0;
        for (Sign s : ALL) if (s.group == group && s.natural == 0 && s != FARMLAND) points += s.weight * amounts[s.ordinal()];
        return points;
    }

    private static String colours(String block) { return coloursExcept(block); }

    private static String coloursExcept(String block, String... not) {
        StringJoiner names = new StringJoiner("|");
        for (String c : ("white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black").split(" ")) {
            if (!List.of(not).contains(c)) names.add(c + "_" + block);
        }
        return names.toString();
    }

    private static String wood(String... kinds) {
        StringJoiner names = new StringJoiner("|");
        for (String kind : kinds) for (String shape : List.of("planks", "stairs", "slab", "fence", "door", "trapdoor")) names.add(kind + "_" + shape);
        return names.toString();
    }
}
