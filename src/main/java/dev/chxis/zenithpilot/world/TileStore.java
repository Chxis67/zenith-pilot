package dev.chxis.zenithpilot.world;

import dev.chxis.stashfinder.follow.Rim;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import dev.chxis.zenithpilot.world.Tile.Key;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** The map tiles, on disk and the latest ones in memory. Changes are written by {@link #save}, not at once. */
final class TileStore {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    /** Where the times start: 2024. Keeps them positive for ages in 4 second steps. */
    private static final long START = 1_704_067_200_000L;
    private static final int STEP = 4000;
    /** Space that is always left on the disk for others. */
    private static final long SPARE = 1L << 30;
    private static final int BLOCK = 4096;
    /** Looks at the same chunk this many steps apart are one look. */
    private static final int SAME = 2;

    private final Path folder;
    private final long mostBytes;
    private final int mostTiles;
    private final LinkedHashMap<Key, Tile> tiles = new LinkedHashMap<>(64, 0.75f, true);
    private final AtomicLong size = new AtomicLong();
    private volatile boolean full;
    private final Journal journal;
    private final Object saving = new Object();

    TileStore(Path folder, long mostBytes, int mostTiles) {
        this.folder = folder;
        this.mostBytes = mostBytes;
        this.mostTiles = mostTiles;
        journal = new Journal(folder);
        journal.replay((dimension, x, z, age, time) -> keep(dimension, x, z, null, age, time));
    }

    long size() { return size.get(); }
    /** When there is no more room, only the age of new chunks is kept and not how they look. */
    boolean full() { return full; }

    /** @return the age it now has, which is the first one that was found */
    synchronized Age put(String dimension, int x, int z, byte[] colors, Age age, long time) {
        Tile tile = tile(chunk(dimension, x, z));
        int at = (z & 31) * 32 + (x & 31);
        if (tile.times[at] == 0 || tile.ages[at] == 0 && age != Age.UNKNOWN) journal.add(dimension, x, z, age, time);
        return keep(dimension, x, z, colors, age, time);
    }

    private Age keep(String dimension, int x, int z, byte[] colors, Age age, long time) {
        // Asked first, since it may push tiles out of memory.
        boolean ours = age == Age.OLD && age(dimension, x, z) == Age.UNKNOWN && isOurs(dimension, x, z, time);
        Tile tile = tile(chunk(dimension, x, z));
        int at = (z & 31) * 32 + (x & 31), old = tile.ages[at], now = steps(time);
        boolean changed = false;
        if (tile.times[at] == 0) {
            tile.times[at] = now;
            changed = true;
        }
        // Only the first look can tell: a chunk we made ourselves looks old when it is sent again.
        if (old == 0 && age != Age.UNKNOWN && (age != Age.OLD || now - tile.times[at] <= SAME)) {
            tile.ages[at] = switch (age) {
                case NEW -> Tile.NEW;
                case OLD_1_12 -> Tile.OLD_1_12;
                default -> ours ? Tile.OURS : Tile.OLD;
            };
            changed = true;
        }
        if (!full && colors != null) for (int pz = 0; pz < TopDown.SIDE; pz++) {
            int to = ((z & 31) * TopDown.SIDE + pz) * Tile.SIDE + (x & 31) * TopDown.SIDE;
            for (int px = 0; px < TopDown.SIDE; px++) {
                byte color = colors[pz * TopDown.SIDE + px];
                changed |= tile.colors[to + px] != color;
                tile.colors[to + px] = color;
            }
        }
        if (changed) tile.changed();
        return age(tile.ages[at]);
    }

    static int steps(long time) { return Math.max(1, (int) ((time - START) / STEP)); }

    private boolean isOurs(String dimension, int x, int z, long time) {
        return Rim.isOurs(x, z, time, (cx, cz) -> found(dimension, cx, cz, Tile.NEW), (cx, cz) -> found(dimension, cx, cz, Tile.OLD | Tile.OURS));
    }

    private long found(String dimension, int x, int z, int ages) {
        Tile tile = tile(chunk(dimension, x, z));
        int at = (z & 31) * 32 + (x & 31);
        return (tile.ages[at] & ages) == 0 ? Long.MAX_VALUE : START + (long) tile.times[at] * STEP;
    }

    synchronized Age age(String dimension, int x, int z) {
        return age(tile(chunk(dimension, x, z)).ages[(z & 31) * 32 + (x & 31)]);
    }

    /** For the 32 by 32 chunks of a tile on level 1. */
    Age[] ages(Key key) {
        Tile tile = look(key);
        Age[] ages = new Age[32 * 32];
        for (int i = 0; i < ages.length; i++) ages[i] = tile == null ? Age.UNKNOWN : age(tile.ages[i]);
        return ages;
    }

    /** When each of the 32 by 32 chunks of a tile on level 1 was seen first, or null when none was. 0 is never. */
    int[] times(Key key) {
        Tile tile = look(key);
        return tile == null ? null : tile.times;
    }

    synchronized void flush() { journal.flush(); }

    private static Age age(byte sign) {
        return switch (sign) {
            case Tile.NEW, Tile.OURS -> Age.NEW;
            case Tile.OLD -> Age.OLD;
            case Tile.OLD_1_12 -> Age.OLD_1_12;
            default -> Age.UNKNOWN;
        };
    }

    private static Key chunk(String dimension, int x, int z) { return new Key(dimension, Tile.FIRST, x >> 5, z >> 5); }

    /** A copy to draw from, or null when nothing was seen there. Doesn't push other tiles out of memory. */
    Tile look(Key key) {
        synchronized (this) {
            Tile tile = tiles.get(key);
            if (tile != null) {
                if (tile.version == 0 && tile.saved == 0) return null;
                return tile.copy();
            }
        }
        return read(key);
    }

    /** Changes whenever the tile does. Null when nothing was seen there. */
    String stamp(Key key) {
        synchronized (this) {
            Tile tile = tiles.get(key);
            if (tile != null && tile.dirty()) return Long.toString(tile.id, 36) + "." + tile.version;
        }
        try {
            var is = Files.readAttributes(file(key), BasicFileAttributes.class);
            return Long.toString(is.lastModifiedTime().to(TimeUnit.MICROSECONDS), 36) + "-" + Long.toString(is.size(), 36);
        } catch (IOException e) {
            return null;
        }
    }

    /** From memory or disk, or a new one. */
    private Tile tile(Key key) {
        Tile tile = tiles.get(key);
        if (tile != null) return tile;
        tile = read(key);
        if (tile == null) tile = new Tile(key);
        else tile.version = tile.saved = 1;
        tiles.put(key, tile);
        trim(tile);
        return tile;
    }

    /** Lets go of the least used tiles that are safe on disk. */
    private void trim(Tile keep) {
        var all = tiles.values().iterator();
        while (tiles.size() > mostTiles && all.hasNext()) {
            Tile eldest = all.next();
            if (eldest != keep && !eldest.dirty() && !eldest.grown) all.remove();
        }
    }

    private Tile read(Key key) {
        Path file = file(key);
        try {
            return Tile.read(key, Files.readAllBytes(file));
        } catch (NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            LOG.warn("Can't read the map tile {}, so it is put aside: {}", file.getFileName(), e.toString());
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException again) {
                LOG.warn("Can't move it either: {}", again.toString());
            }
            return null;
        }
    }

    Path file(Key key) { return key.in(folder); }

    /** Passes changes on to the levels above, in memory. */
    synchronized void grow() {
        for (int level = Tile.FIRST; level < Tile.LAST; level++) {
            for (Tile tile : List.copyOf(tiles.values())) {
                if (tile.key.level() != level || !tile.grown) continue;
                tile.grown = false;
                tile(tile.key.parent()).take(tile);
            }
        }
    }

    /** Whether so much is waiting that it should be written now. */
    synchronized boolean crowded() { return tiles.size() > mostTiles; }
    synchronized boolean overcrowded() { return tiles.size() > mostTiles * 2; }

    /** Writes what changed. The closest levels go first, so {@link #check} can see what is missing above. */
    void save() {
        synchronized (saving) {
            grow();
            List<Tile> dirty;
            int upTo;
            synchronized (this) {
                upTo = journal.next();
                dirty = new ArrayList<>(tiles.values().stream().filter(Tile::dirty).toList());
            }
            dirty.sort(Comparator.comparingInt(t -> t.key.level()));
            try {
                for (Tile tile : dirty) write(tile);
                journal.forget(upTo);
                synchronized (this) {
                    trim(null);
                }
                checkRoom();
            } catch (IOException e) {
                LOG.warn("Can't write the map, trying again later: {}", e.toString());
                forgetSome();
            }
        }
    }

    private void write(Tile tile) throws IOException {
        Tile copy;
        synchronized (this) {
            copy = tile.copy();
        }
        byte[] bytes = copy.bytes();
        Path file = file(tile.key);
        long before = Files.exists(file) ? onDisk(Files.size(file)) : 0;
        SafeFile.write(file, bytes);
        size.addAndGet(onDisk(bytes.length) - before);
        synchronized (this) {
            tile.saved = copy.version;
        }
    }

    /** With a broken disk the map must not fill the memory. */
    private synchronized void forgetSome() {
        var all = tiles.values().iterator();
        while (tiles.size() > mostTiles * 2 && all.hasNext()) {
            all.next();
            all.remove();
        }
    }

    private void checkRoom() throws IOException {
        if (!Files.isDirectory(folder)) return;
        boolean now = size.get() > mostBytes || Files.getFileStore(folder).getUsableSpace() < SPARE;
        if (now && !full) LOG.warn("The map has used its space ({} MB). From now on only the age of new chunks is kept.", size.get() >> 20);
        full = now;
    }

    private static long onDisk(long bytes) { return (bytes + BLOCK - 1) / BLOCK * BLOCK; }

    /** Counts the size, and finds tiles that were written just before a crash so the levels above don't know them. */
    void check(Consumer<Key> behind) throws IOException {
        if (!Files.isDirectory(folder)) return;
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes is) throws IOException {
                size.addAndGet(onDisk(is.size()));
                Key key = key(file);
                if (key == null || key.level() >= Tile.LAST) return FileVisitResult.CONTINUE;
                Path above = file(key.parent());
                if (!Files.exists(above) || Files.getLastModifiedTime(above).compareTo(is.lastModifiedTime()) < 0) behind.accept(key);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException e) { return FileVisitResult.CONTINUE; }
        });
        checkRoom();
    }

    /** Null for a file that isn't a tile. */
    Key key(Path file) {
        Path in = folder.relativize(file);
        String name = file.getFileName().toString();
        if (in.getNameCount() != 4 || !name.endsWith(".map")) return null;
        try {
            String[] at = name.substring(0, name.length() - 4).split("_");
            return new Key(in.getName(0).toString(), Integer.parseInt(in.getName(1).toString()), Integer.parseInt(at[0]), Integer.parseInt(at[1]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    synchronized void growAgain(Key key) { tile(key).grown = true; }

    synchronized int inMemory() { return tiles.size(); }
}
