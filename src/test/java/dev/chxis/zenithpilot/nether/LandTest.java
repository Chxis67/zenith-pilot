package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.world.FakeChunk;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LandTest {
    private final Land land = new Land();

    /** Rock below 32 with lava on it at x 8 that can't run anywhere, and nothing else. */
    private void some(int cx, int cz) {
        var p = Terrain.made(1, 1, (x, y, z) -> y < 32 ? Terrain.SOLID : y == 32 && x == 8 ? Terrain.LAVA : y == 32 && (x == 7 || x == 9) ? Terrain.SOLID : Terrain.AIR).at(0, 0);
        land.came(cx, cz, p.blocks());
    }

    @Test void isOnlyFreeWhereTheServerCountsIt() {
        some(0, 0);
        assertFalse(land.ready(4, 4));
        assertFalse(land.clear(4, 60, 4, 0));
        land.settle((x, z) -> false);
        assertFalse(land.ready(4, 4));
        land.settle((x, z) -> true);
        assertTrue(land.clear(4, 60, 4, 0));
        assertFalse(land.clear(4, 60, 0.2, 0), "reaches into a chunk that isn't here");
        assertFalse(land.readyAround(4, 0.2, 0.4));
    }

    @Test void leavesRoomForThePlayer() {
        some(0, 0);
        land.settle((x, z) -> true);
        assertTrue(land.clear(4, 32, 4, 0));
        assertFalse(land.clear(4, 32.1, 4, 0.2));
        assertFalse(land.clear(7.8, 32.5, 4, 0));
        assertTrue(land.clear(7.8, 33.01, 4, 0));
        assertFalse(land.clear(4, 40, 4, 12, 31, 4, 0), "through the ground");
        assertFalse(land.clear(4, 127.5, 4, 0), "over the roof");
        assertTrue(land.sees(2, 40, 2, 14, 60, 14, 0.4));
        assertEquals(8, land.below(4, 40.5, 4, 30) - 1);
    }

    @Test void remembersCellsAfterTheChunkIsGone() {
        some(0, 0);
        land.settle((x, z) -> true);
        land.left(0, 0);
        assertFalse(land.ready(4, 4));
        land.tidy(5000, 0);
        var c = land.seen(0, 0);
        assertEquals(0, c.free[0] >>> 7 & 1);
        assertEquals(1, c.free[0] >>> 8 & 1);
        assertEquals(0, c.free[2] >>> 8 & 1);
        assertEquals(1, c.hot[2] >>> 8 & 1);
    }

    @Test void changesOneBlockAndNotTheArraysItWasGiven() {
        long[] blocked = new long[Land.LONGS], none = new long[Land.LONGS];
        land.came(-1, -1, new Land.Blocks(blocked, none, none, none));
        land.settle((x, z) -> true);
        land.changed(-8, 70, -8, true, false, false, false);
        assertFalse(land.clear(-7.5, 70, -7.5, 0));
        assertEquals(0, land.seen(-1, -1).free[2 * 4 + 2] >>> 17 & 1);
        for (long l : blocked) assertEquals(0, l);
        land.changed(-8, 70, -8, false, false, false, false);
        assertTrue(land.clear(-7.5, 70, -7.5, 0));
    }

    @Test void aChunkThatCameBackHasToCountAgain() {
        some(0, 0);
        land.settle((x, z) -> true);
        land.leftAll();
        assertFalse(land.ready(4, 4));
        some(0, 0);
        assertFalse(land.ready(4, 4));
        land.settle((x, z) -> true);
        assertTrue(land.ready(4, 4));
    }

    @Test void readsChunksAsZenithHasThem() {
        var kinds = new BlockKinds();
        kinds.set("air", 0, 0);
        kinds.set("netherrack", 6, 6);
        kinds.set("lava", 20, 35);
        kinds.set("cave_air", 40, 40);
        kinds.came(land, 2, -3, FakeChunk.make(16, false, 34, (x, y, z) -> y == 100 ? 6 : y == 65 && x == 3 && z == 9 ? 25 : y > 110 ? 40 : 0));
        land.settle((x, z) -> true);
        double x = 2 * 16 + 3.5, z = -3 * 16 + 9.5;
        assertFalse(land.clear(x, 65, z, 0));
        assertTrue(land.clear(x, 66, z, 0));
        assertTrue(land.clear(x + 2, 65, z, 0));
        assertFalse(land.clear(x, 100, z, 0));
        assertTrue(land.clear(x, 112, z, 0));
        assertEquals(1, land.seen(2, -3).hot[2 * 4] >>> 16 & 1);
        kinds.changed(land, 35, 65, -39, 0);
        land.settle((a, b) -> true);
        assertTrue(land.clear(x, 65, z, 0));
        assertEquals(0, land.seen(2, -3).hot[2 * 4] >>> 16 & 1);
    }
}
