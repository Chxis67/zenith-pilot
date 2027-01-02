package dev.chxis.zenithpilot.task;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.zenithpilot.core.Finds.Find;
import dev.chxis.zenithpilot.core.Followed;
import dev.chxis.zenithpilot.core.Followed.Begin;
import dev.chxis.zenithpilot.core.Followed.End;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The line of every trail that it followed, for the map. The brain only remembers the last part of its own. Nothing flies by this.
 * Everything here is called with the lock of the tasks and never on the bot's thread, but {@link #all} is safe anywhere.
 */
final class FollowedTrails {
    /** Lines and points in the file. With more, the oldest lines get rougher, and then they give way. */
    static final int MOST = 3000, MOST_POINTS = 60_000;
    private static final int VERSION = 1;
    /** Blocks that a line may lie beside what it flew: at first, and when there is no room. */
    private static final int CLOSE = 16;
    private static final int[] ROUGHER = {64, 256};
    /** Blocks between two points of the brain's path where there was no trail in between. */
    private static final double GAP = TrailFlight.GAP_IN_PATH;
    /** Points that the brain remembers. With that many, the beginning is missing. */
    private static final int BRAIN = 300;
    /** Blocks from a line to a point that is on it already. */
    private static final double SAME = 100;
    /** Seconds between two writes. What is lost in a crash is still in the brain's path. */
    private static final int WRITE = 60;
    /** Without line breaks, since there are so many numbers. */
    private static final Gson GSON = new Gson();

    /** Where it was sent, until it is on a trail there. */
    record Next(Begin begin, Vec2 at) { }

    private static final class Saved {
        int version = VERSION;
        /** The last number given, and the line that the trail it follows or followed last is on, or 0. */
        int last, on;
        Next next;
        /** The last point that was taken from the brain's path. */
        Vec2 until;
        /** Up to when files of older versions were read. */
        long readUntil;
        List<Followed> trails;
    }

    private final Path file;
    private final Disk disk;
    private volatile List<Followed> all = List.of();
    private int last, on;
    private Next next;
    private Vec2 until;
    private long readUntil;
    /** What was flown since the last point that the line keeps. */
    private final List<Vec2> since = new ArrayList<>();
    /** It looks for another trail, so the next one isn't the last one again. */
    private boolean sweeping;
    private int unsaved;
    private boolean changed;

    /**
     * @param notes     what was noted about trails, which says where one ended
     * @param trail     the trail it follows or followed last, or null
     * @param dimension of that trail
     * @param follows   whether it follows that one now
     */
    FollowedTrails(Path folder, Disk disk, List<Find> notes, TrailBrain.Memory trail, String dimension, boolean follows) {
        file = folder.resolve("followed-trails.json");
        this.disk = disk;
        Saved saved = read();
        if (saved != null) {
            all = saved.trails.stream().filter(FollowedTrails::valid).toList();
            last = Math.max(saved.last, all.stream().mapToInt(Followed::number).max().orElse(0));
            on = saved.on;
            next = saved.next != null && saved.next.begin != null && SavedTask.finite(saved.next.at) ? saved.next : null;
            until = SavedTask.finite(saved.until) ? saved.until : null;
            readUntil = saved.readUntil;
        }
        old(folder, notes);
        if (saved == null && trail != null && dimension != null) {
            int before = last;
            old(trail, dimension, 0, notes);
            on = last > before ? last : 0;
            until = trail.recentPath().isEmpty() ? null : trail.recentPath().getLast();
            if (follows && get(on) != null && get(on).end() == End.LEFT) put(end(get(on), null, 0));
        }
        for (Followed f : all) if (f.end() == null && !(follows && f.number() == on)) put(end(f, End.LEFT, f.to()));
        if (changed) save();
    }

    private static boolean valid(Followed f) {
        return f != null && f.number() > 0 && f.dimension() != null && f.begin() != null && Double.isFinite(f.blocks()) && f.points() != null && f.points().length >= 2 && f.points().length % 2 == 0;
    }

    private Saved read() {
        if (Files.notExists(file)) return null;
        String why = "The followed trails couldn't be read";
        try {
            Saved saved = GSON.fromJson(Files.readString(file), Saved.class);
            if (saved != null && saved.version == VERSION && saved.trails != null) {
                if (!saved.trails.stream().allMatch(FollowedTrails::valid)) disk.aside(file, true, "Some of the followed trails couldn't be read", null);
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

    /** Older versions only kept the last part of each trail, in a file of its own. The files stay. */
    private void old(Path folder, List<Find> notes) {
        for (Path one : Splits.files(folder, readUntil)) {
            readUntil = Splits.time(one);
            changed = true;
            try {
                TrailBrain.Memory m = SavedTask.GSON.fromJson(Files.readString(one), TrailBrain.Memory.class);
                if (TrailFlight.valid(m)) old(m, Splits.dimension(m, notes), readUntil, notes);
            } catch (IOException | RuntimeException e) {
                // The splits have said so already.
            }
        }
    }

    /** @param time when it was put aside, or 0 */
    private void old(TrailBrain.Memory m, String dimension, long time, List<Find> notes) {
        List<double[]> pieces = TrailFlight.pieces(m.recentPath());
        for (int i = 0; i < pieces.size(); i++) {
            int[] points = Arrays.stream(pieces.get(i)).mapToInt(v -> (int) Math.round(v)).toArray();
            boolean newest = i == pieces.size() - 1;
            Find ended = Splits.note(notes, dimension, new Vec2(points[points.length - 2], points[points.length - 1]), "Trail ended");
            put(new Followed(++last, dimension, i > 0 ? Begin.AGAIN : m.recentPath().size() < BRAIN ? Begin.FOUND : Begin.UNKNOWN, ended != null ? End.ENDED : newest ? End.LEFT : End.GAP, 0, ended != null ? ended.time() : newest ? time : 0,
                    newest ? m.followed() : 0, CLOSE, Followed.thin(points, CLOSE)));
        }
    }

    /** Oldest first. */
    List<Followed> all() { return all; }

    private Followed get(int number) {
        // Mostly the last one.
        List<Followed> now = all;
        for (int i = now.size() - 1; i >= 0; i--) if (now.get(i).number() == number) return now.get(i);
        return null;
    }

    private Followed open() {
        Followed f = get(on);
        return f == null || f.end() != null ? null : f;
    }

    /** In the place of the one with this number, or as a new one. */
    private void put(Followed f) {
        List<Followed> now = new ArrayList<>(all);
        int at = now.size() - 1;
        while (at >= 0 && now.get(at).number() != f.number()) at--;
        if (at >= 0) now.set(at, f);
        else now.add(f);
        int points = now.stream().mapToInt(x -> x.points().length / 2).sum();
        for (int rough : ROUGHER) for (int i = 0; points > MOST_POINTS && i < now.size(); i++) {
            Followed x = now.get(i);
            if (x.rough() >= rough) continue;
            int[] fewer = Followed.thin(x.points(), rough);
            points -= (x.points().length - fewer.length) / 2;
            now.set(i, new Followed(x.number(), x.dimension(), x.begin(), x.end(), x.from(), x.to(), x.blocks(), rough, fewer));
        }
        while (now.size() > 1 && (now.size() > MOST || points > MOST_POINTS)) points -= now.removeFirst().points().length / 2;
        all = List.copyOf(now);
        changed = true;
    }

    private static Followed end(Followed f, End how, long time) { return new Followed(f.number(), f.dimension(), f.begin(), how, f.from(), time, f.blocks(), f.rough(), f.points()); }

    private void begin(Begin how, String dimension, Vec2 at, double blocks, long time) {
        put(new Followed(++last, dimension, how, null, time, time, blocks, CLOSE, new int[]{(int) Math.round(at.x()), (int) Math.round(at.z())}));
        on = last;
        since.clear();
    }

    /** What the brain's path has more than the last time. Once a second while it follows a trail. */
    void walk(TrailFlight.Now now, String dimension, long time) {
        if (now.memory() == null || dimension == null) return;
        sweeping |= now.phase() == TrailBrain.Phase.SWEEPING;
        List<Vec2> path = now.memory().recentPath();
        for (Vec2 p : path.subList(after(path), path.size())) {
            add(dimension, p, time);
            until = p;
        }
        if (changed && ++unsaved >= WRITE) save();
    }

    /** Where the new points begin. */
    private int after(List<Vec2> path) {
        if (until == null) return 0;
        int at = path.lastIndexOf(until);
        if (at >= 0) return at + 1;
        // After a crash the line can be further than the brain, which then flies the last part again.
        Followed line = get(on);
        for (at = path.size(); line != null && at > 0 && line.far(path.get(at - 1).x(), path.get(at - 1).z()) > SAME; ) at--;
        return at;
    }

    private void add(String dimension, Vec2 p, long time) {
        Followed now = open();
        if (now != null && until != null && until.distance(p) >= GAP) {
            put(end(now, End.GAP, now.to()));
            begin(Begin.AGAIN, dimension, p, now.blocks(), time);
            return;
        }
        if (now == null) {
            Followed before = get(on);
            if (next != null && next.at.distance(p) < GAP) {
                begin(next.begin, dimension, next.at, 0, time);
                next = null;
            } else {
                if (next != null) nothing(dimension, time);
                // After a round without finding it, the trail did go on.
                boolean again = before != null && before.end() == End.ENDED && !before.isNothing() && !sweeping;
                if (again) put(end(before, End.GAP, before.to()));
                begin(again ? Begin.AGAIN : Begin.FOUND, dimension, p, again ? before.blocks() : 0, time);
                sweeping = false;
                return;
            }
            sweeping = false;
        }
        longer(open(), p, time);
    }

    private void longer(Followed f, Vec2 p, long time) {
        int[] points = f.points();
        int n = points.length, x = (int) Math.round(p.x()), z = (int) Math.round(p.z());
        if (points[n - 2] == x && points[n - 1] == z) return;
        // The last point gives way as long as all since the one before it stay close to the line.
        boolean straight = n >= 4 && since.size() < 200 && since.stream().allMatch(s -> Followed.beside(s.x(), s.z(), points[n - 4], points[n - 3], x, z) <= CLOSE)
                && Followed.beside(points[n - 2], points[n - 1], points[n - 4], points[n - 3], x, z) <= CLOSE;
        if (!straight) since.clear();
        since.add(p);
        int[] more = Arrays.copyOf(points, straight ? n : n + 2);
        more[more.length - 2] = x;
        more[more.length - 1] = z;
        put(new Followed(f.number(), f.dimension(), f.begin(), null, f.from(), time, f.blocks() + Math.hypot(x - points[n - 2], z - points[n - 1]), f.rough(), more));
    }

    /** It was sent there, and no trail was there. */
    private void nothing(String dimension, long time) {
        begin(next.begin, dimension, next.at, 0, time);
        put(end(open(), End.ENDED, time));
        next = null;
    }

    /** After {@link #walk}, so the line goes as far as this. */
    void happened(Flight.Event e, String dimension, long time) {
        if (dimension == null) return;
        switch (e.kind()) {
            case TRAIL_ENDED, TRAIL_FINISHED, BRANCH_TAKEN -> {
                if (open() != null) put(end(open(), End.ENDED, time));
                else if (next != null) nothing(dimension, time);
                if (e.kind() == Flight.Kind.BRANCH_TAKEN) next = new Next(Begin.SPLIT, e.at());
                save();
            }
            case ZIGZAG_LEFT, FAILED -> {
                if (open() != null) put(end(open(), End.LEFT, time));
                save();
            }
            default -> { }
        }
    }

    /** Something else is flown now. @param now the trail until then, or null */
    void leave(TrailFlight.Now now, String dimension, long time) {
        if (now == null) return;
        walk(now, dimension, time);
        if (open() != null) put(end(open(), End.LEFT, time));
        save();
    }

    /** It follows another trail now. @param to where it was sent, or null for the one it is flying along */
    void other(Next to) {
        next = to;
        until = null;
        on = 0;
        sweeping = false;
        save();
    }

    /** It goes on with the last one. */
    void goOn() {
        Followed f = get(on);
        if (f == null || f.end() != End.LEFT || next != null) return;
        put(end(f, null, f.to()));
        save();
    }

    /** What is in a file with this time is here already. */
    void wrote(long time) {
        readUntil = Math.max(readUntil, time);
        save();
    }

    private void save() {
        Saved s = new Saved();
        s.last = last;
        s.on = on;
        s.next = next;
        s.until = until;
        s.readUntil = readUntil;
        s.trails = all;
        unsaved = 0;
        changed = false;
        disk.replace(file, () -> GSON.toJson(s));
    }
}
