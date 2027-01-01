package dev.chxis.zenithpilot.world;

import dev.chxis.stashfinder.follow.Rim;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;

/**
 * The ages XaeroPlus found. Each database has a table per dimension with x, z and when that was found.
 *
 * <p>PaletteNewChunks are chunks the server had just made and PaletteNewChunksInverse all others. OldChunks are from
 * before 1.13 (1.16 in the nether) and ModernChunks all others, so modern doesn't mean new.
 */
final class ChunkTimes implements AutoCloseable {
    private static final String[] FILES = {"XaeroPlusPaletteNewChunks.db", "XaeroPlusPaletteNewChunksInverse.db", "XaeroPlusOldChunks.db", "XaeroPlusModernChunks.db"};
    /** Made after copying. The databases themselves also change when they are only read. */
    static final String COPIED = "copied";
    private static final int FRESH = 0, OLD = 1, ANCIENT = 2, MODERN = 3;
    /** Rim looks this many chunks around, and once more around those. */
    private static final int EDGE = 6, WIDE = 32 + 2 * EDGE;

    private final Connection database;
    private final PreparedStatement[] rows = new PreparedStatement[FILES.length];
    private final long[][] found = new long[FILES.length][WIDE * WIDE];
    private final String dimension;

    /** Copies the databases, since the game may be writing to them. Copies that are already there stay. */
    static void copy(Path from, Path to) throws IOException {
        if (Files.isDirectory(to)) return;
        Path part = to.resolveSibling(to.getFileName() + ".part");
        Files.createDirectories(part);
        for (String name : FILES) copy(from, part, name);
        Files.createFile(part.resolve(COPIED));
        Files.move(part, to);
    }

    /** One database. */
    static void copy(Path from, Path to, String name) throws IOException {
        for (int attempt = 1; ; attempt++) {
            Files.deleteIfExists(to.resolve(name + "-shm"));
            for (String end : new String[]{"", "-wal"}) {
                Path source = from.resolve(name + end), copy = to.resolve(name + end);
                Files.deleteIfExists(copy);
                if (Files.exists(source)) Files.copy(source, copy);
            }
            if (whole(to.resolve(name))) return;
            if (attempt == 5) throw new IOException("No whole copy of " + name + ", because it keeps changing. Close the game and try again");
        }
    }

    private static boolean whole(Path file) {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement s = c.createStatement(); ResultSet r = s.executeQuery("PRAGMA quick_check")) {
            return r.next() && r.getString(1).equals("ok");
        } catch (SQLException e) {
            return false;
        }
    }

    ChunkTimes(Path folder, String dimension) throws SQLException {
        this.dimension = dimension;
        database = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (Statement s = database.createStatement()) {
            for (int i = 0; i < FILES.length; i++) s.execute("ATTACH DATABASE '" + folder.resolve(FILES[i]).toString().replace("'", "''") + "' AS d" + i);
        }
        for (int i = 0; i < FILES.length; i++) rows[i] = database.prepareStatement("SELECT z, foundTime FROM " + table(i) + " WHERE x = ? AND z BETWEEN ? AND ?");
    }

    private String table(int file) { return "d" + file + ".\"minecraft:" + dimension + "\""; }

    /** All level 1 tiles with chunks in the databases. */
    Set<Long> tiles() throws SQLException {
        Set<Long> all = new TreeSet<>();
        try (Statement s = database.createStatement()) {
            for (int i = 0; i < FILES.length; i++) try (ResultSet r = s.executeQuery("SELECT DISTINCT x >> 5, z >> 5 FROM " + table(i))) {
                while (r.next()) all.add(at(r.getInt(1), r.getInt(2)));
            }
        }
        return all;
    }

    static long at(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }

    /** Puts the ages and times into a level 1 tile, as Chxis Tools understands them (ChunkSource.remembered). */
    void fill(Tile tile) throws SQLException {
        int west = (tile.key.x() << 5) - EDGE, north = (tile.key.z() << 5) - EDGE;
        for (int i = 0; i < FILES.length; i++) {
            Arrays.fill(found[i], Long.MAX_VALUE);
            for (int x = 0; x < WIDE; x++) {
                rows[i].setInt(1, west + x);
                rows[i].setInt(2, north);
                rows[i].setInt(3, north + WIDE - 1);
                try (ResultSet r = rows[i].executeQuery()) {
                    while (r.next()) found[i][(r.getInt(1) - north) * WIDE + x] = r.getLong(2);
                }
            }
        }
        for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
            int cx = x + EDGE, cz = z + EDGE, at = z * 32 + x;
            long old = time(OLD, cx, cz), ancient = time(ANCIENT, cx, cz), first = Long.MAX_VALUE;
            for (int i = 0; i < FILES.length; i++) first = Math.min(first, time(i, cx, cz));
            if (first == Long.MAX_VALUE) continue;
            if (time(FRESH, cx, cz) != Long.MAX_VALUE) {
                tile.ages[at] = Tile.NEW;
                first = time(FRESH, cx, cz);
            } else if (old != Long.MAX_VALUE && Rim.isOurs(cx, cz, old, (a, b) -> time(FRESH, a, b), (a, b) -> time(OLD, a, b))) {
                tile.ages[at] = Tile.OURS;
                first = old;
            } else if (ancient != Long.MAX_VALUE) tile.ages[at] = Tile.OLD_1_12;
            else if (old != Long.MAX_VALUE) {
                tile.ages[at] = Tile.OLD;
                first = old;
            }
            tile.times[at] = TileStore.steps(first);
        }
    }

    private long time(int file, int x, int z) { return found[file][z * WIDE + x]; }

    @Override public void close() throws SQLException { database.close(); }
}
