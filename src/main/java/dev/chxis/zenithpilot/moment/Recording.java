package dev.chxis.zenithpilot.moment;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.Moment.Kind;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * What is in a file: a few facts, and every tick of it. Packed with gzip, one line of JSON for the facts and one for each tick.
 * The height is the real one. X and z are counted from the corner of the chunk where the recording begins, and after each
 * jump to somewhere else from the corner of the chunk it got to, as the way from one to the other could tell where they are.
 */
public record Recording(Facts facts, List<Tick> ticks) {
    static final int VERSION = 1;
    /** Blocks within one tick that are a jump. */
    private static final double JUMP = 50;
    private static final int LONGEST_TEXT = 300;
    private static final Gson GSON = new Gson();

    /**
     * @param time    of the worst of it, in milliseconds since 1970. The ticks count theirs from the first one.
     * @param text    what that was, and doing what it was trying to do right before
     * @param skipped moments like these since the recording before, which weren't written
     * @param starts  the ticks from which on x and z are counted from another corner, the first one included
     * @param events  everything bad in it, in order
     */
    public record Facts(int version, long time, Kind kind, String text, String doing, int skipped, List<Integer> starts, List<Event> events) { }
    /** @param tick the last one before it */
    public record Event(int tick, Kind kind, String text, String doing) { }

    /**
     * Leaves out where it was and who was there.
     * @param players names of everyone who was near or is known by name, and of the account
     * @param bedrock the game's numbers for it. It looks different everywhere, and someone could find the place by it, so something
     *                else is written instead.
     */
    static Recording of(Tape.Stretch s, Set<String> players, Set<Integer> bedrock, int instead) {
        var starts = new ArrayList<Integer>();
        var ticks = new ArrayList<Tick>();
        Tick before = null;
        double x = 0, z = 0;
        long start = s.ticks().getFirst().time();
        for (Tick t : s.ticks()) {
            if (before == null || !before.world().equals(t.world()) || Math.hypot(t.x() - before.x(), t.z() - before.z()) > JUMP) {
                x = Math.floor(t.x() / 16) * 16;
                z = Math.floor(t.z() / 16) * 16;
                starts.add(ticks.size());
            }
            before = t;
            ticks.add(new Tick(t.time() - start, t.world(), round(t.x() - x), round(t.y()), round(t.z() - z), round(t.vx()), round(t.vy()), round(t.vz()), (float) round(t.yaw()), (float) round(t.pitch()),
                t.off() == null ? null : (float) round(t.off()), t.stands(), t.gliding(), t.plate(), t.lands(), t.waits(), t.rounds(), t.backs(), t.known(), t.health(), t.extra(), t.food(), t.hurts(), t.by(),
                t.durability(), t.wears(), t.rockets(), t.totems(), t.elytras(), t.leg(), text(t.doing(), players), Math.round(t.tps() * 10) / 10.0,
                t.monsters().stream().map(m -> new Tick.Near(m.kind(), tenth(m.blocks()), tenth(m.yaw()), tenth(m.up()), m.angry())).toList(), around(t.around(), (int) x, (int) z, bedrock, instead)));
        }
        var events = s.events().stream().map(e -> new Event(at(s.ticks(), e.time()), e.kind(), text(e.text(), players), text(e.doing(), players))).toList();
        var worst = s.events().stream().max(Comparator.comparing(Tape.Event::kind)).orElseThrow();
        return new Recording(new Facts(VERSION, worst.time(), worst.kind(), text(worst.text(), players), text(worst.doing(), players), s.skipped(), List.copyOf(starts), events), List.copyOf(ticks));
    }

    private static String text(String s, Set<String> players) {
        String plain = Plain.text(s, players);
        return plain.length() > LONGEST_TEXT ? plain.substring(0, LONGEST_TEXT) : plain;
    }

    private static double round(double v) { return Math.round(v * 10_000) / 10_000.0; }
    private static double tenth(double v) { return Math.round(v * 10) / 10.0; }

    private static int at(List<Tick> ticks, long time) {
        int i = ticks.size() - 1;
        while (i > 0 && ticks.get(i).time() > time) i--;
        return i;
    }

    private static Tick.Cube around(Tick.Cube c, int x, int z, Set<Integer> bedrock, int instead) {
        if (c == null) return null;
        short[] states = c.states().clone();
        for (int i = 0; i < states.length; i++) if (bedrock.contains((int) states[i])) states[i] = (short) instead;
        return new Tick.Cube(c.x() - x, c.y(), c.z() - z, states);
    }

    Moment moment(String file) { return new Moment(facts.time(), facts.kind(), facts.text(), facts.doing(), file); }

    void write(Path file) throws IOException {
        try (var out = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(file)), StandardCharsets.UTF_8))) {
            out.write(GSON.toJson(facts));
            for (Tick t : ticks) {
                out.write('\n');
                out.write(GSON.toJson(t));
            }
        }
    }

    public static Recording read(Path file) throws IOException {
        try (var in = open(file)) {
            var facts = facts(in, file);
            var ticks = new ArrayList<Tick>();
            for (String line; (line = in.readLine()) != null; ) ticks.add(GSON.fromJson(line, Tick.class));
            return new Recording(facts, List.copyOf(ticks));
        } catch (JsonParseException e) {
            throw new IOException(file.getFileName() + " can't be read", e);
        }
    }

    /** Only what it is about, without the ticks. */
    static Moment moment(Path file) throws IOException {
        try (var in = open(file)) {
            return new Recording(facts(in, file), List.of()).moment(file.getFileName().toString());
        } catch (JsonParseException e) {
            throw new IOException(file.getFileName() + " can't be read", e);
        }
    }

    private static BufferedReader open(Path file) throws IOException { return new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8)); }

    private static Facts facts(BufferedReader in, Path file) throws IOException {
        var facts = GSON.fromJson(in.readLine(), Facts.class);
        if (facts == null || facts.version() != VERSION || facts.kind() == null || facts.text() == null || facts.doing() == null) throw new IOException(file.getFileName() + " isn't a recording of version " + VERSION);
        return facts;
    }
}
