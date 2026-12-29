package dev.chxis.stashfinder.flight;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.AtomicFile;
import dev.chxis.stashfinder.core.Vec2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Everything needed to continue a pattern.
 *
 * @param spot     exact position on the pattern when it was last flown
 * @param distance blocks flown in the pattern
 * @param box      the area for a box pattern, otherwise null
 */
record SavedPattern(int version, Pattern pattern, boolean autoGap, int overlap, long leg, Vec2 spot, double distance, Box box) {
    static final int VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    SavedPattern(int version, Pattern pattern, boolean autoGap, int overlap, long leg, Vec2 spot, double distance) {
        this(version, pattern, autoGap, overlap, leg, spot, distance, null);
    }

    /** A box whose search hasn't started, because the gap isn't known yet. It has gap 0. */
    static SavedPattern unmeasured(Box box, Vec2 player, boolean autoGap, int overlap) {
        return new SavedPattern(VERSION, new Pattern(Pattern.Kind.BOX, player, 0, 1, Heading.NORTH, true), autoGap, overlap, 0, player, 0, box);
    }

    /** Whether a box has been searched to the end. */
    boolean finished() { return box != null && pattern.gapChunks() > 0 && leg >= box.legs(pattern.gapChunks()); }

    /** @param saved null when there is nothing to continue
     *  @param kept  where an old or damaged file was moved to, or null */
    record Loaded(SavedPattern saved, Path kept) { }

    /** A damaged file is moved aside, not deleted. Throws when the file could not be read or moved. */
    static Loaded load(Path file) throws IOException {
        if (Files.notExists(file)) return new Loaded(null, null);
        byte[] bytes = Files.readAllBytes(file);
        try {
            SavedPattern saved = GSON.fromJson(new String(bytes, StandardCharsets.UTF_8), SavedPattern.class);
            if (saved != null && saved.valid()) return new Loaded(saved, null);
        } catch (JsonParseException e) {
            // Damaged, handled below.
        }
        return new Loaded(null, moveAside(file, "damaged"));
    }

    /** @return the new path, or null when there was no file */
    static Path moveAside(Path file, String why) throws IOException {
        if (Files.notExists(file)) return null;
        String name = file.getFileName().toString().replaceFirst("\\.json$", "");
        Path target = file.resolveSibling(name + "." + why + "-" + System.currentTimeMillis() + ".json");
        return Files.move(file, target);
    }

    /** Makes the file the previous one, if there is a file. */
    static void keep(Path file, Path previous) throws IOException {
        if (Files.exists(file)) Files.move(file, previous, StandardCopyOption.REPLACE_EXISTING);
    }

    static void swap(Path file, Path previous) throws IOException {
        Path between = file.resolveSibling(file.getFileName() + ".swap");
        keep(file, between);
        keep(previous, file);
        keep(between, previous);
    }

    void save(Path file) throws IOException { AtomicFile.write(file, GSON.toJson(this)); }

    private boolean valid() {
        return version == VERSION && pattern != null && pattern.kind() != null && pattern.first() != null
                && (box == null ? pattern.kind() != Pattern.Kind.BOX && pattern.gapChunks() > 0
                        : pattern.kind() == Pattern.Kind.BOX && box.valid() && pattern.gapChunks() >= 0)
                && pattern.laneLength() > 0
                && finite(pattern.start()) && finite(spot) && leg >= 0 && Double.isFinite(distance);
    }

    private static boolean finite(Vec2 v) { return v != null && Double.isFinite(v.x()) && Double.isFinite(v.z()); }
}
