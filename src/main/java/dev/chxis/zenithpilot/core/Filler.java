package dev.chxis.zenithpilot.core;

import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockRegistry;

import java.util.Set;

import static com.zenith.Globals.BLOCK_DATA;

/**
 * Which blocks may be used up for corners and steps: any full one that stays where it is put. Obsidian isn't one of them,
 * and is only used when there is nothing else.
 */
public final class Filler {
    /** What isn't filler. */
    public static final int NONE = Integer.MAX_VALUE;
    private static final int OTHER = 1000, BURNS = 2000;
    /** What people dig up anyway. */
    private static final Set<String> CHEAP = Set.of("netherrack", "dirt", "coarse_dirt", "rooted_dirt", "cobblestone", "stone", "andesite", "diorite", "granite", "tuff", "deepslate",
        "cobbled_deepslate", "blackstone", "basalt", "smooth_basalt", "sandstone", "red_sandstone", "end_stone");
    /** A click on them does something, they hurt, slide or blow up, or give off a signal. */
    private static final Set<String> TRICKY = Set.of("crafting_table", "note_block", "cartography_table", "smithing_table", "fletching_table", "loom", "respawn_anchor", "lodestone", "magma_block",
        "ice", "packed_ice", "blue_ice", "frosted_ice", "slime_block", "tnt", "observer", "redstone_block", "redstone_lamp", "target", "soul_sand", "soul_soil", "wet_sponge", "obsidian");
    private static final Set<String> VALUABLE = Set.of("ancient_debris", "netherite_block", "diamond_block", "emerald_block", "gold_block", "iron_block", "lapis_block", "raw_gold_block", "raw_iron_block",
        "crying_obsidian", "gilded_blackstone", "budding_amethyst", "reinforced_deepslate");
    private static final Set<String> BURNING = Set.of("bookshelf", "hay_block", "coal_block", "dried_kelp_block", "bee_nest", "beehive");

    private Filler() { }

    /** Too hard for the fireball of a ghast, unlike netherrack. */
    private static final Set<String> HARD = Set.of("cobblestone", "stone", "andesite", "diorite", "granite", "tuff", "deepslate", "cobbled_deepslate", "blackstone", "basalt", "smooth_basalt", "end_stone");

    public static boolean hard(String name) { return HARD.contains(name) && is(name); }

    /** The lowest is used first: cheap ones, then others, then those that burn, and the quickest to dig out again of each. */
    public static int rank(String name) {
        Block b = BlockRegistry.REGISTRY.get(name);
        if (b == null || b.isAir() || b.fallingBlock() || b.blockEntityType() != null || b.destroySpeed() < 0) return NONE;
        if (TRICKY.contains(name) || VALUABLE.contains(name) || name.endsWith("_ore") || name.startsWith("infested_")) return NONE;
        for (int s = b.minStateId(); s <= b.maxStateId(); s++) if (!BLOCK_DATA.isShapeFullBlock(s) || BLOCK_DATA.getFluidState(s) != null) return NONE;
        return (CHEAP.contains(name) ? 0 : burns(name) ? BURNS : OTHER) + Math.min(OTHER - 1, Math.round(b.destroySpeed() * 10));
    }

    public static boolean is(String name) { return rank(name) != NONE; }

    private static boolean burns(String name) {
        if (name.contains("crimson") || name.contains("warped")) return false;
        return BURNING.contains(name) || name.endsWith("_planks") || name.endsWith("_wool") || name.endsWith("_log") || name.endsWith("_wood") || name.endsWith("_leaves") || name.endsWith("bamboo_block")
            || name.equals("bamboo_mosaic");
    }
}
