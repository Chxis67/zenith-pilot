package dev.chxis.zenithpilot.fly;

import com.zenith.mc.block.BlockRegistry;
import dev.chxis.zenithpilot.ground.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

/** What it takes the blocks for that lie around portals. */
class WorldBlocksTest {
    private static Kind first(String name) {
        var b = BlockRegistry.REGISTRY.get(name);
        assertNotNull(b, name);
        // The first ones of many are under water.
        int s = b.minStateId();
        while (s < b.maxStateId() && WorldBlocks.kind(b, s) == Kind.WATER) s++;
        return WorldBlocks.kind(b, s);
    }

    @ParameterizedTest
    @CsvSource({
        // a floor
        "mud,LOW", "soul_sand,LOW", "farmland,LOW", "dirt_path,LOW", "netherrack,GROUND", "soul_soil,GROUND", "sand,SAND", "stone_bricks,BLOCK", "muddy_mangrove_roots,BLOCK", "mangrove_leaves,BLOCK",
        // in the way, and dug when there is no other way out
        "stone_slab,SCRAP", "white_carpet,SCRAP", "moss_carpet,SCRAP", "lantern,SCRAP", "soul_lantern,SCRAP", "chain,SCRAP", "nether_brick_fence,SCRAP", "blackstone_wall,SCRAP", "blackstone_stairs,SCRAP", "vine,SCRAP", "bamboo,SCRAP",
        // somebody's, or not to be dug
        "chest,PART", "ender_chest,PART", "oak_door,PART", "bedrock,PART", "enchanting_table,PART", "oak_fence_gate,PART",
        // dangerous
        "honey_block,HARM", "ice,ICE", "packed_ice,ICE", "blue_ice,ICE", "frosted_ice,HARM", "magma_block,HARM", "powder_snow,HARM", "cactus,HARM", "sweet_berry_bush,HARM", "wither_rose,HARM", "cobweb,HARM", "fire,FIRE", "lava,LAVA",
        // nothing
        "short_grass,PLANT", "crimson_roots,PLANT", "nether_sprouts,PLANT", "twisting_vines,SCRAP", "weeping_vines_plant,SCRAP", "cave_vines,SCRAP"
    })
    void kinds(String name, Kind kind) { assertEquals(kind, first(name)); }

    /** One layer is nothing, seven are in the way, and the eighth is a floor, 14/16 high. */
    @Test void snow() {
        var snow = BlockRegistry.REGISTRY.get("snow");
        assertEquals(Kind.PLANT, WorldBlocks.kind(snow, snow.minStateId()));
        assertEquals(Kind.SCRAP, WorldBlocks.kind(snow, snow.minStateId() + 3));
        assertEquals(Kind.LOW, WorldBlocks.kind(snow, snow.minStateId() + 7));
    }
}
