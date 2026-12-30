package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.search.Squares;
import dev.chxis.zenithpilot.search.Squares.Place;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TileStoreTest {
    private static final long NOW = 1_760_000_000_000L;
    @TempDir Path folder;

    private TileStore store() { return new TileStore(folder, 1L << 40, 64); }

    private static byte[] plain(int color) {
        byte[] colors = new byte[64];
        Arrays.fill(colors, (byte) (color << 2 | 1));
        return colors;
    }

    @Test void comesBackFromDisk() {
        TileStore store = store();
        store.put("overworld", -1, -33, Demo.ground(-1, -33), Age.OLD, NOW);
        store.put("overworld", 5, 6, plain(1), Age.OLD_1_12, NOW);
        store.put("the_nether", 5, 6, plain(35), Age.NEW, NOW);
        store.save();
        TileStore again = store();
        assertEquals(Age.OLD, again.age("overworld", -1, -33));
        assertEquals(Age.OLD_1_12, again.age("overworld", 5, 6));
        assertEquals(Age.NEW, again.age("the_nether", 5, 6));
        assertEquals(Age.UNKNOWN, again.age("overworld", 6, 6));
        Tile.Key key = new Tile.Key("overworld", 1, -1, -2);
        assertArrayEquals(store.look(key).colors, again.look(key).colors);
        assertArrayEquals(store.look(key).times, again.look(key).times);
    }

    @Test void squaresHaveEachChunk() throws IOException {
        TileStore store = store();
        store.put("overworld", -1, -33, plain(1), Age.OLD, NOW);
        store.put("overworld", -2, -33, plain(1), Age.OLD_1_12, NOW);
        store.put("overworld", -3, -33, plain(1), Age.NEW, NOW);
        store.put("overworld", -4, -33, plain(1), Age.UNKNOWN, NOW);
        store.put("overworld", 700, 3, null, Age.OLD, NOW);
        store.save();
        AgeSquares squares = new AgeSquares(store);
        var stamps = squares.stamps("overworld");
        assertEquals(Set.of(new Place(-1, -1), new Place(2, 0)), stamps.keySet());
        assertTrue(squares.stamps("the_end").isEmpty());
        byte[] cells = squares.square("overworld", new Place(-1, -1));
        int at = (-33 & 255) * 256;
        assertArrayEquals(new byte[]{Squares.UNSEEN, Squares.NEW, Squares.NEW, Squares.OLD_1_12, Squares.OLD}, Arrays.copyOfRange(cells, at + 251, at + 256));
        assertEquals(Squares.OLD, squares.square("overworld", new Place(2, 0))[3 * 256 + 700 - 512]);
        assertNull(squares.square("overworld", new Place(9, 9)));
        store.put("overworld", -9, -33, plain(1), Age.OLD, NOW);
        store.save();
        assertNotEquals(stamps.get(new Place(-1, -1)), squares.stamps("overworld").get(new Place(-1, -1)));
        assertEquals(stamps.get(new Place(2, 0)), squares.stamps("overworld").get(new Place(2, 0)));
    }

    @Test void stampsChangeWithTheTile() {
        TileStore store = store();
        Tile.Key key = new Tile.Key("overworld", 1, 0, 0);
        assertNull(store.stamp(key));
        store.age("overworld", 5, 6);
        assertNull(store.stamp(key));
        var all = new HashSet<String>();
        store.put("overworld", 5, 6, plain(1), Age.NEW, NOW);
        assertTrue(all.add(store.stamp(key)));
        store.put("overworld", 5, 6, plain(2), Age.NEW, NOW);
        assertTrue(all.add(store.stamp(key)));
        store.save();
        String saved = store.stamp(key);
        assertTrue(all.add(saved));
        // The first change after a restart must not look like the first one before it.
        TileStore again = store();
        assertEquals(saved, again.stamp(key));
        assertEquals(Age.NEW, again.age("overworld", 5, 6));
        assertEquals(saved, again.stamp(key));
        again.put("overworld", 5, 6, plain(3), Age.NEW, NOW);
        assertTrue(all.add(again.stamp(key)));
    }

    @Test void everyLevelKnows() {
        TileStore store = store();
        store.put("overworld", -40, 70, plain(1), Age.NEW, NOW);
        store.put("overworld", -39, 70, plain(1), Age.OLD, NOW);
        store.save();
        TileStore again = store();
        for (int level = Tile.FIRST; level <= Tile.LAST; level++) {
            Tile tile = again.look(new Tile.Key("overworld", level, -40 * 16 >> 8 + level, 70 * 16 >> 8 + level));
            assertNotNull(tile, "level " + level);
            int all = 0, colored = 0;
            for (byte age : tile.ages) all |= age;
            for (byte color : tile.colors) if (color != 0) colored++;
            assertEquals(Tile.NEW | Tile.OLD, all);
            assertTrue(colored > 0);
        }
        // On level 5 a point is two chunks across, so these two share one.
        Tile five = again.look(new Tile.Key("overworld", 5, -1, 0));
        assertEquals(Tile.NEW | Tile.OLD, five.ages[35 * 256 + 256 - 20]);
        assertEquals(1, five.colors[35 * 256 + 256 - 20] >> 2);
    }

    @Test void theFirstLookCounts() {
        TileStore store = store();
        store.put("overworld", 0, 0, plain(1), Age.NEW, NOW);
        assertEquals(Age.NEW, store.put("overworld", 0, 0, plain(2), Age.OLD, NOW + 3_600_000));
        assertEquals(2, store.look(new Tile.Key("overworld", 1, 0, 0)).colors[0] >> 2);
        store.put("overworld", 9, 9, plain(1), Age.UNKNOWN, NOW);
        assertEquals(Age.UNKNOWN, store.put("overworld", 9, 9, plain(1), Age.OLD, NOW + 3_600_000));
        assertEquals(Age.NEW, store.put("overworld", 9, 9, plain(1), Age.NEW, NOW + 3_600_000));
    }

    @Test void ourOwnFlightIsNeverATrail() {
        TileStore store = store();
        for (int x = 0; x < 100; x++) for (int z = -5; z <= 5; z++) store.put("overworld", x, z, plain(1), Age.NEW, NOW + x * 500);
        store.save();
        TileStore again = store();
        long later = NOW + 86_400_000;
        // The server reads all of it from its disk now, and the chunks along the edges that it made but never sent.
        for (int x = 0; x < 100; x++) for (int z = -8; z <= 8; z++) again.put("overworld", x, z, plain(1), Age.OLD, later + x * 500);
        again.save();
        TileStore last = store();
        for (int x = 0; x < 100; x++) for (int z = -8; z <= 8; z++) assertEquals(Age.NEW, last.age("overworld", x, z), x + " " + z);
    }

    @Test void aCrashForgetsNoVerdict() throws IOException {
        TileStore store = store();
        store.put("overworld", 1, 1, plain(1), Age.NEW, NOW);
        store.save();
        store.put("overworld", 2, 1, plain(1), Age.NEW, NOW);
        store.put("the_nether", 3, 1, plain(1), Age.OLD, NOW);
        store.flush();
        // Never saved, and the last look is cut in half.
        Path journal;
        try (var files = Files.list(folder)) {
            journal = files.filter(f -> f.getFileName().toString().startsWith("journal-")).findFirst().orElseThrow();
        }
        Files.write(journal, new byte[]{0, 9, 'o'}, StandardOpenOption.APPEND);
        TileStore again = store();
        assertEquals(Age.NEW, again.put("overworld", 2, 1, plain(1), Age.OLD, NOW + 3_600_000));
        assertEquals(Age.OLD, again.age("the_nether", 3, 1));
        again.save();
        try (var files = Files.list(folder)) {
            assertEquals(0, files.filter(f -> f.getFileName().toString().startsWith("journal-")).count());
        }
        assertEquals(Age.NEW, store().age("overworld", 2, 1));
    }

    @Test void theEdgeOfAnEarlierFlightIsOurs() {
        TileStore store = store();
        for (int x = 0; x < 20; x++) for (int z = 0; z < 5; z++) store.put("overworld", x, z, plain(1), Age.NEW, NOW);
        assertEquals(Age.NEW, store.put("overworld", 10, 6, plain(1), Age.OLD, NOW + 3_600_000));
        assertEquals(Age.OLD, store.put("overworld", 10, 12, plain(1), Age.OLD, NOW + 3_600_000));
        // Seen at the same time as the new ones beside it, so it can't be from us.
        assertEquals(Age.OLD, store.put("overworld", 30, 6, plain(1), Age.OLD, NOW));
    }

    @Test void damagedFilesArePutAside() throws IOException {
        TileStore store = store();
        store.put("overworld", 0, 0, plain(1), Age.OLD, NOW);
        store.save();
        Path file = store.file(new Tile.Key("overworld", 1, 0, 0));
        byte[] bytes = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(bytes, bytes.length / 2));
        TileStore again = store();
        assertEquals(Age.UNKNOWN, again.age("overworld", 0, 0));
        assertTrue(Files.exists(file.resolveSibling(file.getFileName() + ".bad")));
        again.put("overworld", 0, 0, plain(1), Age.NEW, NOW);
        again.save();
        assertEquals(Age.NEW, store().age("overworld", 0, 0));
    }

    @Test void levelsAboveCatchUpAfterACrash() throws IOException {
        TileStore store = store();
        store.put("overworld", 0, 0, plain(1), Age.OLD, NOW);
        store.save();
        Path above = store.file(new Tile.Key("overworld", 2, 0, 0));
        Files.delete(above);
        TileStore again = store();
        List<Tile.Key> behind = new ArrayList<>();
        again.check(behind::add);
        assertEquals(List.of(new Tile.Key("overworld", 1, 0, 0)), behind);
        assertTrue(again.size() > 0);
        behind.forEach(again::growAgain);
        again.save();
        assertTrue(Files.exists(above));
    }

    @Test void memoryStaysSmall() {
        TileStore store = store();
        for (int i = 0; i < 300; i++) {
            store.put("overworld", i * 32, 0, plain(1), Age.NEW, NOW);
            if (store.crowded()) store.save();
            assertTrue(store.inMemory() <= 66, "tiles: " + store.inMemory());
        }
        for (int i = 0; i < 300; i++) assertEquals(Age.NEW, store.age("overworld", i * 32, 0));
        assertTrue(store.inMemory() <= 65);
    }

    @Test void withoutRoomOnlyAgesAreKept() {
        TileStore store = new TileStore(folder, 1, 64);
        store.put("overworld", 0, 0, plain(1), Age.NEW, NOW);
        assertFalse(store.full());
        store.save();
        assertTrue(store.full());
        assertEquals(Age.OLD, store.put("overworld", 40, 0, plain(1), Age.OLD, NOW));
        assertEquals(0, store.look(new Tile.Key("overworld", 1, 1, 0)).colors[8 * 8]);
    }

    @Test void nothingThereIsNull() {
        TileStore store = store();
        assertNull(store.look(new Tile.Key("overworld", 1, 0, 0)));
        store.age("overworld", 0, 0);
        assertNull(store.look(new Tile.Key("overworld", 1, 0, 0)));
    }
}
