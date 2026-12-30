package dev.chxis.zenithpilot.xaero;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The chunks that were seen, for the owner's own Xaero map. They are only ever added at the end, a region at a time, so a
 * place in the files is also a point in time: what is new since then is simply what comes after it. The files are named by
 * where they begin.
 *
 * <p>After a crash the last piece can be half written. A new file is then begun, and readers skip to it.
 */
public final class SurfaceLog implements Closeable {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final int SECONDS = 20, FILE = 16 << 20;
    /** Space that is always left on the disk for others. */
    private static final long SPARE = 1L << 30;
    /** Chunks that are written at once, and that are kept while the disk is full or broken. */
    private static final int ENOUGH = 1500, MOST_WAITING = 3000;
    private static final int REMEMBERED = 1 << 16;

    private record Region(String dimension, int x, int z) { }

    /** What to send: this many bytes of a file, and where to go on after it. */
    public record Part(Path file, long from, long length, String next) { }

    private final Path folder;
    private final long mostBytes;
    private final XaeroBlocks blocks;
    private final String id;
    /** Where each file begins, and how much of it is written. */
    private final ConcurrentSkipListMap<Long, Long> files = new ConcurrentSkipListMap<>();
    private Map<Region, Map<Integer, Pack.Chunk>> waiting = new LinkedHashMap<>();
    private int count;
    /** What the latest chunks were like, so one that is sent again and again is only kept once. Newer ones push out older ones. */
    private final long[] seen = new long[REMEMBERED];
    private final Object writing = new Object();
    private FileChannel out;
    private long begin;
    /** Up to here the owner has it. */
    private volatile long fetched;
    private boolean complained;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ZenithPilot xaero");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    public SurfaceLog(Path folder, int mostMegabytes, XaeroBlocks blocks) throws IOException {
        this.folder = folder;
        this.blocks = blocks;
        mostBytes = (long) mostMegabytes << 20;
        Files.createDirectories(folder);
        try (var all = Files.list(folder)) {
            for (Path f : all.toList()) if (f.getFileName().toString().matches("\\d{15}\\.log")) {
                files.put(Long.parseLong(f.getFileName().toString().substring(0, 15)), Files.size(f));
            }
        }
        // If the files are ever deleted, an old place in them must not fit the new ones.
        Path name = folder.resolve("id.txt");
        String old = Files.exists(name) ? Files.readString(name).trim() : "";
        if (files.isEmpty() || !old.matches("[0-9a-f]{16}")) {
            old = String.format("%016x", new SecureRandom().nextLong());
            Files.writeString(name, old);
        }
        id = old;
    }

    public void start() { thread.scheduleWithFixedDelay(this::safeFlush, SECONDS, SECONDS, TimeUnit.SECONDS); }

    @Override public void close() {
        thread.shutdown();
        try {
            thread.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        safeFlush();
    }

    /** From any thread. Never waits for the disk. @param surface null when only the age is new */
    public void add(String dimension, int x, int z, Surface surface, Age age, long time) {
        long at = (((long) x << 32 | z & 0xffffffffL) + dimension.hashCode()) * 0x9e3779b97f4a7c15L;
        long hash = ((surface == null ? 1 : surface.hash()) * 31 + age.ordinal()) * 31 + at;
        int place = (int) (at >>> 48);
        synchronized (this) {
            if (seen[place] == hash) return;
            seen[place] = hash;
            put(new Region(dimension, x >> 5, z >> 5), new Pack.Chunk(x, z, surface, age, time));
            if (count == ENOUGH && !thread.isShutdown()) thread.execute(this::safeFlush);
        }
    }

    private void put(Region region, Pack.Chunk chunk) {
        var in = waiting.computeIfAbsent(region, r -> new LinkedHashMap<>());
        Pack.Chunk old = in.get(chunk.place());
        if (old != null && chunk.surface() == null) chunk = new Pack.Chunk(chunk.x(), chunk.z(), old.surface(), chunk.age(), chunk.time());
        in.put(chunk.place(), chunk);
        if (old == null) count++;
    }

    private void safeFlush() {
        try {
            flush();
        } catch (RuntimeException e) {
            LOG.error("Keeping chunks for the Xaero map had a problem", e);
        }
    }

    void flush() {
        synchronized (writing) {
            Map<Region, Map<Integer, Pack.Chunk>> now;
            synchronized (this) {
                now = waiting;
                waiting = new LinkedHashMap<>();
                count = 0;
            }
            if (now.isEmpty()) return;
            try {
                makeRoom();
                for (var all = now.entrySet().iterator(); all.hasNext(); ) {
                    var one = all.next();
                    Region r = one.getKey();
                    write(Pack.write(r.dimension(), r.x(), r.z(), List.copyOf(one.getValue().values()), blocks));
                    all.remove();
                }
                out.force(false);
                files.put(begin, out.position());
                complained = false;
            } catch (IOException e) {
                if (!complained) LOG.warn("Can't keep chunks for the Xaero map, trying again: {}", e.toString());
                complained = true;
                stopFile();
                putBack(now);
            }
        }
    }

    private void write(ByteBuffer bytes) throws IOException {
        if (out == null || out.position() > FILE) {
            stopFile();
            var last = files.lastEntry();
            begin = last == null ? 0 : last.getKey() + last.getValue();
            out = FileChannel.open(file(begin), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        }
        while (bytes.hasRemaining()) out.write(bytes);
    }

    /** What was written of it counts, even a last piece that is only half there. */
    private void stopFile() {
        if (out == null) return;
        try (FileChannel old = out) {
            files.put(begin, old.position());
            old.force(false);
        } catch (IOException e) {
            LOG.warn("Can't finish a file for the Xaero map: {}", e.toString());
        }
        out = null;
    }

    private synchronized void putBack(Map<Region, Map<Integer, Pack.Chunk>> old) {
        var newer = waiting;
        waiting = old;
        count = old.values().stream().mapToInt(Map::size).sum();
        newer.forEach((region, chunks) -> chunks.values().forEach(c -> put(region, c)));
        if (count <= MOST_WAITING) return;
        for (var all = waiting.values().iterator(); count > MOST_WAITING / 2 && all.hasNext(); ) {
            count -= all.next().size();
            all.remove();
        }
        // So they are kept if they are sent again.
        Arrays.fill(seen, 0);
    }

    /** Lets go of what the owner already has, but only when the space is needed. */
    private void makeRoom() throws IOException {
        long size = files.values().stream().mapToLong(Long::longValue).sum();
        while (size > mostBytes || Files.getFileStore(folder).getUsableSpace() < SPARE) {
            var first = files.firstEntry();
            if (first == null || files.size() < 2 || first.getKey() + first.getValue() > fetched) throw new IOException("there is no room left");
            Files.deleteIfExists(file(first.getKey()));
            files.remove(first.getKey());
            size -= first.getValue();
        }
    }

    private Path file(long begin) { return folder.resolve(String.format("%015d.log", begin)); }

    // For the owner's computer

    /**
     * What came after a point.
     *
     * @param point the next of the part before, or empty for everything
     * @param most  bytes, unless a single piece is longer
     */
    public Part since(String point, int most) throws IOException {
        long at = point.matches("[0-9a-f]{16}-\\d{1,18}") && point.startsWith(id) ? Long.parseLong(point.substring(17)) : 0;
        var last = files.lastEntry();
        if (last == null || at > last.getKey() + last.getValue()) at = 0;
        fetched = Math.max(fetched, at);
        while (true) {
            var in = files.floorEntry(at);
            if (in == null || at >= in.getKey() + in.getValue()) in = files.higherEntry(at);
            if (in == null) return new Part(null, 0, 0, id + "-" + at);
            long begin = in.getKey(), from = Math.max(0, at - begin), length = whole(file(begin), from, in.getValue(), most);
            if (length > 0) return new Part(file(begin), from, length, id + "-" + (begin + from + length));
            at = begin + in.getValue();
        }
    }

    /** How many bytes there are of pieces that are all there. */
    private static long whole(Path file, long from, long end, int most) throws IOException {
        ByteBuffer head = ByteBuffer.allocate(Pack.HEADER);
        long at = from;
        try (FileChannel in = FileChannel.open(file)) {
            while (at + Pack.HEADER <= end) {
                in.read(head.clear(), at);
                int length = head.getInt(4);
                if (head.position() < Pack.HEADER || head.getInt(0) != Pack.MAGIC || length < 0 || at + Pack.HEADER + length > end) break;
                if (at > from && at + Pack.HEADER + length - from > most) break;
                at += Pack.HEADER + length;
            }
        }
        return at - from;
    }

    public long megabytes() { return files.values().stream().mapToLong(Long::longValue).sum() >> 20; }
}
