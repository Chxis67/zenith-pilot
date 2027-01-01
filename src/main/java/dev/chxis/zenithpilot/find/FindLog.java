package dev.chxis.zenithpilot.find;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.StashHit;
import dev.chxis.stashfinder.finder.ChunkFinder;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.task.Disk;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The list on disk, one JSON line per find, and finds.txt with the whole story for people. */
public final class FindLog implements Finds {
    private static final Gson GSON = new Gson();

    private final Path list, readable;
    private final Disk disk;
    private final List<Find> finds;

    public FindLog(Path folder, Disk disk) throws IOException {
        this.disk = disk;
        list = folder.resolve("finds.jsonl");
        readable = folder.resolve("finds.txt");
        List<Find> read = new ArrayList<>();
        if (Files.exists(list)) for (String line : Files.readAllLines(list)) {
            try {
                Find f = GSON.fromJson(line, Find.class);
                if (f == null || f.dimension() == null || f.title() == null || f.why() == null) continue;
                // A later line about the same one has the newer notes.
                int at = index(read, f);
                if (at < 0) read.add(f);
                else read.set(at, f);
            } catch (JsonParseException e) {
                // A line cut short by a crash.
            }
        }
        finds = new CopyOnWriteArrayList<>(read);
    }

    @Override public List<Find> all() { return List.copyOf(finds); }

    private static int index(List<Find> in, Find f) {
        // The newest are asked for most.
        for (int i = in.size() - 1; i >= 0; i--) {
            Find o = in.get(i);
            if (o.time() == f.time() && o.x() == f.x() && o.y() == f.y() && o.z() == f.z() && o.title().equals(f.title()) && o.dimension().equals(f.dimension())) return i;
        }
        return -1;
    }

    /** Adds to the notes of a find. @return the find with them, or null when it isn't listed */
    Find note(Find f, String more) {
        int at = index(finds, f);
        if (at < 0) return null;
        Find old = finds.get(at), now = new Find(old.time(), old.dimension(), old.x(), old.y(), old.z(), old.title(), old.why() + ". " + more, old.big());
        finds.set(at, now);
        disk.append(list, GSON.toJson(now) + "\n");
        disk.append(readable, "The " + old.title().toLowerCase(java.util.Locale.ROOT) + " at X " + old.x() + ", Y " + old.y() + ", Z " + old.z() + " in " + old.dimension() + ":\n  " + more + "\n\n");
        return now;
    }

    /** Something without a chest in it, such as the end of a trail. */
    public void add(Find f) {
        finds.add(f);
        disk.append(list, GSON.toJson(f) + "\n");
    }

    /** @return the find as it is listed, or null when it is too unsure for the list */
    Find add(StashHit hit) {
        disk.append(readable, ChunkFinder.text(hit, ZoneId.systemDefault()));
        if (hit.unsure()) return null;
        String title = (hit.big() ? "Big " : "") + (hit.kind() == StashHit.Kind.BASE ? "base" : "stash");
        Find f = new Find(hit.time().toEpochMilli(), hit.dimension(), hit.x(), hit.y(), hit.z(), Character.toUpperCase(title.charAt(0)) + title.substring(1),
                ChunkFinder.counts(hit) + ". " + String.join(". ", hit.reasons()), hit.big());
        add(f);
        return f;
    }
}
