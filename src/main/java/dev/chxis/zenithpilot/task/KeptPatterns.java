package dev.chxis.zenithpilot.task;

import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.Vec2;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Spirals, lanes and boxes that something else replaced, newest first, so that someone can go on with them. They have a file
 * of their own, which older versions leave alone. Nothing here is flown before someone asks for it.
 */
final class KeptPatterns {
    static final int MOST = 5;
    private static final int VERSION = 1;

    /**
     * A pattern exactly as it was.
     * @param kept  when that was, as milliseconds. No two have the same, so it also names one
     * @param since when someone gave it, or 0
     * @param spot  where to go on
     */
    record One(long kept, long since, String dimension, Legs legs, Vec2 spot) {
        private boolean valid() { return kept > 0 && dimension != null && legs != null && legs.valid() && SavedTask.finite(spot); }
        /** The same pattern and at least as far, so the other one adds nothing. */
        private boolean covers(One o) { return dimension.equals(o.dimension) && legs.covers(legs.progress(spot), o.legs, o.legs.progress(o.spot)); }
    }

    private static final class Saved {
        int version = VERSION;
        List<One> patterns;
    }

    private final Path file;
    private final Disk disk;
    private volatile List<One> all = List.of();

    /** @param now what it flies, or null. After a crash in the middle of a change that can be in both files */
    KeptPatterns(Path file, Disk disk, One now) {
        this.file = file;
        this.disk = disk;
        List<One> read = read();
        all = read.stream().filter(o -> now == null || !now.covers(o)).limit(MOST).toList();
    }

    /** What can't be read is put aside and not deleted, and never keeps the rest from starting. */
    private List<One> read() {
        if (Files.notExists(file)) return List.of();
        String why = "The patterns to go on with couldn't be read";
        try {
            Saved saved = SavedTask.GSON.fromJson(Files.readString(file), Saved.class);
            if (saved != null && saved.version == VERSION && saved.patterns != null) {
                List<One> good = saved.patterns.stream().filter(o -> o != null && o.valid()).toList();
                if (good.size() < saved.patterns.size()) aside(true, "Some of the patterns to go on with couldn't be read", null);
                return good;
            }
            aside(false, why, null);
        } catch (JsonParseException | CharacterCodingException e) {
            aside(false, why, e);
        } catch (IOException | RuntimeException e) {
            disk.problem(why, e);
        }
        return List.of();
    }

    private void aside(boolean copy, String why, Exception e) {
        Path to = file.resolveSibling(file.getFileName() + ".damaged-" + System.currentTimeMillis());
        try {
            if (copy) Files.copy(file, to);
            else Files.move(file, to);
            disk.problem(why + ". The file is kept as " + to.getFileName(), e);
        } catch (IOException | RuntimeException again) {
            disk.problem(why + ", and the file couldn't be put aside", again);
        }
    }

    List<One> all() { return all; }

    One get(long kept) { return all.stream().filter(o -> o.kept == kept).findFirst().orElse(null); }

    /**
     * Something else is flown now. {@link #settle} has to follow when that is on its way to the disk.
     *
     * @param old  what was flown, or null when it isn't worth keeping
     * @param next one of these that is flown now, or null
     * @return the oldest one when it had to make room, or null
     */
    One change(One old, One next) {
        List<One> left = new ArrayList<>(all);
        left.remove(next);
        if (old != null && (next == null || !next.covers(old))) {
            One further = left.stream().filter(o -> o.covers(old)).findFirst().orElse(null);
            left.removeIf(o -> o == further || old.covers(o));
            // The name has to be a new one, also when the clock was put back or two come at the same moment.
            long kept = Math.max(old.kept, all.stream().mapToLong(One::kept).max().orElse(0) + 1);
            One is = further == null ? old : further;
            left.addFirst(new One(kept, is.since, is.dimension, is.legs, is.spot));
        }
        One gone = left.size() > MOST ? left.removeLast() : null;
        all = List.copyOf(left);
        // The next one stays in the file until it is saved as the task, so a crash between the two can't lose it.
        if (next != null) left.add(next);
        String text = json(left);
        disk.replace(file, () -> text);
        return gone;
    }

    void settle() { disk.replace(file, () -> json(all)); }

    private static String json(List<One> patterns) {
        Saved s = new Saved();
        s.patterns = patterns.stream().filter(Objects::nonNull).toList();
        return SavedTask.GSON.toJson(s);
    }
}
