package dev.chxis.zenithpilot.world;

import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockRegistry;
import dev.chxis.zenithpilot.world.Tile.Key;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.ToIntFunction;

/**
 * Makes map tiles from a server's folder of Xaero's World Map with XaeroPlus. It only reads there. When it is started
 * again it goes on where it stopped, and also draws regions that have changed. The ages stay those of the first start,
 * until the folder "databases" is deleted.
 */
public final class XaeroImport {
    private static final long SPARE = 30L << 30;
    /** What Xaero calls the nether seen from under its ceiling. The other folders are slices of it or its roof. */
    private static final String UNDER_CEILING = "caves/" + Integer.MIN_VALUE;

    record Dimension(String name, String folder) { }

    static final List<Dimension> DIMENSIONS = List.of(new Dimension("overworld", "null/mw$default"),
        new Dimension("the_nether", "DIM-1/mw$default/" + UNDER_CEILING), new Dimension("the_end", "DIM1/mw$default"));

    private final Path source, databases;
    private final MapFolder map;
    private final int threads;
    private final ToIntFunction<String> colorOf;
    final AtomicLong unreadable = new AtomicLong(), pictures = new AtomicLong(), tiles = new AtomicLong();

    XaeroImport(Path source, Path out, int threads, ToIntFunction<String> colorOf) {
        this.source = source;
        this.threads = threads;
        this.colorOf = colorOf;
        databases = out.resolve("databases");
        map = new MapFolder(out.resolve("map"));
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Give the folder Multiplayer_... of Xaero's World Map, a folder for the result, and how many threads to use (2)");
            System.exit(1);
        }
        Map<String, Integer> colors = new HashMap<>();
        for (Block b : BlockRegistry.REGISTRY.getIdMap().values()) colors.put(b.name(), b.mapColorId());
        Map<String, Integer> unknown = new ConcurrentHashMap<>();
        var all = new XaeroImport(Path.of(args[0]), Path.of(args[1]), args.length > 2 ? Integer.parseInt(args[2]) : 2, name -> {
            Integer color = colors.get(name);
            if (color == null) unknown.merge(name, 1, Integer::sum);
            return color == null ? 0 : color;
        });
        all.run();
        System.out.println("Drawn now: " + all.tiles + " tiles with " + all.pictures + " chunk pictures. Unreadable region files: " + all.unreadable);
        if (!unknown.isEmpty()) System.out.println("Blocks ZenithProxy doesn't know, left empty: " + new TreeMap<>(unknown));
        System.exit(0);
    }

    void run() throws Exception {
        ChunkTimes.copy(source, databases);
        PortalImport.add(source, map.folder.resolve(PortalFile.NAME));
        for (Dimension dimension : DIMENSIONS) {
            Path regions = source.resolve(dimension.folder());
            Set<Long> places = new TreeSet<>(regions(regions));
            try (var times = new ChunkTimes(databases, dimension.name())) {
                places.addAll(times.tiles());
            }
            Queue<ChunkTimes> open = new ConcurrentLinkedQueue<>();
            ThreadLocal<ChunkTimes> times = ThreadLocal.withInitial(() -> {
                try {
                    ChunkTimes own = new ChunkTimes(databases, dimension.name());
                    open.add(own);
                    return own;
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            });
            ThreadLocal<XaeroRegion> reader = ThreadLocal.withInitial(() -> new XaeroRegion(colorOf));
            try {
                MapFolder.each(dimension.name(), new ArrayList<>(places), threads, at -> {
                    int x = (int) (at >> 32), z = at.intValue();
                    tile(new Key(dimension.name(), Tile.FIRST, x, z), regions.resolve(x + "_" + z + ".zip"), reader.get(), times.get());
                });
            } finally {
                for (ChunkTimes one : open) one.close();
            }
            for (int level = Tile.FIRST + 1; level <= Tile.LAST; level++) {
                Set<Key> above = new TreeSet<>(Comparator.comparingInt(Key::x).thenComparingInt(Key::z));
                for (Key key : map.keys(dimension.name(), level - 1)) above.add(key.parent());
                MapFolder.each(dimension.name() + " level " + level, new ArrayList<>(above), threads, map::draw);
            }
        }
    }

    private static List<Long> regions(Path folder) throws IOException {
        List<Long> all = new ArrayList<>();
        if (!Files.isDirectory(folder)) return all;
        try (var files = Files.newDirectoryStream(folder, "*.zip")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (!name.matches("-?\\d+_-?\\d+\\.zip")) continue;
                String[] at = name.substring(0, name.length() - 4).split("_");
                all.add(ChunkTimes.at(Integer.parseInt(at[0]), Integer.parseInt(at[1])));
            }
        }
        return all;
    }

    /** A region is as big as a level 1 tile. */
    private void tile(Key key, Path region, XaeroRegion reader, ChunkTimes times) throws IOException, SQLException {
        FileTime seen = null, done = map.written(key), copied = Files.getLastModifiedTime(databases.resolve(ChunkTimes.COPIED));
        try {
            seen = Files.getLastModifiedTime(region);
        } catch (NoSuchFileException e) {
            // Only ages.
        }
        if (done != null && done.compareTo(copied) > 0 && (seen == null || done.compareTo(seen) > 0)) return;
        if (Files.getFileStore(map.folder.getParent()).getUsableSpace() < SPARE) throw new IOException("Less than 30 GB left on the disk");
        Tile tile = new Tile(key);
        times.fill(tile);
        boolean whole = seen == null || picture(tile, region, reader, TileStore.steps(seen.toMillis()));
        if (Arrays.stream(tile.times).allMatch(time -> time == 0)) return;
        map.write(tile);
        tiles.incrementAndGet();
        // So the next start tries again.
        if (!whole) Files.setLastModifiedTime(key.in(map.folder), FileTime.fromMillis(0));
    }

    private boolean picture(Tile tile, Path region, XaeroRegion reader, int seen) {
        for (int attempt = 1; ; attempt++) {
            try {
                long[] drawn = {0};
                // Files opens them so that the game can still replace them.
                reader.read(Files.readAllBytes(region), (x, z, colors) -> {
                    boolean any = false;
                    for (byte color : colors) any |= !MapColors.isNothing(color);
                    if (!any) return;
                    for (int row = 0; row < TopDown.SIDE; row++) {
                        System.arraycopy(colors, row * TopDown.SIDE, tile.colors, (z * TopDown.SIDE + row) * Tile.SIDE + x * TopDown.SIDE, TopDown.SIDE);
                    }
                    // Seen before, so when it looks old next time that says nothing.
                    if (tile.times[z * 32 + x] == 0) tile.times[z * 32 + x] = seen;
                    drawn[0]++;
                });
                pictures.addAndGet(drawn[0]);
                return true;
            } catch (IOException | RuntimeException e) {
                if (attempt < 3) continue;
                unreadable.incrementAndGet();
                System.out.println("Can't read a region file: " + e.getMessage());
                return false;
            }
        }
    }
}
