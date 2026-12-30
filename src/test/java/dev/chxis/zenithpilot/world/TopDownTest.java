package dev.chxis.zenithpilot.world;

import org.junit.jupiter.api.Test;

import static dev.chxis.zenithpilot.world.FakeChunk.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TopDownTest {
    private static final BlockFacts FACTS = facts();

    @Test void drawsTheTopBlockWithSlopes() {
        // Climbs towards the south in the east half.
        byte[] colors = TopDown.draw(make(24, false, PLAINS, (x, y, z) -> y < 100 ? STONE : y <= 100 + (x < 8 ? 0 : z) ? GRASS : AIR), false, FACTS);
        assertEquals(1 << 2 | MapColors.NORMAL, colors[0]);
        assertEquals(1 << 2 | MapColors.HIGH, colors[7]);
    }

    @Test void grassOnTheGroundIsNotDrawn() {
        BlockFacts facts = facts();
        facts.set(30, "short_grass", 7, false, false);
        for (byte color : TopDown.draw(make(24, false, PLAINS, (x, y, z) -> y < 100 ? GRASS : y == 100 ? 30 : AIR), false, facts)) assertEquals(1 << 2 | MapColors.NORMAL, color);
    }

    @Test void deepWaterIsDarker() {
        byte[] colors = TopDown.draw(make(24, false, PLAINS, (x, y, z) -> y < (x < 8 ? 98 : 60) ? STONE : y < 100 ? WATER : AIR), false, FACTS);
        assertEquals(12 << 2 | MapColors.HIGH, colors[0]);
        assertEquals(12 << 2 | MapColors.LOW, colors[7]);
    }

    @Test void looksUnderTheNethersCeiling() {
        byte[] colors = TopDown.draw(make(16, false, WASTES, (x, y, z) -> y >= 120 && y < 128 ? BEDROCK : y < 40 ? NETHERRACK : AIR), true, FACTS);
        for (byte color : colors) assertEquals(35, (color & 255) >> 2);
    }

    @Test void nothingIsNothing() {
        for (byte color : TopDown.draw(make(16, false, END, (x, y, z) -> AIR), false, FACTS)) assertEquals(0, color);
        for (byte color : TopDown.draw(make(16, false, END, (x, y, z) -> y < 128 ? NETHERRACK : AIR), true, FACTS)) assertEquals(0, color);
    }
}
