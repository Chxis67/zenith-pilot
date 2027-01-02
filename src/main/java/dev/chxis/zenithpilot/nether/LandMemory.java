package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.world.SafeFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * The nether as the bot saw it, also on earlier trips: for each chunk the cells {@link RouteSearch} looks at, and when that was. All of it
 * is on disk, in squares of 32 by 32 chunks, and those around the bot and along its way are in memory too. Only its own thread reads and
 * writes files. The land may have changed since, so nothing but the search for ways may ask for it.
 */
public final class LandMemory {
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    /** Chunks along each side of a square, and ints for each chunk: free, hot and drips as in {@link Land.Chunk}, 16 each. */
    static final int SIDE = 32, CELLS = 48;
    /** The version is the last byte. */
    private static final int MAGIC = 0x5a4e4c01;
    private static final String END = ".land";
    /** Where the times start: 2024. They count minutes from there, and 0 is never. */
    private static final long START = 1_704_067_200_000L;
    private static final int MINUTE = 60_000, DAY = 24 * 60;
    /** Seconds from one time of writing to the next. That much is lost in a crash. */
    private static final int SAVE_EVERY = 60;
    /** Blocks along the way that are in memory, and to each side of it. */
    private static final int AHEAD = 1024, ASIDE = 384, STEP = 128;
    /**
     * So far from the bot a square stays when it was needed once. Without that the search forgot that one side leads nowhere as soon as the
     * bot went to the other side, and the same there, so it flew back and forth between two places for ever.
     */
    private static final int KEPT = 2048;
    /** Space that is always left on the disk for others, and the most squares kept in memory when they can't be written. */
    private static final long SPARE = 1L << 30;
    private static final int STUCK_MOST = 64;

    private static final class Square {
        final int x, z;
        /** Null as long as there is nothing in it. */
        volatile int[] cells;
        final int[] times = new int[SIDE * SIDE];
        boolean changed;

        Square(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private record Way(double x, double z, double goalX, double goalZ) { }

    private final Path folder;
    private final long mostBytes;
    private final IntSupplier days;
    private final LongSupplier clock;
    private final Map<Long, Square> squares = new ConcurrentHashMap<>();
    /** Which chunks are on disk or in memory, a bit for each, by z and then x. For the website. */
    private final Map<Long, int[]> has = new ConcurrentHashMap<>();
    /** Chunks that came or changed and aren't in the squares yet. */
    private final Set<Land.Chunk> news = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "zenith-pilot-nether-land");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private volatile Way way;
    private long size;
    private int seconds;
    private boolean full;

    /**
     * @param megabytes the most it uses on disk. 0 writes nothing.
     * @param days      how old land may be to be used for choosing a way. 0 uses none.
     */
    public LandMemory(Path folder, int megabytes, IntSupplier days) { this(folder, (long) megabytes << 20, days, System::currentTimeMillis); }

    LandMemory(Path folder, long mostBytes, IntSupplier days, LongSupplier clock) {
        this.folder = folder;
        this.mostBytes = mostBytes;
        this.days = days;
        this.clock = clock;
    }

    public void start() {
        thread.execute(this::look);
        thread.scheduleWithFixedDelay(() -> {
            try {
                if (++seconds % SAVE_EVERY == 0) save();
                load();
            } catch (RuntimeException e) {
                LOG.warn("Something is wrong with the remembered nether land", e);
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    /** Writes what isn't on disk yet, when Java stops. */
    public void close() {
        thread.shutdown();
        try {
            thread.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        save();
    }

    // ---- for the flight and the search, which never wait ----

    boolean used() { return days.getAsInt() > 0; }

    /** It came, or something in it changed. */
    void saw(Land.Chunk c) { if (mostBytes > 0) news.add(c); }

    void heads(double x, double z, double goalX, double goalZ) { way = new Way(x, z, goalX, goalZ); }

    /** A copy of {@link #CELLS} ints, or null when nobody has seen that chunk, when that is too long ago, or when it isn't in memory. */
    int[] cells(int x, int z) {
        int most = days.getAsInt();
        Square s = most <= 0 ? null : squares.get(key(x >> 5, z >> 5));
        int[] cells = s == null ? null : s.cells;
        int i = (z & 31) * SIDE + (x & 31);
        if (cells == null || s.times[i] == 0 || now() - s.times[i] > most * (long) DAY) return null;
        int[] one = new int[CELLS];
        System.arraycopy(cells, i * CELLS, one, 0, CELLS);
        return one;
    }

    private int now() { return (int) Math.max(1, (clock.getAsLong() - START) / MINUTE); }
    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    // ---- for its own thread ----

    /** Has the squares around the bot and along its way in memory, and lets go of the others. */
    synchronized void load() {
        Way w = used() ? way : null;
        Set<Long> wanted = new HashSet<>();
        if (w != null) {
            double far = Math.hypot(w.goalX - w.x, w.goalZ - w.z), along = Math.min(far, AHEAD);
            for (double at = 0; at <= along; at += STEP) {
                double x = w.x + (w.goalX - w.x) * at / Math.max(1, far), z = w.z + (w.goalZ - w.z) * at / Math.max(1, far);
                for (int a = square(x - ASIDE); a <= square(x + ASIDE); a++) for (int b = square(z - ASIDE); b <= square(z + ASIDE); b++) wanted.add(key(a, b));
            }
        }
        for (long k : wanted) square((int) (k >> 32), (int) k);
        squares.values().removeIf(s -> !s.changed && !wanted.contains(key(s.x, s.z)) && (w == null || Math.hypot((s.x + 0.5) * SIDE * 16 - w.x, (s.z + 0.5) * SIDE * 16 - w.z) > KEPT));
    }

    private static int square(double at) { return Math.floorDiv((int) Math.floor(at), SIDE * 16); }

    private Square square(int x, int z) {
        Square s = squares.get(key(x, z));
        if (s != null) return s;
        Path file = file(x, z);
        try {
            s = read(x, z, Files.readAllBytes(file));
        } catch (NoSuchFileException e) {
            s = new Square(x, z);
        } catch (IOException e) {
            LOG.warn("Can't read the nether land in {}, so it is put aside: {}", file.getFileName(), e.toString());
            s = new Square(x, z);
            has.remove(key(x, z));
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException again) {
                LOG.warn("Can't move it either: {}", again.toString());
            }
        }
        squares.put(key(x, z), s);
        return s;
    }

    private Path file(int x, int z) { return folder.resolve(x + "_" + z + END); }

    /** Takes over what came, and writes it. */
    synchronized void save() {
        int now = now();
        try {
            boolean room = !Files.isDirectory(folder) || Files.getFileStore(folder).getUsableSpace() > SPARE;
            if (!room && !full) LOG.warn("The disk is nearly full, so no more nether land is written");
            full = !room;
            if (full) {
                news.clear();
                return;
            }
            for (var all = news.iterator(); all.hasNext(); ) {
                Land.Chunk c = all.next();
                // Taken off first, so that it is put on again when it changes from here on.
                all.remove();
                put(c, now);
            }
            for (Square s : squares.values()) if (s.changed) {
                write(s);
                s.changed = false;
            }
            if (size > mostBytes) dropOldest();
        } catch (IOException e) {
            LOG.warn("Can't write the nether land, trying again later: {}", e.toString());
            if (squares.size() > STUCK_MOST) squares.clear();
        }
    }

    private void put(Land.Chunk c, int now) {
        Square s = square(c.x >> 5, c.z >> 5);
        int i = (c.z & 31) * SIDE + (c.x & 31), at = i * CELLS;
        if (s.cells == null) s.cells = new int[SIDE * SIDE * CELLS];
        System.arraycopy(c.free, 0, s.cells, at, 16);
        System.arraycopy(c.hot, 0, s.cells, at + 16, 16);
        System.arraycopy(c.drips, 0, s.cells, at + 32, 16);
        s.times[i] = now;
        s.changed = true;
        has.computeIfAbsent(key(s.x, s.z), k -> new int[SIDE])[c.z & 31] |= 1 << c.x;
    }

    private void write(Square s) throws IOException {
        byte[] bytes = bytes(s);
        Path file = file(s.x, s.z);
        long before = Files.exists(file) ? Files.size(file) : 0;
        SafeFile.write(file, bytes);
        size += bytes.length - before;
    }

    /** What was there before this began. */
    synchronized void look() {
        for (Path file : files()) {
            try (var in = new DataInputStream(Files.newInputStream(file))) {
                size += Files.size(file);
                String name = file.getFileName().toString();
                if (!name.endsWith(END) || in.readInt() != MAGIC) continue;
                String[] at = name.substring(0, name.length() - END.length()).split("_");
                int[] rows = new int[SIDE];
                in.readInt();
                for (int i = 0; i < SIDE; i++) rows[i] = in.readInt();
                has.putIfAbsent(key(Integer.parseInt(at[0]), Integer.parseInt(at[1])), rows);
            } catch (IOException | RuntimeException e) {
                // It is put aside when it is needed.
            }
        }
    }

    private List<Path> files() {
        List<Path> all = new ArrayList<>();
        if (!Files.isDirectory(folder)) return all;
        try (DirectoryStream<Path> in = Files.newDirectoryStream(folder)) {
            in.forEach(all::add);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Can't look through the remembered nether land: {}", e.toString());
        }
        return all;
    }

    /** Those that weren't written for the longest time go first, until a tenth is free again. */
    private void dropOldest() throws IOException {
        record Old(Path file, long time, long size) { }
        List<Old> all = new ArrayList<>();
        size = 0;
        for (Path file : files()) {
            all.add(new Old(file, Files.getLastModifiedTime(file).toMillis(), Files.size(file)));
            size += all.getLast().size;
        }
        all.sort(Comparator.comparingLong(Old::time));
        for (Old old : all) {
            if (size <= mostBytes / 10 * 9) return;
            Files.deleteIfExists(old.file);
            size -= old.size;
            has.keySet().removeIf(k -> file((int) (k >> 32), (int) (long) k).equals(old.file));
        }
    }

    // ---- the files: the version, a sum, which chunks there are, and packed the times and the cells ----

    private static byte[] bytes(Square s) throws IOException {
        byte[] plain = new byte[(1 + CELLS) * 4 * SIDE * SIDE];
        turn(s, plain, true);
        var bytes = new ByteArrayOutputStream(1 << 16);
        var out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeInt(sum(plain));
        for (int z = 0; z < SIDE; z++) {
            int row = 0;
            for (int x = 0; x < SIDE; x++) if (s.times[z * SIDE + x] != 0) row |= 1 << x;
            out.writeInt(row);
        }
        var deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try (var packed = new DeflaterOutputStream(bytes, deflater)) {
            packed.write(plain);
        } finally {
            deflater.end();
        }
        return bytes.toByteArray();
    }

    private static Square read(int x, int z, byte[] bytes) throws IOException {
        var in = new DataInputStream(new ByteArrayInputStream(bytes));
        int magic = in.readInt(), sum = in.readInt();
        if (magic != MAGIC) throw new IOException((magic ^ MAGIC) >>> 8 == 0 ? "From another version" : "Not nether land");
        in.skipBytes(SIDE * 4);
        byte[] plain = new byte[(1 + CELLS) * 4 * SIDE * SIDE];
        try (var unpacked = new DataInputStream(new InflaterInputStream(in))) {
            unpacked.readFully(plain);
        }
        if (sum(plain) != sum) throw new IOException("Damaged");
        Square s = new Square(x, z);
        s.cells = new int[SIDE * SIDE * CELLS];
        turn(s, plain, false);
        return s;
    }

    private static int sum(byte[] bytes) {
        CRC32 sum = new CRC32();
        sum.update(bytes);
        return (int) sum.getValue();
    }

    /** What is beside each other in the land is beside each other in the file too, a byte of height at a time. That packs much better. */
    private static void turn(Square s, byte[] plain, boolean write) {
        int n = 0;
        for (int b = 0; b < 4; b++) for (int i = 0; i < s.times.length; i++) n = turn(s.times, i, b * 8, plain, n, write);
        for (int kind = 0; kind < CELLS; kind += 16) for (int b = 0; b < 4; b++) for (int z = 0; z < SIDE * 4; z++) for (int x = 0; x < SIDE * 4; x++)
            n = turn(s.cells, ((z >> 2) * SIDE + (x >> 2)) * CELLS + kind + (z & 3) * 4 + (x & 3), b * 8, plain, n, write);
    }

    private static int turn(int[] all, int i, int shift, byte[] plain, int n, boolean write) {
        if (write) plain[n] = (byte) (all[i] >> shift);
        else all[i] |= (plain[n] & 255) << shift;
        return n + 1;
    }

    // ---- for the website ----

    /**
     * The chunks it remembers in a box of blocks, in rows along x: the first chunk, its z, and how many. From far away squares of
     * several chunks count as one, which get bigger until there aren't too many rows.
     *
     * @param apart how many blocks a square should have at least
     */
    public Rows rows(double west, double north, double east, double south, double apart, int most) {
        int shift = 0;
        while (shift < 5 && 16L << shift < apart) shift++;
        for (; ; shift++) {
            // Whole squares are as few as it gets.
            int[] rows = rows(west, north, east, south, shift, shift == 5 ? Integer.MAX_VALUE / 3 : most);
            if (rows != null) return new Rows(1 << shift, rows);
        }
    }

    /** @param rows x and z of the first square and how many there are beside each other, one after the other, in squares of so many chunks */
    public record Rows(int chunks, int[] rows) { }

    private int[] rows(double west, double north, double east, double south, int shift, int most) {
        int[] rows = new int[64];
        int n = 0, side = SIDE >> shift;
        for (var e : has.entrySet()) {
            int sx = (int) (e.getKey() >> 32), sz = (int) (long) e.getKey(), blocks = SIDE * 16;
            if ((sx + 1.0) * blocks <= west || (double) sx * blocks >= east || (sz + 1.0) * blocks <= north || (double) sz * blocks >= south) continue;
            for (int z = 0; z < side; z++) {
                long row = 0;
                for (int i = 0; i < 1 << shift; i++) row |= e.getValue()[(z << shift) + i] & 0xFFFFFFFFL;
                for (int x = 0, run = 0; x <= side; x++) {
                    boolean is = x < side && (row >>> (x << shift) & (1L << (1 << shift)) - 1) != 0;
                    if (is) run++;
                    else if (run > 0) {
                        if (n == most * 3) return null;
                        if (n + 3 > rows.length) rows = Arrays.copyOf(rows, n * 2);
                        rows[n++] = sx * side + x - run;
                        rows[n++] = sz * side + z;
                        rows[n++] = run;
                        run = 0;
                    }
                }
            }
        }
        return Arrays.copyOf(rows, n);
    }
}
