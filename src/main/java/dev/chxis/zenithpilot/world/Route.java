package dev.chxis.zenithpilot.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Where the account flew in one dimension. Straight stretches are kept as their two ends, so months take little room. */
final class Route {
    /** Blocks the kept line may be off, and between two looks when it was flown in one go. */
    private static final double OFF = 6, JUMP = 400;
    private static final long PAUSE = 60_000;
    private static final int MOST_WAITING = 256, RECORD = 12;

    private final Path file;
    private int[] xs = new int[1024], zs = new int[1024];
    /** Whether the line starts anew at this point. */
    private boolean[] starts = new boolean[1024];
    private int count, written;
    private int[] seconds = new int[1024];
    /** Points since the last kept one. */
    private final List<int[]> waiting = new ArrayList<>();
    private long last;

    Route(Path file) throws IOException {
        this.file = file;
        if (!Files.exists(file)) return;
        ByteBuffer in = ByteBuffer.wrap(Files.readAllBytes(file));
        while (in.remaining() >= RECORD) {
            int x = in.getInt(), z = in.getInt(), time = in.getInt();
            keep(x, z, time & Integer.MAX_VALUE, time < 0);
        }
        written = count;
        // Half a record from a crash would shift all that comes after it.
        if (in.hasRemaining()) try (var out = Files.newByteChannel(file, StandardOpenOption.WRITE)) {
            out.truncate((long) count * RECORD);
        }
    }

    synchronized void at(double px, double pz, long time) {
        int[] now = {(int) Math.floor(px), (int) Math.floor(pz), (int) (time / 1000)};
        int[] before = waiting.isEmpty() ? null : waiting.getLast();
        boolean anew = before == null || time - last > PAUSE || Math.hypot(now[0] - before[0], now[1] - before[1]) > JUMP;
        last = time;
        if (anew) {
            finish();
            keep(now[0], now[1], now[2], true);
            waiting.add(now);
            return;
        }
        if (now[0] == before[0] && now[1] == before[1]) return;
        if (waiting.size() >= MOST_WAITING || !isStraight(now)) {
            keep(before[0], before[1], before[2], false);
            waiting.clear();
            waiting.add(before);
        }
        waiting.add(now);
    }

    private boolean isStraight(int[] end) {
        int[] start = waiting.getFirst();
        for (int[] p : waiting) if (Raster.distance(p[0], p[1], start[0], start[1], end[0], end[1]) > OFF) return false;
        return true;
    }

    private void finish() {
        if (waiting.size() > 1) keep(waiting.getLast()[0], waiting.getLast()[1], waiting.getLast()[2], false);
        waiting.clear();
    }

    private void keep(int x, int z, int time, boolean start) {
        if (count == xs.length) {
            int more = count * 2;
            xs = Arrays.copyOf(xs, more);
            zs = Arrays.copyOf(zs, more);
            seconds = Arrays.copyOf(seconds, more);
            starts = Arrays.copyOf(starts, more);
        }
        xs[count] = x;
        zs[count] = z;
        seconds[count] = time;
        starts[count++] = start;
    }

    void save(boolean all) throws IOException {
        ByteBuffer out;
        int upTo;
        synchronized (this) {
            if (all) finish();
            upTo = count;
            if (upTo == written) return;
            out = ByteBuffer.allocate((upTo - written) * RECORD);
            for (int i = written; i < upTo; i++) out.putInt(xs[i]).putInt(zs[i]).putInt(starts[i] ? seconds[i] | Integer.MIN_VALUE : seconds[i]);
        }
        Files.createDirectories(file.getParent());
        try (var to = Files.newByteChannel(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            to.position((long) written * RECORD);
            out.flip();
            while (out.hasRemaining()) to.write(out);
        }
        written = upTo;
    }

    /**
     * The lines that touch a box, as x, z pairs.
     * @param step points closer together than this are left out
     * @param most points in all; when there are more, the step gets bigger
     */
    synchronized List<int[]> near(double west, double north, double east, double south, double step, int most) {
        while (true) {
            var lines = lines(west, north, east, south, step, most);
            if (lines != null) return lines;
            step = Math.max(step * 2, 16);
        }
    }

    private List<int[]> lines(double west, double north, double east, double south, double step, int most) {
        var lines = new ArrayList<int[]>();
        int[] line = new int[256];
        int used = 0, total = 0, end = count + waiting.size();
        for (int i = 1; i < end; i++) {
            int ax = x(i - 1), az = z(i - 1), bx = x(i), bz = z(i);
            boolean joined = i >= count || !starts[i];
            boolean here = joined && Math.max(ax, bx) >= west && Math.min(ax, bx) <= east && Math.max(az, bz) >= north && Math.min(az, bz) <= south;
            if (here) {
                if (used == 0) {
                    line[used++] = ax;
                    line[used++] = az;
                }
                boolean ends = i + 1 == end || i + 1 < count && starts[i + 1];
                if (ends || Math.hypot(bx - line[used - 2], bz - line[used - 1]) >= step) {
                    if (used + 2 > line.length) line = Arrays.copyOf(line, used * 2);
                    line[used++] = bx;
                    line[used++] = bz;
                }
            }
            if ((!here || i + 1 == end) && used > 0) {
                if (used > 2) lines.add(Arrays.copyOf(line, used));
                total += used / 2;
                used = 0;
                if (total > most && step < 1 << 20) return null;
            }
        }
        return lines;
    }

    private int x(int i) { return i < count ? xs[i] : waiting.get(i - count)[0]; }
    private int z(int i) { return i < count ? zs[i] : waiting.get(i - count)[1]; }

    synchronized int size() { return count; }
}
