package dev.chxis.zenithpilot.fly;

import com.zenith.util.math.MutableVec3d;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.zenith.Globals.EXECUTOR;
import static com.zenith.Globals.MODULE_LOG;

/**
 * Remembers the last seconds, and writes them down shortly after the server moved us back. All positions are counted from
 * the corner of the chunk where the file begins, so it doesn't tell where the account is.
 */
final class Recorder {
    private static final long KEEP_MS = 15_000, AFTER_MS = 3000;
    private static final int FILES = 200;
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("MM-dd HH.mm.ss");

    private enum Kind { TICK, CHUNK, PUSH, BACK, OVER }
    private record Entry(long time, Kind kind, double x, double y, double z, String more) { }

    private final Path folder;
    private final ArrayDeque<Entry> entries = new ArrayDeque<>();
    private int pings, pongs, files;
    private long writeAt;

    Recorder(Path folder) { this.folder = folder; }

    synchronized void ping() { pings++; }
    synchronized void pong() { pongs++; }
    synchronized void chunk(int x, int z) { add(Kind.CHUNK, x, 0, z, ""); }
    /** The server says that we don't glide. */
    synchronized void glideEnded() { add(Kind.OVER, 0, 0, 0, ""); }
    synchronized void push(double x, double y, double z) { add(Kind.PUSH, x, y, z, ""); }

    synchronized void movedBack(double x, double y, double z, boolean antiCheat) {
        add(Kind.BACK, x, y, z, antiCheat ? "by the anti-cheat" : "by the server");
        if (writeAt == 0) writeAt = System.currentTimeMillis() + AFTER_MS;
    }

    /** @param ahead blocks to the first chunk that doesn't count as loaded */
    synchronized void tick(double x, double y, double z, MutableVec3d v, float yaw, float pitch, boolean plate, int rounds, int waiting, int ahead) {
        add(Kind.TICK, x, y, z, String.format(Locale.ROOT, "speed %.3f %.3f %.3f yaw %.2f pitch %.2f ahead %d pings %d pongs %d rounds %d%s%s",
            v.getX(), v.getY(), v.getZ(), yaw, pitch, ahead, pings, pongs, rounds, plate ? " chestplate" : "", waiting > 0 ? " waiting " + waiting : ""));
        pings = pongs = 0;
        if (writeAt == 0 || System.currentTimeMillis() < writeAt) return;
        writeAt = 0;
        if (files++ >= FILES) return;
        var lines = lines();
        EXECUTOR.execute(() -> write(lines));
    }

    private void add(Kind kind, double x, double y, double z, String more) {
        long now = System.currentTimeMillis();
        entries.add(new Entry(now, kind, x, y, z, more));
        while (now - entries.peek().time > KEEP_MS) entries.poll();
    }

    synchronized List<String> lines() {
        List<String> lines = new ArrayList<>();
        var first = entries.stream().filter(e -> e.kind == Kind.TICK).findFirst().orElseThrow();
        double x = Math.floor(first.x / 16) * 16, z = Math.floor(first.z / 16) * 16;
        long start = entries.peek().time;
        for (var e : entries) {
            String at = switch (e.kind) {
                case CHUNK -> String.format(Locale.ROOT, "%.0f %.0f", e.x - x / 16, e.z - z / 16);
                case OVER -> "";
                case PUSH -> String.format(Locale.ROOT, "%.3f %.3f %.3f", e.x, e.y, e.z);
                default -> String.format(Locale.ROOT, "%.3f %.3f %.3f", e.x - x, e.y, e.z - z);
            };
            lines.add((e.time - start) + " " + e.kind + " " + at + " " + e.more);
        }
        return lines;
    }

    private void write(List<String> lines) {
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve(LocalDateTime.now().format(NAME) + ".txt"), lines);
        } catch (IOException e) {
            MODULE_LOG.warn("A move back couldn't be written down", e);
        }
    }
}
