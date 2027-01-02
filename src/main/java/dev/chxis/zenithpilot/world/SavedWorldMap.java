package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.Finds;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.search.Squares;
import dev.chxis.zenithpilot.trip.Coast;
import dev.chxis.zenithpilot.world.Tile.Key;
import dev.chxis.zenithpilot.xaero.Surface;
import dev.chxis.zenithpilot.xaero.SurfaceLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** The map of one account. Chunks come in from any thread, and are kept and written by its own. */
public final class SavedWorldMap implements WorldMap, Closeable {
    public static final int FIRST_LEVEL = Tile.FIRST, LAST_LEVEL = Tile.LAST;
    static final int UNSEEN = 0x111318;
    private static final Logger LOG = LoggerFactory.getLogger("ZenithPilot");
    private static final int TILES = 128, SAVE_SECONDS = 120;
    /** Chunks that may wait to be kept. */
    private static final int MOST_WAITING = 4000;
    /** After joining a world it takes a moment before we know whether it's only the queue. */
    private static final long SETTLE = 10_000;
    private static final int LINES = 4000, FINDS = 500;

    /** One chunk as it arrived.
     *  @param portal whether it has a nether portal, or null when that isn't known */
    record Look(String dimension, int x, int z, byte[] colors, Age age, long time, Surface surface, Boolean portal) {
        Look(String dimension, int x, int z, byte[] colors, Age age, long time) { this(dimension, x, z, colors, age, time, null, null); }
    }

    private final Path folder;
    final TileStore tiles;
    private final Supplier<PilotState> state;
    private final Supplier<double[]> plan;
    private final Supplier<List<Finds.Find>> finds;
    private final Map<String, Route> routes = new ConcurrentHashMap<>();
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "ZenithPilot map"));
    /** Writes to disk, which can take seconds, while the map's thread goes on. */
    private final ScheduledExecutorService writer = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "ZenithPilot map writer"));
    private final AtomicBoolean saving = new AtomicBoolean();
    private final AgeIndex ages;
    private final SeenIndex seen;
    private final AtomicInteger coming = new AtomicInteger();
    /** Only used on the map's thread. */
    private final Deque<Look> held = new ArrayDeque<>();
    private long settled;
    private volatile SurfaceLog surfaces;
    private volatile Portals portals;

    /**
     * @param folder        for this account alone
     * @param mostMegabytes the disk space the map may use
     * @param plan          the planned line as x, z pairs, or null
     */
    public SavedWorldMap(Path folder, int mostMegabytes, Supplier<PilotState> state, Supplier<double[]> plan, Supplier<List<Finds.Find>> finds) {
        this.folder = folder;
        this.state = state;
        this.plan = plan;
        this.finds = finds;
        tiles = new TileStore(folder, (long) mostMegabytes << 20, TILES);
        ages = new AgeIndex(key -> run(() -> readAges(key)));
        seen = new SeenIndex(tiles);
    }

    /** Also keeps the chunks for the owner's own Xaero map. */
    public void keepSurfaces(SurfaceLog in) { surfaces = in; }
    /** Also notes the chunks with a nether portal. */
    public void keepPortals(Portals in) { portals = in; }

    private void readAges(Key key) { ages.read(key, tiles); }

    /** Starts keeping the route and writing to disk. */
    public void start() {
        thread.scheduleWithFixedDelay(safe(this::second), 1, 1, TimeUnit.SECONDS);
        thread.scheduleWithFixedDelay(safe(tiles::grow), 2, 2, TimeUnit.SECONDS);
        writer.scheduleWithFixedDelay(safe(() -> save(false)), SAVE_SECONDS, SAVE_SECONDS, TimeUnit.SECONDS);
        daemon(safe(() -> {
            try {
                tiles.check(key -> run(() -> tiles.growAgain(key)));
            } catch (IOException e) {
                LOG.warn("Can't look through the map folder: {}", e.toString());
            }
        }), "ZenithPilot map check").start();
    }

    @Override public void close() {
        seen.stop();
        for (var one : List.of(thread, writer)) {
            one.shutdown();
            try {
                if (!one.awaitTermination(20, TimeUnit.SECONDS)) LOG.warn("The map took too long to write");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (surfaces != null) surfaces.close();
        safe(() -> save(true)).run();
    }

    private static Thread daemon(Runnable run, String name) {
        Thread thread = new Thread(run, name);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    }

    private void run(Runnable what) {
        try {
            thread.execute(safe(what));
        } catch (RejectedExecutionException e) {
            // Closed.
        }
    }

    /** A repeating job stops for good after an exception, so there must be none. */
    private static Runnable safe(Runnable what) {
        return () -> {
            try {
                what.run();
            } catch (RuntimeException e) {
                LOG.error("The map had a problem", e);
            }
        };
    }

    // From the server

    void joined() {
        run(() -> {
            held.clear();
            settled = System.currentTimeMillis() + SETTLE;
        });
    }

    void arrived(Look look) {
        if (coming.get() >= MOST_WAITING) return;
        coming.incrementAndGet();
        run(() -> {
            coming.decrementAndGet();
            if (isPlaying()) keep(look);
            else {
                held.add(look);
                if (held.size() > MOST_WAITING) held.removeFirst();
            }
        });
    }

    /** Water or lava began to flow in a chunk that had just arrived. */
    void flowed(String dimension, int x, int z, long time) {
        run(() -> {
            if (isPlaying() && tiles.age(dimension, x, z) == Age.UNKNOWN) keep(new Look(dimension, x, z, null, Age.NEW, time));
        });
    }

    /** A portal was lit in a chunk that is already here, as the bot does itself. */
    void lit(String dimension, int x, int z, long time) {
        run(() -> {
            Portals also = portals;
            if (also != null && isPlaying()) also.saw(dimension, x, z, true, time);
        });
    }

    /** The queue is a world of its own, which doesn't belong on the map. */
    private boolean isPlaying() {
        if (System.currentTimeMillis() < settled) return false;
        PilotState now = state.get();
        return now != null && now.online() && !now.inQueue();
    }

    private void keep(Look look) {
        Age age = tiles.put(look.dimension(), look.x(), look.z(), look.colors(), look.age(), look.time());
        ages.put(look.dimension(), look.x(), look.z(), age, tiles);
        seen.put(look.dimension(), look.x(), look.z());
        SurfaceLog also = surfaces;
        if (also != null) also.add(look.dimension(), look.x(), look.z(), look.surface(), age, look.time());
        Portals gates = portals;
        if (gates != null && look.portal() != null) gates.saw(look.dimension(), look.x(), look.z(), look.portal(), look.time());
        if (tiles.overcrowded()) tiles.save();
        else if (tiles.crowded() && saving.compareAndSet(false, true)) writer.execute(safe(() -> {
            saving.set(false);
            tiles.save();
        }));
    }

    private void second() {
        tiles.flush();
        ages.clean();
        seen.clean();
        if (!isPlaying()) return;
        while (!held.isEmpty()) keep(held.removeFirst());
        PilotState now = state.get();
        String dimension = dimension(now.dimension());
        if (dimension != null && Double.isFinite(now.x()) && Double.isFinite(now.z())) route(dimension).at(now.x(), now.z(), System.currentTimeMillis());
    }

    private void save(boolean all) {
        tiles.save();
        routes.forEach((dimension, route) -> {
            try {
                route.save(all);
            } catch (IOException e) {
                LOG.warn("Can't write the route, trying again later: {}", e.toString());
            }
        });
    }

    private Route route(String dimension) {
        return routes.computeIfAbsent(dimension, d -> {
            try {
                return new Route(folder.resolve(d).resolve("route.bin"));
            } catch (IOException e) {
                throw new IllegalStateException("Can't read the route", e);
            }
        });
    }

    // For the website and Discord

    /** "minecraft:the_nether" and "the_nether" are the same. Null for anything that can't be the name of a folder. */
    public static String dimension(String name) {
        if (name == null) return null;
        String own = name.substring(name.indexOf(':') + 1);
        if (own.isEmpty() || own.length() > 40) return null;
        for (int i = 0; i < own.length(); i++) {
            char c = own.charAt(i);
            if ((c < 'a' || c > 'z') && (c < '0' || c > '9') && c != '_') return null;
        }
        return own;
    }

    /** Never waits for the disk or for a lock. UNKNOWN while it is being read. */
    @Override public Age age(String dimension, int chunkX, int chunkZ) {
        String own = dimension(dimension);
        return own == null ? Age.UNKNOWN : ages.get(own, chunkX, chunkZ);
    }

    /** Also land that was brought in from a Xaero map, because nothing on the map tells the two apart. */
    @Override public Seen seen(String dimension, int months) {
        String own = dimension(dimension);
        return own == null ? WorldMap.super.seen(dimension, months) : seen.of(own, months);
    }

    /** How the ground looks, 256 points to a side. On level 1 a point is 2 blocks, and each level doubles that. Null when nothing was seen. */
    public byte[] terrain(String dimension, int level, int x, int z) {
        Tile tile = tiles.look(new Key(dimension, level, x, z));
        return tile == null ? null : Png.indexed(tile.colors, Tile.SIDE, TERRAIN);
    }

    /** Land and sea in the overworld this many blocks around. It reads the disk, so never on the bot's thread. */
    public Coast coast(double x, double z, int around) {
        int west = (int) Math.floor(x - around) >> 4, north = (int) Math.floor(z - around) >> 4, side = around * 2 / 16 + 1;
        var chart = new Chart(west, north, side);
        for (int tx = west >> 5; tx <= west + side - 1 >> 5; tx++) for (int tz = north >> 5; tz <= north + side - 1 >> 5; tz++) {
            Tile tile = tiles.look(new Key("overworld", Tile.FIRST, tx, tz));
            if (tile != null) chart.take(tile);
        }
        return chart;
    }

    /** How much of the straight way between two places was ever seen, 0 to 1. It reads the disk, so never on the bot's thread. */
    public double seen(String dimension, double fromX, double fromZ, double toX, double toZ) {
        var squares = squares();
        var read = new HashMap<Squares.Place, Optional<byte[]>>();
        int steps = (int) Math.ceil(Math.hypot(toX - fromX, toZ - fromZ) / 32) + 1, seen = 0;
        for (int i = 0; i < steps; i++) {
            double t = steps == 1 ? 0 : (double) i / (steps - 1);
            int x = (int) Math.floor(fromX + (toX - fromX) * t) >> 4, z = (int) Math.floor(fromZ + (toZ - fromZ) * t) >> 4;
            var square = read.computeIfAbsent(new Squares.Place(x >> 8, z >> 8), p -> Optional.ofNullable(squares.square(dimension, p)));
            if (square.isPresent() && square.get()[(z & 255) * Squares.SIDE + (x & 255)] != Squares.UNSEEN) seen++;
        }
        return (double) seen / steps;
    }

    /** Which chunks are new and old, for the same places as {@link #terrain}. */
    public byte[] ages(String dimension, int level, int x, int z, boolean fresh, boolean old, boolean ancient) {
        Tile tile = tiles.look(new Key(dimension, level, x, z));
        if (tile == null) return null;
        int[] colors = new int[16];
        for (int i = 0; i < 16; i++) colors[i] = ageColor((byte) i, level, fresh, old, ancient);
        return Png.indexed(tile.ages, Tile.ageSide(level), colors);
    }

    /** Changes whenever {@link #terrain} or {@link #ages} would. Null when nothing was seen there. */
    public String stamp(String dimension, int level, int x, int z) { return tiles.stamp(new Key(dimension, level, x, z)); }

    /** The ages of all chunks, for work in the background. It reads the disk, so never on the bot's thread. */
    public Squares squares() { return new AgeSquares(tiles); }

    /** The flown lines through a box, as x, z pairs. */
    public List<int[]> route(String dimension, double west, double north, double east, double south, double step) {
        return route(dimension).near(west, north, east, south, step, LINES);
    }

    public long megabytes() { return tiles.size() >> 20; }
    public boolean isFull() { return tiles.full(); }

    private static final int[] TERRAIN = new int[256];
    static {
        for (int i = 4; i < 256; i++) TERRAIN[i] = 255 << 24 | MapColors.RGB[i];
    }

    /** With its transparency on top. Old wins over new, because a trail is thin. */
    static int ageColor(byte sign, int level, boolean fresh, boolean old, boolean ancient) {
        boolean far = level >= 4;
        if (ancient && (sign & Tile.OLD_1_12) != 0) return (far ? 210 : 160) << 24 | 0x4fb04a;
        if (old && (sign & Tile.OLD) != 0) return (far ? 210 : 160) << 24 | 0xe5343f;
        if (fresh && (sign & (Tile.NEW | Tile.OURS)) != 0) return 70 << 24 | 0x4f8cff;
        return 0;
    }

    @Override public byte[] picture(String dimension, int centerX, int centerZ, int blocksAcross, int pixels) {
        String own = dimension(dimension);
        if (own == null) return null;
        int side = Math.clamp(pixels, 64, 2000);
        double across = Math.clamp(blocksAcross, 256, 60_000_000), block = across / side;
        double west = centerX - across / 2, north = centerZ - across / 2;
        int level = Tile.FIRST;
        while (level < Tile.LAST && 1 << level < block) level++;
        Raster picture = new Raster(side);
        if (!ground(picture, own, level, west, north, block)) return null;

        for (int[] line : route(own, west, north, west + across, north + across, block * 2)) {
            // A dark edge keeps the line visible on snow.
            for (boolean edge : new boolean[]{true, false}) for (int i = 2; i < line.length; i += 2) {
                picture.line((line[i - 2] - west) / block, (line[i - 1] - north) / block, (line[i] - west) / block, (line[i + 1] - north) / block,
                    edge ? 4 : 2, edge ? 0 : 0xffffff, edge ? 0.4 : 0.9);
            }
        }
        PilotState now = state.get();
        boolean here = now != null && own.equals(dimension(now.dimension()));
        double[] ahead = here ? plan.get() : null;
        if (ahead != null) for (boolean edge : new boolean[]{true, false}) for (int i = 3; i < ahead.length; i += 2) {
            picture.line((ahead[i - 3] - west) / block, (ahead[i - 2] - north) / block, (ahead[i - 1] - west) / block, (ahead[i] - north) / block,
                edge ? 4 : 2, edge ? 0 : 0xfda4af, edge ? 0.4 : 0.9);
        }
        List<Finds.Find> all = finds.get();
        if (all != null) for (Finds.Find f : all.subList(Math.max(0, all.size() - FINDS), all.size())) {
            if (!own.equals(dimension(f.dimension()))) continue;
            dot(picture, (f.x() - west) / block, (f.z() - north) / block, f.big() ? 8 : 5, 0xfacc15);
        }
        if (here && now.online()) dot(picture, (now.x() - west) / block, (now.z() - north) / block, 7, 0xf43f5e);
        return Png.full(picture.rgb, side);
    }

    private static void dot(Raster picture, double x, double y, double radius, int color) {
        picture.dot(x, y, radius + 3, 0);
        picture.dot(x, y, radius + 1.5, 0xffffff);
        picture.dot(x, y, radius, color);
    }

    /** @return whether there was anything to draw */
    private boolean ground(Raster picture, String dimension, int level, double west, double north, double block) {
        int side = picture.side, ageSide = Tile.ageSide(level);
        boolean any = false;
        Arrays.fill(picture.rgb, UNSEEN);
        long size = (long) Tile.SIDE << level;
        int firstX = (int) Math.floor(west / size), lastX = (int) Math.floor((west + side * block) / size);
        int firstZ = (int) Math.floor(north / size), lastZ = (int) Math.floor((north + side * block) / size);
        for (int tz = firstZ; tz <= lastZ; tz++) for (int tx = firstX; tx <= lastX; tx++) {
            Tile tile = tiles.look(new Key(dimension, level, tx, tz));
            if (tile == null) continue;
            any = true;
            int fromX = (int) Math.max(0, Math.ceil((tx * (double) size - west) / block - 0.5)), fromY = (int) Math.max(0, Math.ceil((tz * (double) size - north) / block - 0.5));
            for (int y = fromY; y < side; y++) {
                int pz = (int) Math.floor((north + (y + 0.5) * block - tz * (double) size) / (1 << level));
                if (pz >= Tile.SIDE) break;
                for (int x = fromX; x < side; x++) {
                    int px = (int) Math.floor((west + (x + 0.5) * block - tx * (double) size) / (1 << level));
                    if (px >= Tile.SIDE) break;
                    if (px < 0 || pz < 0) continue;
                    byte color = tile.colors[pz * Tile.SIDE + px];
                    int rgb = MapColors.isNothing(color) ? UNSEEN : MapColors.RGB[color & 255];
                    int age = ageColor(tile.ages[pz * ageSide / Tile.SIDE * ageSide + px * ageSide / Tile.SIDE], level, false, true, true);
                    picture.rgb[y * side + x] = age == 0 ? rgb : Raster.mix(age, rgb, (age >>> 24) / 255.0);
                }
            }
        }
        return any;
    }
}
