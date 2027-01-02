package dev.chxis.zenithpilot.task;

import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.zenithpilot.core.Finds.Find;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Every way at a split that wasn't taken, and every trail that was left in the middle, of all trails until they are followed.
 * The brain only knows those of its own trail. Everything here is called with the lock of the tasks, but {@link #all} is safe anywhere.
 */
final class Splits {
    /** More than years of flying. The oldest give way. */
    private static final int MOST = 5000;
    private static final int VERSION = 1;
    /** Blocks between two reports of the same one, and how far beside it a trail passes that goes along it. */
    private static final double SAME = 160, ALONG = 96;
    /** Degrees between two ways that are the same. */
    private static final double TURNED = 60, STRAIGHT = 30;
    /** Blocks between a split and the note about it. */
    private static final double NOTE = 32;

    /**
     * @param number its name, never used twice
     * @param left   it was on this trail and left it here
     * @param seen   as milliseconds, or 0 when that isn't known
     * @param own    the trail it follows knows it too
     */
    record One(int number, boolean left, String dimension, Vec2 at, float yaw, long seen, boolean own) {
        private boolean valid() { return number > 0 && dimension != null && SavedTask.finite(at) && Float.isFinite(yaw); }
        private One own(boolean is) { return is == own ? this : new One(number, left, dimension, at, yaw, seen, is); }
        private boolean is(String where, Vec2 place, float heading, double blocks, double degrees) {
            return dimension.equals(where) && at.distance(place) < blocks && Math.abs(Math.IEEEremainder(yaw - heading, 360)) < degrees;
        }
    }

    private static final class Saved {
        int version = VERSION;
        /** The last number given, the one it is on the way to or 0, and up to when files of older versions were read. */
        int last, going;
        long readUntil;
        List<One> splits;
    }

    private final Path file;
    private final Disk disk;
    private volatile List<One> all = List.of();
    private volatile int going;
    private int last;
    private long readUntil;

    /**
     * @param notes     what was noted about trails, which says when a split was seen and in which dimension
     * @param trail     the trail it follows or followed last, or null
     * @param dimension of that trail
     * @param follows   whether it follows that one now
     */
    Splits(Path folder, Disk disk, List<Find> notes, TrailBrain.Memory trail, String dimension, boolean follows) {
        file = folder.resolve("splits.json");
        this.disk = disk;
        Saved saved = read();
        if (saved != null) {
            all = saved.splits.stream().filter(o -> o != null && o.valid()).toList();
            last = Math.max(saved.last, all.stream().mapToInt(One::number).max().orElse(0));
            going = all.stream().anyMatch(o -> o.number == saved.going) ? saved.going : 0;
            readUntil = saved.readUntil;
        }
        boolean news = old(folder, notes);
        if (!follows) going = 0;
        List<TrailBrain.Branch> own = trail == null ? List.of() : sure(trail);
        // After a crash this can know more than the trail, and that must not be lost.
        all = all.stream().map(o -> o.own && (!follows || own.stream().noneMatch(b -> b.at().equals(o.at))) ? o.own(false) : o).toList();
        if (dimension != null) for (TrailBrain.Branch b : own) news |= add(false, dimension, b, seen(notes, dimension, b.at()), follows);
        if (saved == null && trail != null && dimension != null && !follows && trail.followed() > 0) news |= add(true, dimension, new TrailBrain.Branch(trail.lastTrail(), trail.heading()), 0, false);
        if (news) save();
    }

    private Saved read() {
        if (Files.notExists(file)) return null;
        String why = "The saved splits couldn't be read";
        try {
            Saved saved = SavedTask.GSON.fromJson(Files.readString(file), Saved.class);
            if (saved != null && saved.version == VERSION && saved.splits != null) {
                if (!saved.splits.stream().allMatch(o -> o != null && o.valid())) disk.aside(file, true, "Some of the saved splits couldn't be read", null);
                return saved;
            }
            disk.aside(file, false, why, null);
        } catch (JsonParseException | CharacterCodingException e) {
            disk.aside(file, false, why, e);
        } catch (IOException | RuntimeException e) {
            disk.problem(why, e);
        }
        return null;
    }

    /** Older versions put each trail in a file of its own, and nothing read those. The files stay. */
    private boolean old(Path folder, List<Find> notes) {
        List<Path> files = files(folder, readUntil);
        for (Path one : files) {
            readUntil = time(one);
            try {
                TrailBrain.Memory m = SavedTask.GSON.fromJson(Files.readString(one), TrailBrain.Memory.class);
                if (!TrailFlight.valid(m)) throw new JsonParseException("Something in it is missing");
                String dimension = dimension(m, notes);
                for (TrailBrain.Branch b : sure(m)) add(false, dimension, b, seen(notes, dimension, b.at()), false);
                if (m.followed() > 0) add(true, dimension, new TrailBrain.Branch(m.lastTrail(), m.heading()), readUntil, false);
            } catch (IOException | RuntimeException e) {
                disk.problem("The splits in " + one.getFileName() + " couldn't be read. The file stays as it is", e);
            }
        }
        return !files.isEmpty();
    }

    /** Trails that were put aside after this time, the oldest first. */
    static List<Path> files(Path folder, long after) {
        try (Stream<Path> in = Files.list(folder)) {
            return in.filter(f -> time(f) > after).sorted(Comparator.comparingLong(Splits::time)).toList();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    /** They don't say where they belong, but the notes of their splits do. Without any it can only be the overworld, where trails are followed. */
    static String dimension(TrailBrain.Memory m, List<Find> notes) {
        return Stream.concat(Stream.of(m.lastTrail()), m.branches().stream().map(TrailBrain.Branch::at))
                .map(at -> note(notes, null, at)).filter(n -> n != null).map(Find::dimension).findFirst().orElse("minecraft:overworld");
    }

    /** From a name like trail-1700000000000.json, or 0. */
    static long time(Path file) {
        String name = file.getFileName().toString();
        return name.matches("trail-\\d{1,18}\\.json") ? Long.parseLong(name.substring(6, name.length() - 5)) : 0;
    }

    private static Find note(List<Find> notes, String dimension, Vec2 at) { return note(notes, dimension, at, "Side trail", "Left a zigzag"); }

    /** The newest one with one of these titles that is right there, or null. */
    static Find note(List<Find> notes, String dimension, Vec2 at, String... titles) {
        for (int i = notes.size() - 1; i >= 0; i--) {
            Find f = notes.get(i);
            if (List.of(titles).contains(f.title()) && f.dimension() != null && (dimension == null || dimension.equals(f.dimension())) && Math.hypot(f.x() - at.x(), f.z() - at.z()) < NOTE) return f;
        }
        return null;
    }

    private static long seen(List<Find> notes, String dimension, Vec2 at) {
        Find f = note(notes, dimension, at);
        return f == null ? 0 : f.time();
    }

    private static List<TrailBrain.Branch> sure(TrailBrain.Memory m) { return m.branches().stream().map(TrailBrain::sure).filter(b -> b != null).toList(); }

    List<One> all() { return all; }
    One get(int number) { return all.stream().filter(o -> o.number == number).findFirst().orElse(null); }
    /** The number of the one it is on the way to, or 0. */
    int going() { return going; }

    private boolean add(boolean left, String dimension, TrailBrain.Branch b, long seen, boolean own) {
        List<One> now = new ArrayList<>(all);
        One o = now.stream().filter(x -> x.dimension.equals(dimension) && x.at.equals(b.at())).findFirst().orElse(null);
        // Its own ones are never the same, or it would know one less.
        if (o == null) o = now.stream().filter(x -> !(own && x.own) && x.is(dimension, b.at(), b.heading(), SAME, TURNED)).findFirst().orElse(null);
        if (o != null) {
            // The trail knows it by its own place, so that it is found again there.
            One is = !own ? o : o.at.equals(b.at()) ? o.own(true) : new One(o.number, o.left, dimension, b.at(), b.heading(), o.seen, true);
            if (is == o) return false;
            now.set(now.indexOf(o), is);
            all = List.copyOf(now);
            return true;
        }
        now.add(new One(++last, left, dimension, b.at(), b.heading(), seen, own));
        if (now.size() > MOST) now.removeFirst();
        all = List.copyOf(now);
        return true;
    }

    private boolean remove(Predicate<One> which) {
        List<One> left = all.stream().filter(which.negate()).toList();
        boolean changed = left.size() < all.size();
        all = left;
        return changed;
    }

    /** Once a second while it follows a trail. @param pos where the account is, and yaw where it flies, or null when it isn't in the world */
    void update(TrailFlight.Now now, String dimension, Vec2 pos, float yaw, long time) {
        if (now.memory() == null || dimension == null || now.phase() == null) return;
        List<TrailBrain.Branch> own = sure(now.memory());
        boolean changed = false;
        for (TrailBrain.Branch b : own) changed |= add(false, dimension, b, time, true);
        // The brain forgets one as soon as it sets out for it. Here it stays until it is there.
        if (now.phase() == TrailBrain.Phase.TO_BRANCH) for (One o : all) if (o.number != going && o.own && o.at.equals(now.memory().lastTrail())) {
            int before = going;
            changed |= remove(was -> was.number == before);
            going = o.number;
            changed = true;
        }
        boolean on = now.phase() == TrailBrain.Phase.FOLLOWING;
        if (going != 0 && (on || now.finished())) {
            changed |= remove(o -> o.number == going);
            going = 0;
        }
        changed |= remove(o -> o.own && o.number != going && own.stream().noneMatch(b -> b.at().equals(o.at)));
        // It goes along one that it knew from another trail.
        if (on && pos != null) changed |= remove(o -> !o.own && o.is(dimension, pos, yaw, ALONG, STRAIGHT));
        if (changed) save();
    }

    /** Something else is flown now. @param now the trail until then, or null */
    void leave(TrailFlight.Now now, String dimension, long time) {
        if (now == null) return;
        // On the way to one of these, that one is still here.
        if (dimension != null && going == 0 && !now.isDone()) add(true, dimension, new TrailBrain.Branch(now.memory().lastTrail(), now.memory().heading()), time, false);
        all = all.stream().map(o -> o.own(false)).toList();
        going = 0;
        save();
    }

    /** It is sent to this one. */
    void goTo(One one) {
        going = one.number;
        save();
    }

    /** The closest one within some blocks, or null. */
    One nearest(String dimension, Vec2 from, double within) {
        return all.stream().filter(o -> o.dimension.equals(dimension) && o.at.distance(from) <= within).min(Comparator.comparingDouble(o -> o.at.distance(from))).orElse(null);
    }

    /** It goes on with the trail that it left here. */
    void backTo(String dimension, TrailBrain.Memory trail) {
        if (remove(o -> o.left && o.is(dimension, trail.lastTrail(), trail.heading(), SAME, TURNED))) save();
    }

    /** What is in a file with this time is here already. */
    void wrote(long time) { 
        readUntil = Math.max(readUntil, time);
        save();
    }

    private void save() {
        Saved s = new Saved();
        s.last = last;
        s.going = going;
        s.readUntil = readUntil;
        s.splits = all;
        disk.replace(file, () -> SavedTask.GSON.toJson(s));
    }
}
