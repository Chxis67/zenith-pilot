package dev.chxis.zenithpilot.nether;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LandMemoryTest {
    private static final long DAY = 86_400_000L;
    @TempDir Path folder;
    private long now = 1_790_000_000_000L;
    private int days = 30;

    private LandMemory memory() { return memory(1 << 30); }
    private LandMemory memory(long bytes) { return new LandMemory(folder, bytes, () -> days, () -> now); }

    /** Rock up to a height, and lava on it. */
    private static Land.Blocks floor(int top) { return Terrain.made(1, 1, (x, y, z) -> y < top ? Terrain.SOLID : y == top ? Terrain.LAVA : Terrain.AIR).at(0, 0).blocks(); }

    private static final Land.Blocks SOLID = Terrain.made(1, 1, (x, y, z) -> Terrain.SOLID).at(0, 0).blocks();
    private static final Land.Blocks OPEN = Terrain.made(1, 1, (x, y, z) -> y < 40 ? Terrain.SOLID : Terrain.AIR).at(0, 0).blocks();

    private static Land with(LandMemory memory) {
        Land land = new Land();
        land.memory(memory);
        return land;
    }

    private void write(int x, int z, int top) {
        var memory = memory();
        with(memory).came(x, z, floor(top));
        memory.save();
    }

    private LandMemory loaded(double x, double z) {
        var memory = memory();
        memory.look();
        memory.heads(x, z, x, z);
        memory.load();
        return memory;
    }

    @Test void knowsTheSameCellsAfterARestart() {
        Terrain caves = Terrain.caves(1);
        var memory = memory();
        Land land = with(memory);
        for (int z = 0; z < 40; z++) for (int x = 0; x < 16; x++) land.came(x - 8, z - 20, caves.at(x, z).blocks());
        land.settle((x, z) -> true);
        memory.save();
        var after = loaded(0, 0);
        for (int z = -20; z < 20; z++) for (int x = -8; x < 8; x++) {
            int[] cells = after.cells(x, z);
            var c = land.seen(x, z);
            for (int i = 0; i < 16; i++) {
                assertEquals(c.free[i], cells[i]);
                assertEquals(c.hot[i], cells[16 + i]);
                assertEquals(c.drips[i], cells[32 + i]);
            }
        }
        assertNull(after.cells(8, 0));
        assertNull(after.cells(0, 20));
    }

    @Test void takesOverWhatChangesLater() {
        var memory = memory();
        Land land = with(memory);
        land.came(0, 0, floor(40));
        memory.save();
        land.changed(5, 100, 5, true, false, false, false);
        memory.save();
        assertEquals(0, loaded(0, 0).cells(0, 0)[5] >>> 25 & 1);
        // And it comes again in another trip.
        write(0, 0, 60);
        assertEquals(0, loaded(0, 0).cells(0, 0)[5] >>> 12 & 1);
        assertEquals(1, loaded(0, 0).cells(0, 0)[5] >>> 25 & 1);
    }

    @Test void oldLandDoesntCount() {
        write(0, 0, 40);
        now += 29 * DAY;
        write(1, 0, 40);
        now += 2 * DAY;
        var memory = loaded(0, 0);
        assertNull(memory.cells(0, 0));
        assertNotNull(memory.cells(1, 0));
        days = 0;
        assertNull(memory.cells(1, 0));
        assertFalse(memory.used());
    }

    @Test void onlyHasWhatIsNearOrOnTheWayInMemory() {
        for (int x = -100; x <= 2000; x += 50) write(x, 0, 40);
        var memory = memory();
        assertNull(memory.cells(0, 0));
        memory.heads(0, 0, 30_000, 0);
        memory.load();
        assertNotNull(memory.cells(0, 0));
        assertNotNull(memory.cells(50, 0));
        assertNull(memory.cells(-100, 0));
        assertNull(memory.cells(200, 0));
        memory.heads(200 * 16, 0, 30_000, 0);
        memory.load();
        assertNull(memory.cells(0, 0));
        assertNotNull(memory.cells(200, 0));
    }

    /** When it forgot one side on the way to the other, the search sent the bot back and forth between two dead ends. */
    @Test void keepsWhatItOnceNeededWhileItIsNear() {
        for (int x = -3; x <= 3; x++) write(x * 32, 0, 40);
        var memory = memory();
        memory.heads(1000, 0, 1000, 30_000);
        memory.load();
        assertNotNull(memory.cells(64, 0));
        memory.heads(-500, 0, -500, 30_000);
        memory.load();
        assertNotNull(memory.cells(-32, 0));
        assertNotNull(memory.cells(64, 0));
    }

    @Test void putsDamagedFilesAsideAndGoesOn() throws IOException {
        for (int kind = 0; kind < 4; kind++) {
            write(0, 0, 40);
            Path file = folder.resolve("0_0.land");
            byte[] bytes = Files.readAllBytes(file);
            switch (kind) {
                case 0 -> bytes = new byte[0];
                case 1 -> bytes = java.util.Arrays.copyOf(bytes, bytes.length / 2);
                case 2 -> bytes[bytes.length / 2] ^= 8;
                // Of a later version.
                default -> bytes[3]++;
            }
            Files.write(file, bytes);
            assertNull(loaded(0, 0).cells(0, 0));
            assertTrue(Files.exists(folder.resolve("0_0.land.bad")));
            assertFalse(Files.exists(file));
            Files.delete(folder.resolve("0_0.land.bad"));
        }
        write(0, 0, 40);
        assertNotNull(loaded(0, 0).cells(0, 0));
    }

    /** Java stopped in the middle of writing: the new file is only half there, and the one before is as it was. */
    @Test void aHalfWrittenFileDoesNoHarm() throws IOException {
        write(0, 0, 40);
        Files.write(folder.resolve("0_0.land.tmp"), new byte[100]);
        assertNotNull(loaded(0, 0).cells(0, 0));
        write(1, 0, 40);
        assertNotNull(loaded(0, 0).cells(1, 0));
        assertFalse(Files.exists(folder.resolve("0_0.land.tmp")));
    }

    @Test void theOldestGoesFirst() throws IOException {
        for (int i = 0; i < 20; i++) {
            write(i * 32, 0, 40);
            Files.setLastModifiedTime(folder.resolve(i + "_0.land"), FileTime.fromMillis(now + (i == 3 ? 100 : i) * 60_000L));
        }
        long one = Files.size(folder.resolve("0_0.land"));
        var memory = memory(one * 15);
        memory.look();
        with(memory).came(20 * 32, 0, floor(40));
        memory.save();
        try (var all = Files.list(folder)) {
            assertTrue(all.mapToLong(f -> f.toFile().length()).sum() <= one * 15);
        }
        assertFalse(Files.exists(folder.resolve("0_0.land")));
        assertTrue(Files.exists(folder.resolve("3_0.land")) && Files.exists(folder.resolve("20_0.land")));
        assertEquals(0, memory.rows(0, 0, 16, 16, 0, 100).rows().length);
        assertNotEquals(0, memory.rows(3 * 512, 0, 3 * 512 + 16, 16, 0, 100).rows().length);
    }

    @Test void writesNothingWithoutRoomForIt() {
        var memory = memory(0);
        with(memory).came(0, 0, floor(40));
        memory.save();
        assertFalse(Files.exists(folder.resolve("0_0.land")));
    }

    @Test void tellsTheWebsiteWhatItHas() {
        for (int[] at : new int[][]{{0, 0}, {1, 0}, {3, 0}, {-1, -1}, {500, 0}}) write(at[0], at[1], 40);
        var memory = memory();
        memory.look();
        var near = memory.rows(-500, -500, 500, 500, 0, 100);
        assertEquals(1, near.chunks());
        assertEquals(List.of("-1,-1,1", "0,0,2", "3,0,1"), lines(near));
        assertEquals(List.of("-1,-1,1", "0,0,2"), lines(memory.rows(-500, -500, 500, 500, 32, 100)));
        var all = new Land();
        all.memory(memory);
        for (int z = 0; z < 100; z++) for (int x = z & 1; x < 100; x += 2) all.came(1000 + x, z, OPEN);
        memory.save();
        assertEquals(5000 * 3, memory.rows(16_000, 0, 17_600, 1600, 0, 6000).rows().length);
        // Too many for the answer, so whole squares.
        assertEquals(32, memory.rows(-500, -500, 500, 500, 0, 1).chunks());
        assertEquals(List.of("-1,-1,1", "0,0,1"), lines(memory.rows(-500, -500, 500, 500, 0, 1)));
    }

    private static List<String> lines(LandMemory.Rows rows) {
        return java.util.stream.IntStream.range(0, rows.rows().length / 3).mapToObj(i -> rows.rows()[i * 3] + "," + rows.rows()[i * 3 + 1] + "," + rows.rows()[i * 3 + 2]).sorted().toList();
    }

    // ---- what it is for ----

    /** A hall with two ways on. The straight one ends in rock after 400 blocks, the other one goes on. */
    private static Terrain fork() {
        return Terrain.made(24, 80, (x, y, z) -> {
            boolean high = y > 50 && y < 90;
            boolean hall = z < 120 && x > 20 && x < 360, dead = x > 20 && x < 120 && z < 600, on = x > 200 && x < 300, end = z > 900 && x > 20 && x < 360;
            return high && z > 8 && z < 1270 && (hall || dead || on || end) ? Terrain.AIR : Terrain.SOLID;
        });
    }

    private FakeGame trip(Terrain land, LandMemory memory, long seed) {
        var g = new FakeGame(land, NetherSim.faults("2b2t"), seed, new RouteSearch(), 70.5, 66, 30.5, 70, 1230, 30);
        MemorySim.fly(g, memory);
        return g;
    }

    @Test void theSecondTripLeavesOutTheDeadEnd() {
        for (long seed = 1; seed <= 3; seed++) {
            days = 0;
            var first = trip(fork(), memory(), seed);
            assertTrue(first.flight.arrived(), first.end);
            days = 30;
            var second = trip(fork(), memory(), seed);
            assertTrue(second.flight.arrived(), second.end);
            assertTrue(second.flown < first.flown - 300, second.flown + " after " + first.flown);
            assertEquals(0, second.touches + second.lavaTicks + second.damage);
        }
    }

    /** What it remembers says the way is open, and by now it is closed with rock, or full of lava. And the other way round. */
    @Test void doesntTrustWhatItRemembers() {
        days = 0;
        trip(fork(), memory(), 1);
        days = 30;
        for (int kind : new int[]{Terrain.SOLID, Terrain.LAVA}) for (long seed = 1; seed <= 3; seed++) {
            // Only a door is left, at the other side.
            var now = fork().with(200, 500, 300, 515, (x, y, z) -> x < 275 && y > 50 && y < 90 ? kind : x < 300 && y > 50 && y < 90 ? Terrain.AIR : Terrain.SOLID);
            var g = trip(now, memory(), seed);
            assertTrue(g.flight.arrived(), g.end);
            assertEquals(0, g.touches + g.lavaTicks + g.damage);
        }
        // Everything is rock in what it remembers, and now it isn't.
        var memory = memory();
        Land rock = with(memory);
        for (int z = 20; z < 50; z++) for (int x = 0; x < 24; x++) rock.came(x, z, SOLID);
        memory.save();
        var g = trip(fork(), memory(), 1);
        assertTrue(g.flight.arrived(), g.end);
    }

    /** It only says where to go. Land that isn't here stays land that isn't here. */
    @Test void rememberedLandIsNoLandToBeIn() {
        days = 0;
        var memory = memory();
        Land before = with(memory);
        for (int z = 0; z < 40; z++) for (int x = 0; x < 16; x++) before.came(x, z, OPEN);
        memory.save();
        days = 30;
        memory = loaded(128, 320);
        Land land = with(memory);
        for (int z = 0; z < 6; z++) for (int x = 0; x < 16; x++) land.came(x, z, OPEN);
        land.settle((x, z) -> true);
        assertNotNull(land.before(8, 10));
        assertNull(land.seen(8, 10));
        assertFalse(land.ready(130, 170));
        assertFalse(land.clear(130, 60, 170, 0));
        assertFalse(land.sees(130, 60, 20, 130, 60, 170, 0));
        assertTrue(land.atEdge(130, 90));
        var route = new RouteSearch().find(new RouteSearch.Want(land, new double[][]{{130, 61.7, 20, 0}}, 130, 500, 20, List.of()));
        assertTrue(route.points()[route.points().length - 1][2] > 470, "goes on through what it remembers");
        assertFalse(route.arrives(), "but doesn't say that it gets there");
        // One the server doesn't send is missing, whatever was there once.
        for (int x = 0; x < 16; x++) land.missing(x, 6);
        route = new RouteSearch().find(new RouteSearch.Want(land, new double[][]{{130, 61.7, 20, 0}}, 130, 500, 20, List.of()));
        for (double[] p : route.points()) assertNotEquals(6, Land.chunk(p[2]));
    }

    /** Whether there is a way at all is the same with and without, since that is what it gives up or lands for. */
    @Test void neverSaysThereIsNoWayBecauseOfWhatItRemembers() {
        days = 0;
        var memory = memory();
        Land before = with(memory);
        for (int z = 0; z < 40; z++) for (int x = 0; x < 16; x++) before.came(x, z, SOLID);
        memory.save();
        days = 30;
        Land land = with(loaded(128, 320));
        for (int z = 0; z < 6; z++) for (int x = 0; x < 16; x++) land.came(x, z, OPEN);
        var route = new RouteSearch().find(new RouteSearch.Want(land, new double[][]{{130, 61.7, 20, 0}}, 130, 500, 20, List.of()));
        assertTrue(route.points().length > 0);
    }
}
