package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.search.Squares;
import dev.chxis.zenithpilot.world.Tile.Key;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads the ages from level 4 of the map. That is the last level where each chunk has its own age, so nothing is lost,
 * and there are 64 times fewer files than on level 1.
 */
final class AgeSquares implements Squares {
    private static final int LEVEL = 4;

    private final TileStore tiles;

    AgeSquares(TileStore tiles) { this.tiles = tiles; }

    /** A tile made in the last minutes may not be on disk yet. Then it comes the next time. */
    @Override public Map<Place, String> stamps(String dimension) throws IOException {
        Map<Place, String> all = new HashMap<>();
        Path folder = tiles.file(new Key(dimension, LEVEL, 0, 0)).getParent().getParent();
        if (!Files.isDirectory(folder)) return all;
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes is) {
                Key key = tiles.key(file);
                String stamp = key == null ? null : tiles.stamp(key);
                if (stamp != null) all.put(new Place(key.x(), key.z()), stamp);
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException e) { return FileVisitResult.CONTINUE; }
        });
        return all;
    }

    @Override public byte[] square(String dimension, Place place) {
        Tile tile = tiles.look(new Key(dimension, LEVEL, place.x(), place.z()));
        if (tile == null) return null;
        byte[] cells = new byte[SIDE * SIDE];
        for (int i = 0; i < cells.length; i++) {
            byte age = tile.ages[i];
            // Without an age it was still seen, and then a colour is there.
            cells[i] = (age & Tile.OLD) != 0 ? OLD : (age & Tile.OLD_1_12) != 0 ? OLD_1_12 : age != 0 || !MapColors.isNothing(tile.colors[i]) ? NEW : UNSEEN;
        }
        return cells;
    }
}
