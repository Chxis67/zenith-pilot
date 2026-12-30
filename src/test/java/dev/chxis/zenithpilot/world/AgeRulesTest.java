package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.geysermc.mcprotocollib.protocol.data.game.chunk.ChunkSection;
import org.junit.jupiter.api.Test;

import static dev.chxis.zenithpilot.world.FakeChunk.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgeRulesTest {
    private static final BlockFacts FACTS = facts();
    /** Counted from -64: deepslate below 0, both up to 8, stone to 64 and grass on top. */
    private static final Blocks LAND = (x, y, z) -> y < 64 ? DEEPSLATE : y < 72 && (x * 7 + z * 13 + y * 5) % 8 >= y - 64 ? DEEPSLATE : y < 128 ? STONE : y == 128 ? GRASS : AIR;
    private static final Blocks LAND_112 = (x, y, z) -> y < 64 ? DEEPSLATE : y < 128 ? STONE : y == 128 ? GRASS : AIR;
    private static final Blocks NETHER = (x, y, z) -> y < 100 ? (x + y * 3 + z * 5) % 97 == 0 ? GOLD_ORE : NETHERRACK : AIR;
    private static final Blocks NETHER_112 = (x, y, z) -> y < 100 ? NETHERRACK : AIR;
    private static final Blocks ISLAND = (x, y, z) -> y > 40 && y < 60 ? END_STONE : AIR;

    private static Age overworld(ChunkSection[] sections) { return AgeRules.age(sections, -4, "overworld", 5, 5, FACTS, BIOMES); }

    @Test void landJustMadeIsNew() {
        assertEquals(Age.NEW, overworld(make(24, true, FOREST, LAND)));
        assertEquals(Age.NEW, overworld(make(24, true, PLAINS, LAND)));
    }

    @Test void landFromDiskIsOld() {
        assertEquals(Age.OLD, overworld(make(24, false, FOREST, LAND)));
        assertEquals(Age.OLD, overworld(make(24, false, PLAINS, LAND)));
    }

    @Test void aFewChangedBlocksDontMakeItNew() {
        ChunkSection[] sections = make(24, false, FOREST, LAND);
        // Air is put at the end of the list, and the first block of a section is dug out.
        for (ChunkSection s : sections) s.setBlock(0, 0, 0, AIR);
        sections[5].setBlock(3, 3, 3, WATER);
        assertEquals(Age.OLD, overworld(sections));
    }

    @Test void blocksCountMoreThanBiomes() {
        ChunkSection[] fresh = make(24, true, FOREST, LAND), read = make(24, false, FOREST, LAND);
        for (int i = 0; i < 24; i++) fresh[i].setBiomeData(read[i].getBiomeData());
        assertEquals(Age.NEW, overworld(fresh));
    }

    @Test void noDeepslateAboveZeroIsFrom112() {
        assertEquals(Age.OLD_1_12, overworld(make(24, false, FOREST, LAND_112)));
        // The game puts air first when it changes such a chunk to the new format, and it's still old.
        assertEquals(Age.OLD_1_12, overworld(make(24, true, FOREST, LAND_112)));
    }

    @Test void waterAndAirAloneAreNotFrom112() {
        assertEquals(Age.OLD, overworld(make(24, false, FOREST, (x, y, z) -> y < 120 ? WATER : AIR)));
    }

    @Test void emptyPlainsTellNothing() {
        assertEquals(Age.UNKNOWN, overworld(make(24, true, PLAINS, (x, y, z) -> AIR)));
        assertEquals(Age.UNKNOWN, overworld(make(24, false, PLAINS, (x, y, z) -> AIR)));
    }

    @Test void nether() {
        assertEquals(Age.NEW, AgeRules.age(make(16, true, WASTES, NETHER), 0, "the_nether", 5, 5, FACTS, BIOMES));
        assertEquals(Age.OLD, AgeRules.age(make(16, false, WASTES, NETHER), 0, "the_nether", 5, 5, FACTS, BIOMES));
        assertEquals(Age.OLD_1_12, AgeRules.age(make(16, false, WASTES, NETHER_112), 0, "the_nether", 5, 5, FACTS, BIOMES));
        assertEquals(Age.OLD, AgeRules.age(make(16, false, FOREST, NETHER_112), 0, "the_nether", 5, 5, FACTS, BIOMES));
    }

    @Test void end() {
        assertEquals(Age.NEW, AgeRules.age(make(16, true, HIGHLANDS, ISLAND), 0, "the_end", 900, 5, FACTS, BIOMES));
        assertEquals(Age.OLD, AgeRules.age(make(16, false, HIGHLANDS, ISLAND), 0, "the_end", 900, 5, FACTS, BIOMES));
        // Empty space has biomes too.
        assertEquals(Age.NEW, AgeRules.age(make(16, true, HIGHLANDS, (x, y, z) -> AIR), 0, "the_end", 900, 5, FACTS, BIOMES));
        assertEquals(Age.OLD_1_12, AgeRules.age(make(16, false, END, ISLAND), 0, "the_end", 900, 5, FACTS, BIOMES));
        assertEquals(Age.OLD, AgeRules.age(make(16, false, END, ISLAND), 0, "the_end", 5, 5, FACTS, BIOMES));
    }

    @Test void flowingWaterIsSeen() {
        assertFalse(AgeRules.hasFlown(make(24, true, PLAINS, (x, y, z) -> y < 100 ? WATER : AIR), FACTS));
        assertTrue(AgeRules.hasFlown(make(24, true, PLAINS, (x, y, z) -> y < 100 ? FLOWING : AIR), FACTS));
    }
}
