package dev.chxis.zenithpilot.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FillerTest {
    @Test void whatItUses() {
        for (String name : new String[]{"cobblestone", "netherrack", "dirt", "stone", "oak_planks", "crimson_planks", "end_stone", "white_wool", "glass", "terracotta", "blue_concrete", "nether_bricks", "oak_log", "quartz_block"})
            assertTrue(Filler.is(name), name);
    }

    @Test void whatItNeverUses() {
        for (String name : new String[]{"shulker_box", "red_shulker_box", "ender_chest", "chest", "barrel", "furnace", "hopper", "red_bed", "sand", "gravel", "red_concrete_powder", "tnt", "magma_block", "soul_sand",
            "ice", "packed_ice", "stone_slab", "oak_stairs", "snow", "diamond_ore", "nether_gold_ore", "ancient_debris", "netherite_block", "diamond_block", "emerald_block", "gold_block", "iron_block", "lapis_block",
            "beacon", "spawner", "crying_obsidian", "obsidian", "bedrock", "crafting_table", "respawn_anchor", "infested_stone", "torch", "lava", "air", "firework_rocket", "unknown", "anvil", "piston", "cactus", "slime_block"})
            assertFalse(Filler.is(name), name);
    }

    /** Cheap and quick first, and what burns last. */
    @Test void order() {
        String[] order = {"netherrack", "dirt", "stone", "cobblestone", "glass", "nether_bricks", "white_wool", "oak_planks"};
        for (int i = 1; i < order.length; i++) assertTrue(Filler.rank(order[i - 1]) < Filler.rank(order[i]), order[i - 1] + " before " + order[i]);
        assertTrue(Filler.rank("oak_planks") < Filler.NONE);
    }
}
