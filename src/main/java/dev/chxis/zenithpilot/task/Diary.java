package dev.chxis.zenithpilot.task;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks.Answer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;
import java.util.function.Consumer;

/** Counts what a day of flying gave and cost, and tells about it once a day. Safe to use from any thread. */
public final class Diary {
    private static final Gson GSON = new Gson();
    private static final int USUAL_HOUR = 20, OFF = -1, SAVE_EVERY = 60;
    /** Faster than this is a teleport, and more wear than this in a second is another elytra. */
    private static final double FASTEST = 120;
    private static final int MOST_WEAR = 20, MOST_ROCKETS = 4;
    /** Days that are over are kept this long, in days. */
    private static final int YEAR = 366;
    /** What one new elytra gives before it is changed at 4 %. */
    private static final int ELYTRA = 432, USED_UP = 17;
    /** Less than this says nothing about how long the elytras last. */
    private static final long ENOUGH_SECONDS = 3600;
    private static final int ENOUGH_WEAR = 3;

    /** From one summary to the next. Times are in milliseconds since 1970. */
    public static final class Day {
        long from, seconds;
        double blocks;
        int wear, elytras, rockets, left;
        float lowestHealth = 20;

        public long from() { return from; }
        public long seconds() { return seconds; }
        public double blocks() { return blocks; }
        /** Durability lost. */
        public int wear() { return wear; }
        /** Elytras used up. */
        public int elytras() { return elytras; }
        public int rockets() { return rockets; }
        /** Times the account left the server. */
        public int left() { return left; }
        public float lowestHealth() { return lowestHealth; }

        Day copy() {
            Day d = new Day();
            d.from = from;
            d.seconds = seconds;
            d.blocks = blocks;
            d.wear = wear;
            d.elytras = elytras;
            d.rockets = rockets;
            d.left = left;
            d.lowestHealth = lowestHealth;
            return d;
        }
    }

    private static final class Saved {
        Day day;
        /** When the next summary is due. */
        long until;
        Integer hour;
    }

    /** A day that is over. @param finds stashes and bases in it */
    public record Past(Day day, int finds) {
        private boolean valid() { return day != null && day.from > 0 && day.seconds > 0 && Double.isFinite(day.blocks); }
    }

    private final Path file, pastFile;
    private final Disk disk;
    private final Finds finds;
    private final Consumer<Day> summary;
    private final ZoneId zone;
    private final Saved saved;
    /** Oldest first. */
    private List<Past> past;
    private PilotState last;
    private int unsaved;

    /** @param summary told once a day, unless it is turned off or nothing was flown */
    public Diary(Path folder, Disk disk, Finds finds, ZoneId zone, Consumer<Day> summary) throws IOException {
        this.file = folder.resolve("diary.json");
        this.pastFile = folder.resolve("diary-days.json");
        this.disk = disk;
        this.finds = finds;
        this.zone = zone;
        this.summary = summary;
        Saved read = null;
        try {
            if (Files.exists(file)) read = GSON.fromJson(Files.readString(file), Saved.class);
        } catch (JsonParseException | java.nio.charset.CharacterCodingException e) {
            // Only numbers for fun, so it begins again.
        }
        saved = read == null ? new Saved() : read;
        if (saved.hour != null && (saved.hour < OFF || saved.hour > 23)) saved.hour = null;
        past = readPast();
    }

    /** What can't be read is put aside, and never keeps the rest from starting. */
    private List<Past> readPast() {
        if (Files.notExists(pastFile)) return List.of();
        try {
            Past[] read = GSON.fromJson(Files.readString(pastFile), Past[].class);
            if (read != null) return Arrays.stream(read).filter(p -> p != null && p.valid()).sorted(Comparator.comparingLong(p -> p.day.from)).toList();
        } catch (JsonParseException | IOException e) {
            disk.problem("The days before today couldn't be read", e);
        }
        try {
            Files.move(pastFile, pastFile.resolveSibling(pastFile.getFileName() + ".damaged-" + System.currentTimeMillis()));
        } catch (IOException e) {
            disk.problem("The file with the days before today couldn't be put aside", e);
        }
        return List.of();
    }

    /** Once a second while the account is in the world. */
    public synchronized void tick(PilotState s, long now) {
        turn(now);
        Day d = saved.day;
        d.seconds++;
        d.lowestHealth = Math.min(d.lowestHealth, s.health());
        // Whoever plays on it may put things away, and that isn't used up.
        if (last != null && !s.playerInControl() && !last.playerInControl()) {
            double far = Math.hypot(s.x() - last.x(), s.z() - last.z());
            if (far <= FASTEST && last.dimension().equals(s.dimension())) d.blocks += far;
            int wear = last.elytraDurability() - s.elytraDurability();
            if (s.elytraDurability() > 0 && wear > 0 && wear <= MOST_WEAR) d.wear += wear;
            if (s.goodElytras() == last.goodElytras() - 1) d.elytras++;
            int rockets = last.rockets() - s.rockets();
            if (rockets > 0 && rockets <= MOST_ROCKETS) d.rockets += rockets;
        }
        last = s;
        if (++unsaved >= SAVE_EVERY) save();
    }

    /** The account left the server. */
    public synchronized void left(long now) {
        turn(now);
        saved.day.left++;
        last = null;
        save();
    }

    /** Begins a new day when it is time, also after being off for long. */
    private void turn(long now) {
        if (saved.day != null && now < saved.until) return;
        Day done = saved.day;
        // Before the new day is saved, so a crash in between can't lose it.
        if (done != null && done.seconds > 0) keep(new Past(done, found(done, now)), now);
        saved.day = new Day();
        saved.day.from = now;
        saved.until = next(now);
        save();
        if (done != null && done.seconds > 0 && hour() != OFF) summary.accept(done);
    }

    private void keep(Past p, long now) {
        List<Past> all = new ArrayList<>(past);
        // After such a crash it is in there already.
        all.removeIf(o -> o.day.from == p.day.from || now - o.day.from > YEAR * 86_400_000L);
        all.add(p);
        past = List.copyOf(all);
        String text = GSON.toJson(past);
        disk.replace(pastFile, () -> text);
    }

    private int hour() { return saved.hour == null ? USUAL_HOUR : saved.hour; }

    private long next(long now) {
        ZonedDateTime at = Instant.ofEpochMilli(now).atZone(zone);
        ZonedDateTime next = at.toLocalDate().atTime(hour() == OFF ? USUAL_HOUR : hour(), 0).atZone(zone);
        return (next.isAfter(at) ? next : next.plusDays(1)).toInstant().toEpochMilli();
    }

    /** So far, or null before anything was flown. */
    public synchronized Day today() { return saved.day == null ? null : saved.day.copy(); }

    /** The days before today, newest first. Only those that something is known about. */
    public synchronized List<Past> before() { return past.reversed(); }

    /** @param hour of the day, or -1 for no summary */
    public synchronized Answer every(int hour, long now) {
        if (hour < OFF || hour > 23) return new Answer(false, "Give an hour from 0 to 23, or off.");
        saved.hour = hour;
        saved.until = next(now);
        if (saved.day == null) {
            saved.day = new Day();
            saved.day.from = now;
        }
        save();
        return new Answer(true, hour == OFF ? "No more daily summary." : String.format("A summary every day at %02d:00.", hour));
    }

    /** Stashes and bases since the day began. */
    public int found(Day d, long until) { return (int) finds.all().stream().filter(f -> f.time() >= d.from && f.time() < until && !f.title().toLowerCase().contains("trail")).count(); }

    /** How long the good elytras last if they go on wearing out like this, in seconds. Empty when that can't be told yet. */
    public static OptionalDouble lasts(Day d, PilotState s) {
        if (d == null || s == null || !s.online() || s.goodElytras() == 0 || d.seconds < ENOUGH_SECONDS || d.wear < ENOUGH_WEAR) return OptionalDouble.empty();
        double left = Math.max(0, s.elytraDurability() - USED_UP) + (s.goodElytras() - 1.0) * (ELYTRA - USED_UP);
        return OptionalDouble.of(left / d.wear * d.seconds);
    }

    public synchronized void save() {
        unsaved = 0;
        String text = GSON.toJson(saved);
        disk.replace(file, () -> text);
    }
}
