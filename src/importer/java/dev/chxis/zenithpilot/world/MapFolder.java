package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.world.Tile.Key;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Map tiles in a folder that no ZenithProxy is using. */
final class MapFolder {
    interface Work<T> { void on(T one) throws Exception; }

    final Path folder;

    MapFolder(Path folder) { this.folder = folder; }

    Tile read(Key key) throws IOException {
        try {
            return Tile.read(key, Files.readAllBytes(key.in(folder)));
        } catch (NoSuchFileException e) {
            return null;
        }
    }

    void write(Tile tile) throws IOException { SafeFile.write(tile.key.in(folder), tile.bytes()); }

    /** When a tile was written, or null. */
    FileTime written(Key key) throws IOException {
        try {
            return Files.getLastModifiedTime(key.in(folder));
        } catch (NoSuchFileException e) {
            return null;
        }
    }

    Set<Key> keys(String dimension, int level) throws IOException {
        Set<Key> keys = new HashSet<>();
        Path in = folder.resolve(dimension).resolve(String.valueOf(level));
        if (!Files.isDirectory(in)) return keys;
        try (var files = Files.walk(in, 2)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                if (!name.matches("-?\\d+_-?\\d+\\.map")) continue;
                String[] at = name.substring(0, name.length() - 4).split("_");
                keys.add(new Key(dimension, level, Integer.parseInt(at[0]), Integer.parseInt(at[1])));
            }
        }
        return keys;
    }

    static List<Key> children(Key key) {
        int x = key.x() * 2, z = key.z() * 2, level = key.level() - 1;
        return List.of(new Key(key.dimension(), level, x, z), new Key(key.dimension(), level, x + 1, z), new Key(key.dimension(), level, x, z + 1),
            new Key(key.dimension(), level, x + 1, z + 1));
    }

    /** Draws a tile again when one of the four below it is newer. */
    void draw(Key key) throws IOException {
        FileTime mine = written(key);
        Tile tile = null;
        for (Key below : children(key)) {
            FileTime theirs = written(below);
            if (theirs == null || mine != null && theirs.compareTo(mine) <= 0) continue;
            if (tile == null) tile = read(key);
            if (tile == null) tile = new Tile(key);
            tile.take(read(below));
        }
        if (tile != null) write(tile);
    }

    /** Does the same with many things at once, and tells how far it is. */
    static <T> void each(String what, List<T> all, int threads, Work<T> work) throws Exception {
        if (all.isEmpty()) return;
        long begin = System.nanoTime();
        AtomicInteger next = new AtomicInteger(), done = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(threads, r -> {
            Thread thread = new Thread(r);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        try {
            Future<?>[] running = new Future[threads];
            for (int t = 0; t < threads; t++) running[t] = pool.submit(() -> {
                for (int i; (i = next.getAndIncrement()) < all.size(); ) {
                    work.on(all.get(i));
                    int now = done.incrementAndGet();
                    if (now % 1000 != 0 && now != all.size()) continue;
                    long seconds = (System.nanoTime() - begin) / 1_000_000_000;
                    System.out.printf("%s: %d of %d, %d s, about %d s left%n", what, now, all.size(), seconds, seconds * (all.size() - now) / now);
                }
                return null;
            });
            for (Future<?> one : running) one.get();
        } catch (ExecutionException e) {
            next.set(all.size());
            throw e.getCause() instanceof Exception cause ? cause : e;
        } finally {
            pool.shutdown();
        }
    }
}
