package dev.chxis.zenithpilot.task;

import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.Finds.Find;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Which finds to fly around: each place once, also over restarts, and not one after the other for ever. */
final class Rounds {
    /** Blocks. Closer to one that it flew around already, a find belongs to that one. */
    static final double SAME = 320;
    /** Blocks it goes back for one. They are reported a few hundred blocks after passing them. */
    private static final double FURTHEST = 1500;
    private static final int MOST_AN_HOUR = 6, MOST_WAITING = 50, MOST_KEPT = 5000;
    private static final int VERSION = 1;

    record Place(String dimension, int x, int z) { }

    private static final class Saved {
        int version = VERSION;
        List<Place> places;
    }

    private final Path file;
    private final Disk disk;
    private final List<Place> done;
    private final Queue<Find> waiting = new ConcurrentLinkedQueue<>();
    private final Deque<Long> begun = new ArrayDeque<>();

    Rounds(Path folder, Disk disk) {
        file = folder.resolve("rounds.json");
        this.disk = disk;
        done = new ArrayList<>(read());
    }

    private List<Place> read() {
        if (Files.notExists(file)) return List.of();
        String why = "The places it flew around couldn't be read, so it may fly around one again";
        try {
            Saved saved = SavedTask.GSON.fromJson(Files.readString(file), Saved.class);
            if (saved != null && saved.version == VERSION && saved.places != null) return saved.places.stream().filter(p -> p != null && p.dimension != null).toList();
            disk.aside(file, false, why, null);
        } catch (JsonParseException | CharacterCodingException e) {
            disk.aside(file, false, why, e);
        } catch (IOException | RuntimeException e) {
            disk.problem(why, e);
        }
        return List.of();
    }

    /** On any thread. */
    void found(Find f) { if (waiting.size() < MOST_WAITING) waiting.add(f); }

    boolean isWaiting() { return !waiting.isEmpty(); }

    /** None of those that wait gets a round. */
    void forget() { waiting.clear(); }

    /** The next one that gets a round from here, or null. */
    Find next(String dimension, Vec2 from, long now) {
        begun.removeIf(t -> now - t >= 3_600_000);
        for (Find f; (f = waiting.poll()) != null; ) {
            if (begun.size() >= MOST_AN_HOUR || !dimension.equals(f.dimension()) || from.distance(new Vec2(f.x(), f.z())) > FURTHEST || isDone(f)) continue;
            begun.add(now);
            done.add(new Place(f.dimension(), f.x(), f.z()));
            if (done.size() > MOST_KEPT) done.removeFirst();
            Saved s = new Saved();
            s.places = List.copyOf(done);
            disk.replace(file, () -> SavedTask.GSON.toJson(s));
            return f;
        }
        return null;
    }

    private boolean isDone(Find f) { return done.stream().anyMatch(p -> p.dimension.equals(f.dimension()) && Math.hypot(p.x - f.x(), p.z - f.z()) < SAME); }
}
