package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.world.Tile.Key;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static dev.chxis.zenithpilot.world.FakeChunk.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XaeroImportTest {
    private static final long NOW = 1_760_000_000_000L, MINUTE = 60_000;
    private static final Map<String, Integer> COLORS = Map.of("grass_block", 1, "stone", 11, "water", MapColors.WATER, "ice", 5, "kelp", MapColors.WATER, "netherrack", 35);
    @TempDir Path folder;
    private Path source;

    /** What Xaero keeps of a column. Overlays go from the top down. */
    record Column(String block, int y, int top, List<String> over, int opacity) {
        static Column of(String block, int y) { return new Column(block, y, y, List.of(), 0); }
        static Column sea(String block, int y, int top) { return new Column(block, y, top, List.of("water"), Math.min(15, top - y)); }
    }

    interface Ground { Column at(int x, int z); }

    @BeforeEach void world() throws Exception {
        source = Files.createDirectories(folder.resolve("Multiplayer_test"));
        for (String name : new String[]{"PaletteNewChunks", "PaletteNewChunksInverse", "OldChunks", "ModernChunks"}) sql(name, null);
    }

    private void sql(String name, String rows) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + source.resolve("XaeroPlus" + name + ".db")); Statement s = c.createStatement()) {
            s.execute("PRAGMA journal_mode = WAL"); // like XaeroPlus
            if (rows != null) s.execute("INSERT INTO \"minecraft:overworld\" VALUES " + rows);
            else for (String d : new String[]{"overworld", "the_nether", "the_end"}) {
                s.execute("CREATE TABLE \"minecraft:" + d + "\" (x INTEGER, z INTEGER, foundTime INTEGER, PRIMARY KEY (x, z)) WITHOUT ROWID");
            }
        }
    }

    /** A region with one chunk, written the way Xaero's World Map 1.47 does. */
    private static byte[] region(int chunkX, int chunkZ, Ground ground) throws IOException {
        var raw = new ByteArrayOutputStream();
        var out = new DataOutputStream(raw);
        out.write(255);
        out.writeInt(7 << 16 | 8);
        out.write(chunkX >> 2 << 4 | chunkZ >> 2);
        Map<String, Integer> states = new HashMap<>();
        boolean biome = false;
        for (int i = 0; i < 16; i++) {
            if (i != ((chunkX & 3) << 2 | chunkZ & 3)) {
                out.writeInt(-1);
                continue;
            }
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                Column c = ground.at(x, z);
                boolean grass = c.block.equals("grass_block"), known = states.containsKey(c.block);
                out.writeInt((grass ? 0 : 1) | (c.over.isEmpty() ? 0 : 2) | (c.y & 255) << 12 | 1 << 20 | (grass || known ? 0 : 1 << 21) | (biome ? 0 : 1 << 22)
                    | (c.y == c.top ? 0 : 1 << 24) | (c.y >> 8 & 15) << 25);
                if (!grass) state(out, states, c.block);
                if (c.y != c.top) out.write(c.top);
                if (!c.over.isEmpty()) {
                    out.write(c.over.size());
                    for (String o : c.over) {
                        boolean water = o.equals("water");
                        out.writeInt((water ? 0 : 1) | c.opacity << 11 | (water || states.containsKey(o) ? 0 : 1 << 10));
                        if (!water) state(out, states, o);
                    }
                }
                if (biome) out.writeInt(0);
                else out.writeUTF("minecraft:plains");
                biome = true;
            }
            out.write(1);
            out.writeInt(Integer.MAX_VALUE);
            out.write(30);
        }
        var zip = new ByteArrayOutputStream();
        try (var z = new ZipOutputStream(zip)) {
            z.putNextEntry(new ZipEntry("region.xaero"));
            z.write(raw.toByteArray());
        }
        return zip.toByteArray();
    }

    private static void state(DataOutputStream out, Map<String, Integer> states, String name) throws IOException {
        if (states.containsKey(name)) {
            out.writeInt(states.get(name));
            return;
        }
        states.put(name, states.size());
        out.write(10);
        out.writeUTF("");
        out.write(8);
        out.writeUTF("Name");
        out.writeUTF("minecraft:" + name);
        out.write(10);
        out.writeUTF("Properties");
        out.write(8);
        out.writeUTF("axis");
        out.writeUTF("y");
        out.write(0);
        out.write(0);
    }

    private static byte[] draw(Ground ground) throws IOException {
        byte[][] got = new byte[1][];
        new XaeroRegion(name -> COLORS.getOrDefault(name, 0)).read(region(0, 0, ground), (x, z, colors) -> got[0] = colors);
        return got[0];
    }

    private static int height(int x, int z) { return 62 + (int) Math.round(14 * Math.sin(x / 3.0) * Math.cos(z / 4.0)); }

    @Test void looksLikeTheBotsOwnChunk() throws IOException {
        // The same hills and sea, once as the bot gets them and once as Xaero keeps them. Zenith counts from the bottom, -64.
        byte[] bot = TopDown.draw(make(24, false, PLAINS, (x, y, z) -> {
            int h = height(x, z);
            return y - 64 < h ? STONE : y - 64 == h ? h < 62 ? STONE : GRASS : y - 64 <= 62 ? WATER : AIR;
        }), false, facts());
        assertArrayEquals(bot, draw((x, z) -> {
            int h = height(x, z);
            return h < 62 ? Column.sea("stone", h, 62) : Column.of("grass_block", h);
        }));
    }

    @Test void belowZeroAndHighUp() throws IOException {
        for (int base : new int[]{-60, -1, 254, 300}) {
            byte[] colors = draw((x, z) -> Column.of("stone", base + z % 2));
            assertEquals(11 << 2 | MapColors.HIGH, colors[9], "height " + base);
        }
    }

    @Test void iceAndKelp() throws IOException {
        byte[] ice = draw((x, z) -> new Column("stone", 50, 62, List.of("ice", "water"), 11));
        assertEquals(5 << 2 | MapColors.NORMAL, ice[0]);
        byte[] kelp = draw((x, z) -> x < 8 ? Column.sea("stone", 40, 62) : Column.sea("kelp", 60, 62));
        assertEquals(MapColors.WATER << 2 | MapColors.LOW, kelp[7]);
        // Glass has no colour on a map, so what's below shows.
        assertEquals(11 << 2 | MapColors.NORMAL, draw((x, z) -> new Column("stone", 50, 60, List.of("glass"), 0))[0]);
    }

    @Test void damagedFilesDoNotGetThrough() throws IOException {
        byte[] good = region(0, 0, (x, z) -> Column.of("stone", 60));
        var reader = new XaeroRegion(name -> 1);
        assertThrows(IOException.class, () -> reader.read(new byte[0], (x, z, c) -> { }));
        assertThrows(IOException.class, () -> reader.read(Arrays.copyOf(good, good.length / 2), (x, z, c) -> { }));
    }

    private XaeroImport run() throws Exception {
        var all = new XaeroImport(source, folder.resolve("out"), 2, name -> COLORS.getOrDefault(name, 0));
        all.run();
        return all;
    }

    private Tile tile(int level, int x, int z) throws IOException { return new MapFolder(folder.resolve("out/map")).read(new Key("overworld", level, x, z)); }

    @Test void agesAreThoseOfChxisTools() throws Exception {
        // A new strip at x 0 to 9, a trail across it at z 20, and a chunk beside the strip that came later.
        StringBuilder fresh = new StringBuilder();
        for (int z = 0; z < 32; z++) for (int x = 0; x < 10; x++) if (z != 20) fresh.append(fresh.isEmpty() ? "" : ",").append(row(x, z, NOW));
        sql("PaletteNewChunks", fresh.toString());
        sql("PaletteNewChunksInverse", row(5, 20, NOW) + "," + row(11, 4, NOW + 10 * MINUTE) + "," + row(-20, 4, NOW) + "," + row(3, 3, NOW + MINUTE) + "," + row(25, 25, NOW));
        sql("OldChunks", row(-20, 4, NOW));
        sql("ModernChunks", row(30, 30, NOW));
        run();
        Tile tile = tile(1, 0, 0);
        assertEquals(Tile.NEW, tile.ages[0]);
        assertEquals(Tile.OLD, tile.ages[20 * 32 + 5]);
        assertEquals(Tile.OURS, tile.ages[4 * 32 + 11]);
        assertEquals(Tile.NEW, tile.ages[3 * 32 + 3], "new wins");
        assertEquals(Tile.OLD, tile.ages[25 * 32 + 25]);
        assertEquals(0, tile.ages[30 * 32 + 30], "modern doesn't mean new");
        assertEquals(TileStore.steps(NOW), tile.times[30 * 32 + 30]);
        assertEquals(Tile.OLD_1_12, tile(1, -1, 0).ages[4 * 32 + 12]);
        assertEquals(0, tile.times[15]);
    }

    private static String row(int x, int z, long time) { return "(" + x + "," + z + "," + time + ")"; }

    @Test void placesLevelsAndGoingOn() throws Exception {
        Path regions = Files.createDirectories(source.resolve("null/mw$default"));
        Files.write(regions.resolve("-1_2.zip"), region(30, 5, (x, z) -> Column.of("grass_block", 64)));
        Files.write(regions.resolve("3_3.zip"), new byte[]{1, 2, 3});
        sql("PaletteNewChunks", row(3 * 32, 3 * 32, NOW));
        assertEquals(1, run().unreadable.get());
        Tile tile = tile(1, -1, 2);
        assertEquals(1 << 2 | MapColors.NORMAL, tile.colors[5 * 8 * 256 + 30 * 8]);
        assertEquals(0, tile.colors[5 * 8 * 256 + 29 * 8]);
        assertEquals(0, tile.ages[5 * 32 + 30]);
        assertNotEquals(0, tile.times[5 * 32 + 30]);
        // The bot finds it where it is, on every level.
        TileStore store = new TileStore(folder.resolve("out/map"), 1L << 40, 64);
        for (int level = 1; level <= Tile.LAST; level++) {
            Tile look = store.look(new Key("overworld", level, -2 * 16 >> 8 + level, 69 * 16 >> 8 + level));
            boolean any = false;
            for (byte color : look.colors) any |= color == (1 << 2 | MapColors.NORMAL);
            assertTrue(any, "level " + level);
        }
        store.check(key -> { throw new AssertionError(key + " is newer than the level above"); });

        // Only the damaged one is tried again, and only it reaches the levels above.
        Files.write(regions.resolve("3_3.zip"), region(1, 0, (x, z) -> Column.of("stone", 64)));
        assertEquals(1, run().tiles.get());
        assertEquals(11 << 2 | MapColors.NORMAL, tile(1, 3, 3).colors[8]);
        assertEquals(Tile.NEW, tile(1, 3, 3).ages[0]);
        assertEquals(11 << 2 | MapColors.NORMAL, tile(2, 1, 1).colors[128 * 256 + 128 + 4]);
        assertEquals(0, run().tiles.get());
    }

    // Putting it into an account's map

    private static byte[] plain(int color) {
        byte[] colors = new byte[64];
        Arrays.fill(colors, (byte) (color << 2 | 1));
        return colors;
    }

    private TileStore made(String name, Object... looks) {
        TileStore store = new TileStore(folder.resolve(name), 1L << 40, 64);
        for (int i = 0; i < looks.length; i += 5) {
            int color = (int) looks[i + 4];
            store.put("overworld", (int) looks[i], (int) looks[i + 1], color == 0 ? null : plain(color), (Age) looks[i + 2], (long) looks[i + 3]);
        }
        store.save();
        return store;
    }

    private MapMerge merge() throws Exception {
        var merge = new MapMerge(folder.resolve("import"), folder.resolve("account"), 2);
        merge.run();
        return merge;
    }

    @Test void botsPicturesAndFirstVerdictsStay() throws Exception {
        var unknown = Age.UNKNOWN;
        var fresh = Age.NEW;
        var old = Age.OLD;
        long before = NOW - 100 * MINUTE;
        made("import", 0, 0, fresh, before, 1, 10, 0, fresh, NOW + MINUTE, 1, 20, 0, unknown, before, 1, 25, 10, old, before, 1, 5, 20, fresh, before, 1,
            200, 0, old, before, 1, 40, 20, fresh, before, 1);
        made("account", 0, 0, old, NOW, 11, 10, 0, old, NOW, 0, 20, 0, old, NOW, 11, 25, 10, unknown, NOW, 0, 8, 20, old, NOW, 11,
            30, 30, old, NOW, 11, 42, 20, old, NOW, 11);
        MapMerge first = merge();
        assertEquals(2, first.ours.get());
        TileStore now = new TileStore(folder.resolve("account"), 1L << 40, 64);
        assertEquals(fresh, now.age("overworld", 0, 0), "we made it earlier");
        assertEquals(old, now.age("overworld", 10, 0), "the bot was first");
        assertEquals(unknown, now.age("overworld", 20, 0), "we had been there before");
        assertEquals(old, now.age("overworld", 25, 10));
        assertEquals(fresh, now.age("overworld", 8, 20), "beside chunks we made earlier");
        assertEquals(fresh, now.age("overworld", 42, 20), "beside chunks we made earlier, across tiles");
        assertEquals(old, now.age("overworld", 30, 30));
        assertEquals(old, now.age("overworld", 200, 0));
        Tile tile = now.look(new Key("overworld", 1, 0, 0));
        assertEquals(11 << 2 | 1, tile.colors[0]);
        assertEquals(1 << 2 | 1, tile.colors[80], "the bot had no picture");
        Tile far = now.look(new Key("overworld", 14, 0, 0));
        assertNotEquals(0, far.colors[0]);
        // All levels show both, and nothing is left to do for the bot.
        Tile four = now.look(new Key("overworld", 4, 0, 0));
        assertEquals(Tile.OLD, four.ages[200]);
        assertEquals(Tile.NEW, four.ages[0]);
        assertEquals(Tile.OLD, four.ages[30 * 256 + 30]);
        now.check(key -> { throw new AssertionError(key + " is newer than the level above"); });
        MapMerge again = merge();
        assertEquals(0, again.merged.get() + again.copied.get() + again.ours.get());
    }

    @Test void notWhileTheProxyRuns() throws Exception {
        var fresh = Age.NEW;
        made("import", 0, 0, fresh, NOW, 1);
        TileStore running = made("account", 0, 0, fresh, NOW, 1);
        running.put("overworld", 1, 1, plain(1), fresh, NOW);
        running.flush();
        assertThrows(IOException.class, this::merge);
    }
}
