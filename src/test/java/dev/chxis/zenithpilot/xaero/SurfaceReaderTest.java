package dev.chxis.zenithpilot.xaero;

import org.junit.jupiter.api.Test;

import static dev.chxis.zenithpilot.xaero.MadeUp.BLOCKS;
import static dev.chxis.zenithpilot.xaero.MadeUp.state;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What is expected here follows from Xaero's MapWriter. Map Link compares whole made-up chunks with the real one. */
class SurfaceReaderTest {
    private static final int AT = 5 << 4 | 9;

    private static MadeUp.Chunk flat() {
        int stone = state("stone");
        return new MadeUp.Chunk(-3, 7, -4, 24).fill((x, y, z) -> y <= 100 ? stone : 0);
    }

    private static Surface with(Object... heightsAndStates) {
        MadeUp.Chunk c = flat();
        for (int i = 0; i < heightsAndStates.length; i += 2) c.set(5, (int) heightsAndStates[i], 9, state((String) heightsAndStates[i + 1]));
        return c.read(false, 0);
    }

    @Test void plainGround() {
        Surface s = flat().read(false, 0);
        for (int i = 0; i < 256; i++) {
            assertEquals("stone", BLOCKS.name(s.state[i]));
            assertEquals(36, s.height[i]);
            assertEquals(36, s.top[i]);
            assertEquals(0, s.overs[i]);
        }
        assertEquals(1, s.biomes.length);
    }

    @Test void smallThingsAreNotSeenButFlowersAre() {
        assertEquals("stone", BLOCKS.name(with(101, "torch").state[AT]));
        assertEquals("stone", BLOCKS.name(with(101, "short_grass").state[AT]));
        assertEquals("poppy", BLOCKS.name(with(101, "poppy").state[AT]));
        assertEquals(37, with(101, "poppy").height[AT]);
        // Glass isn't seen, but the same thing in a colour is.
        assertEquals(0, with(101, "glass").overs[AT]);
        assertEquals(1, with(101, "red_stained_glass").overs[AT]);
    }

    @Test void waterLiesOverTheGround() {
        Surface s = with(100, "water[level=0]", 99, "water[level=0]", 98, "sand");
        assertEquals("sand", BLOCKS.name(s.state[AT]));
        assertEquals(34, s.height[AT]);
        assertEquals(36, s.top[AT]);
        assertEquals(1, s.overs[AT]);
        assertEquals(Surface.over(BLOCKS.water, 2, 0), s.over[0]);
    }

    @Test void deepWaterIsDarkAndHasABottom() {
        MadeUp.Chunk c = flat();
        for (int y = 60; y <= 100; y++) c.set(5, y, 9, BLOCKS.water);
        Surface s = c.read(false, 0);
        assertEquals("stone", BLOCKS.name(s.state[AT]));
        assertEquals(59 - 64, s.height[AT]);
        assertEquals(Surface.over(BLOCKS.water, 15, 0), s.over[0]);
    }

    @Test void differentLayersAreKeptApart() {
        Surface s = with(110, "red_stained_glass", 108, "blue_stained_glass", 107, "blue_stained_glass", 106, "ice");
        assertEquals(3, s.overs[AT]);
        assertEquals("red_stained_glass", BLOCKS.name(s.over[0] & 0xffff));
        assertEquals("blue_stained_glass", BLOCKS.name(s.over[1] & 0xffff));
        assertEquals("ice", BLOCKS.name(s.over[2] & 0xffff));
        assertEquals(46, s.top[AT]);
    }

    @Test void lightComesFromTheBlockAbove() {
        MadeUp.Chunk c = flat();
        c.light(5, 101, 9, 12);
        c.light(6, 101, 9, 7);
        Surface s = c.read(false, 0);
        assertEquals(12, s.light[AT]);
        assertEquals(7, s.light[6 << 4 | 9]);
        assertEquals(0, s.light[0]);
    }

    @Test void theNetherIsSeenUnderItsRoof() {
        int netherrack = state("netherrack"), bedrock = state("bedrock"), mushroom = state("brown_mushroom"), lava = state("lava[level=0]");
        MadeUp.Chunk c = new MadeUp.Chunk(0, 0, 0, 16).fill((x, y, z) -> y == 127 ? bedrock : y > 127 ? 0 : y > 90 || y < 40 ? netherrack : y < 45 && x < 8 ? lava : 0);
        c.set(5, 128, 9, mushroom);
        Surface s = c.read(true, 0);
        assertEquals("lava[level=0]", BLOCKS.name(s.state[AT]));
        assertEquals(44, s.height[AT]);
        assertEquals("netherrack", BLOCKS.name(s.state[12 << 4 | 9]));
        assertEquals(39, s.height[12 << 4 | 9]);
    }

    @Test void nothingAtAll() {
        Surface s = new MadeUp.Chunk(0, 0, 0, 16).read(false, 0);
        assertEquals("air", BLOCKS.name(s.state[AT]));
        assertEquals(0, s.height[AT]);
    }

    @Test void biomesHaveWavyEdges() {
        MadeUp.Chunk c = flat();
        for (int[] section : c.biomes) for (int i = 0; i < 64; i++) section[i] = (i & 3) < 2 ? 0 : 1;
        Surface s = c.read(false, 123456789L);
        assertEquals("plains", s.biomes[s.biome[0]]);
        assertEquals("forest", s.biomes[s.biome[255]]);
        boolean wavy = false;
        for (int x = 4; x < 12; x++) for (int z = 1; z < 16; z++) wavy |= s.biome[x << 4 | z] != s.biome[x << 4 | z - 1];
        assertTrue(wavy);
    }
}
