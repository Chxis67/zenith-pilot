package dev.chxis.zenithpilot.world;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which chunks have a nether portal, as they are on disk: a line for each, such as "n -12 40 1790000000" for the nether,
 * with the chunk and the second it was first seen. A fifth number is when it was gone. Of two lines about a chunk the
 * later one counts, so the bot only ever adds to the file. Lines that make no sense are left out.
 */
final class PortalFile {
    static final String NAME = "portals.txt";
    static final List<String> DIMENSIONS = List.of("overworld", "the_nether", "the_end");
    private static final List<String> LETTERS = List.of("o", "n", "e");
    /** The edge of the world, in chunks. */
    private static final int FURTHEST = 30_000_000 >> 4;

    /** In seconds. Gone is 0 while it stands. */
    record Seen(long first, long gone) {
        boolean stands() { return gone == 0; }

        /** What two that looked at the same chunk know together. */
        Seen and(Seen other) {
            if (stands() && other.stands()) return first <= other.first ? this : other;
            if (!stands() && !other.stands()) return gone >= other.gone ? this : other;
            Seen there = stands() ? this : other, away = stands() ? other : this;
            return there.first > away.gone ? there : away;
        }
    }

    /** By dimension and {@link #at}. */
    final Map<String, Map<Long, Seen>> all = new TreeMap<>();
    /** Lines that made no sense, and lines that a later one replaced. */
    int damaged, replaced;

    PortalFile() { for (String d : DIMENSIONS) all.put(d, new ConcurrentHashMap<>()); }

    /** Empty when there is no such file. */
    static PortalFile read(Path file) throws IOException {
        PortalFile read = new PortalFile();
        String text;
        try {
            text = Files.readString(file, StandardCharsets.ISO_8859_1); // in which nothing is unreadable
        } catch (NoSuchFileException e) {
            return read;
        }
        int from = 0;
        for (int end; (end = text.indexOf('\n', from)) >= 0; from = end + 1) read.take(text.substring(from, end).strip());
        // Cut short by a crash. Its last number may be half a number.
        if (from < text.length()) read.damaged++;
        return read;
    }

    private void take(String line) {
        if (line.isEmpty()) return;
        String[] parts = line.split(" ");
        int dimension = LETTERS.indexOf(parts[0]);
        try {
            if (dimension < 0 || parts.length < 4 || parts.length > 5) throw new NumberFormatException();
            int x = Integer.parseInt(parts[1]), z = Integer.parseInt(parts[2]);
            long first = Long.parseLong(parts[3]), gone = parts.length == 5 ? Long.parseLong(parts[4]) : 0;
            if (!isInWorld(x, z) || first < 0 || gone < 0) throw new NumberFormatException();
            if (all.get(DIMENSIONS.get(dimension)).put(at(x, z), new Seen(first, gone)) != null) replaced++;
        } catch (NumberFormatException e) {
            damaged++;
        }
    }

    static boolean isInWorld(int x, int z) { return Math.abs((long) x) <= FURTHEST && Math.abs((long) z) <= FURTHEST; }

    static String line(String dimension, long at, Seen seen) {
        return LETTERS.get(DIMENSIONS.indexOf(dimension)) + " " + x(at) + " " + z(at) + " " + seen.first + (seen.stands() ? "" : " " + seen.gone) + "\n";
    }

    String text() {
        StringBuilder text = new StringBuilder();
        all.forEach((dimension, chunks) -> new TreeMap<>(chunks).forEach((at, seen) -> text.append(line(dimension, at, seen))));
        return text.toString();
    }

    /** Nothing that is here gets lost, except what the other knows to be gone. */
    void add(PortalFile other) { other.all.forEach((dimension, chunks) -> chunks.forEach((at, seen) -> all.get(dimension).merge(at, seen, Seen::and))); }

    long standing(String dimension) { return all.get(dimension).values().stream().filter(Seen::stands).count(); }

    static long at(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }
    static int x(long at) { return (int) (at >> 32); }
    static int z(long at) { return (int) at; }
}
