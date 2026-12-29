package dev.chxis.stashfinder.follow;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.AtomicFile;
import dev.chxis.stashfinder.core.Vec2;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** A trail on disk, to go on with after a logout. */
record SavedTrail(int version, TrailBrain.Memory memory) {
    private static final int VERSION = 1;
    private static final Gson GSON = new Gson();

    static void save(Path file, TrailBrain.Memory memory) throws IOException {
        AtomicFile.write(file, GSON.toJson(new SavedTrail(VERSION, memory)));
    }

    /** @return null when there is nothing usable */
    static TrailBrain.Memory load(Path file) throws IOException {
        if (Files.notExists(file)) return null;
        try {
            SavedTrail saved = GSON.fromJson(Files.readString(file), SavedTrail.class);
            return saved != null && saved.version == VERSION && valid(saved.memory) ? saved.memory : null;
        } catch (JsonParseException e) {
            return null;
        }
    }

    /** Keeps the last trail as a .previous file, so starting a new one never loses its branches. Older ones get a number. */
    static void putAside(Path file) throws IOException {
        if (Files.notExists(file)) return;
        Path previous = file.resolveSibling(file.getFileName() + ".previous");
        if (Files.exists(previous)) Files.move(previous, file.resolveSibling(file.getFileName() + ".previous-" + System.currentTimeMillis()), StandardCopyOption.REPLACE_EXISTING);
        Files.move(file, previous, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Blocks to the closest known part: where it was left, the way flown, or a saved branch. */
    static double distance(TrailBrain.Memory m, Vec2 from) {
        double d = m.lastTrail().distance(from);
        for (Vec2 p : m.recentPath()) d = Math.min(d, p.distance(from));
        for (var b : m.branches()) d = Math.min(d, b.at().distance(from));
        return d;
    }

    private static boolean valid(TrailBrain.Memory m) {
        return m != null && finite(m.lastTrail()) && Float.isFinite(m.heading()) && Double.isFinite(m.followed())
                && m.branches() != null && m.branches().stream().allMatch(b -> b != null && finite(b.at()) && Float.isFinite(b.heading()))
                && m.recentPath() != null && m.recentPath().stream().allMatch(SavedTrail::finite)
                && (m.stops() == null || m.stops().stream().allMatch(SavedTrail::finite));
    }

    private static boolean finite(Vec2 v) { return v != null && Double.isFinite(v.x()) && Double.isFinite(v.z()); }
}
