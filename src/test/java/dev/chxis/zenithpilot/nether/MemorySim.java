package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * The same trip a second time, with the land remembered from the first one and without. Run by hand like {@link NetherSim}: folder of
 * strips, which ones, which faults, flights for each strip, threads, first seed, and "same" or "changed" for land that has lava and walls
 * on the way of the first trip now.
 */
public final class MemorySim {
    /** Ticks from one look of its thread to the next, and from one time of writing to the next. */
    private static final int LOADS = 20, SAVES = 1200;
    private static final int LAVA_EVERY = 250;

    /** One flight. With a memory it writes there what it sees, and uses it when that is turned on. Returns where it was, once a second. */
    static List<double[]> fly(FakeGame g, LandMemory memory) {
        List<double[]> path = new ArrayList<>();
        if (memory != null) {
            g.land.memory(memory);
            for (int i = 0; i < 41 * 41; i++) {
                var c = g.land.seen(Land.chunk(g.x) + i % 41 - 20, Land.chunk(g.z) + i / 41 - 20);
                if (c != null) memory.saw(c);
            }
        }
        for (int circled = 0; g.t < 20 * 3600 && circled <= FakeGame.CIRCLES; ) {
            if (memory != null && g.t % SAVES == SAVES - 1) memory.save();
            if (memory != null && g.t % LOADS == 1) memory.load();
            if (g.t % 400 == 0 && Boolean.getBoolean("trace")) System.out.printf("   %s t %d at %.0f %.0f %.0f left %.0f way %d, %s%n", memory != null && memory.used() ? "with" : "without", g.t, g.x, g.y, g.z, g.flight.left(g.x, g.z), g.flight.way().length, g.flight.doing());
            if (g.t % 20 == 0) path.add(new double[]{g.x, g.y, g.z});
            if (!g.tick()) break;
            if (g.flight.arrived()) circled++;
        }
        if (memory != null) memory.save();
        return path;
    }

    /** Lava and walls, by turns, in the air where the first trip went. Something is left open beside each. */
    static Terrain changed(Terrain land, List<double[]> path, long seed) {
        Random r = new Random(seed);
        double[] last = path.getFirst();
        int n = r.nextInt(2);
        Terrain now = land;
        for (double[] p : path) {
            double[] end = path.getLast();
            if (Math.hypot(p[0] - last[0], p[2] - last[2]) < LAVA_EVERY || Math.hypot(p[0] - end[0], p[2] - end[2]) < 80) continue;
            last = p;
            int x = (int) Math.floor(p[0]), y = (int) Math.floor(p[1]), z = (int) Math.floor(p[2]), half = 5 + r.nextInt(12), kind = n++ % 2 == 0 ? Terrain.LAVA : Terrain.SOLID;
            Terrain was = now;
            now = was.with(x - half, z - half, x + half, z + half, (a, b, c) -> {
                int is = was.block(a, b, c);
                boolean in = kind == Terrain.LAVA ? Math.abs(b - y) <= half / 2 && Math.abs(a - x) <= half && Math.abs(c - z) <= half : Math.abs(a - x) <= half && Math.abs(c - z) <= 2;
                return is == Terrain.AIR && in ? kind : is;
            });
        }
        return now;
    }

    private static final String[] NAMES = {"arrived", "dead", "gave up", "seconds", "blocks", "rockets", "damage", "times in lava", "ticks in lava", "touches", "hurt at walls", "no way out %", "waits %", "searches", "ms searching", "worst ms"};

    private static double[] numbers(FakeGame g) {
        boolean there = g.flight.arrived() && !g.dead;
        return new double[]{there ? 1 : 0, g.dead ? 1 : 0, !there && !g.dead ? 1 : 0, g.t / 20.0, g.flown, g.usedRockets, g.damage, g.lavaTouches, g.lavaTicks, g.touches, g.walls, 100.0 * g.noWayOut / g.t, 100.0 * g.waits / g.t, g.searches, g.searchNanos / 1e6, g.worstSearch / 1e6};
    }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || Stream.of(a[1].split(",")).anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        double shortest = Double.parseDouble(System.getProperty("shortest", "1500")), longest = Double.parseDouble(System.getProperty("longest", "4000"));
        List<double[][]> all = new ArrayList<>();
        int[] pages = new int[2];
        for (Path file : files) {
            Terrain land = Terrain.read(file).findRoom();
            var pool = Executors.newFixedThreadPool(Integer.parseInt(a[4]));
            for (int i = 0; i < Integer.parseInt(a[3]); i++) {
                long seed = Long.parseLong(a[5]) + i;
                pool.submit(() -> {
                    Path folder = Files.createTempDirectory("land");
                    try {
                        RouteSearch search = new RouteSearch(), with = new RouteSearch();
                        FakeGame first = NetherSim.game(land, a[2], seed, search, shortest, longest);
                        if (first == null) return null;
                        int[] days = {0};
                        var memory = new LandMemory(folder, 1L << 30, () -> days[0], System::currentTimeMillis);
                        var path = fly(first, memory);
                        // Another moment, so other faults, and the same start and goal.
                        Terrain now = a[6].equals("changed") ? changed(land, path, seed) : land;
                        var one = new FakeGame(now, NetherSim.faults(a[2]), seed + 1000, search, path.getFirst()[0], path.getFirst()[1], path.getFirst()[2], first.goalX, first.goalZ, 40);
                        fly(one, null);
                        days[0] = 30;
                        memory = new LandMemory(folder, 1L << 30, () -> days[0], System::currentTimeMillis);
                        memory.heads(path.getFirst()[0], path.getFirst()[2], first.goalX, first.goalZ);
                        memory.load();
                        var two = new FakeGame(now, NetherSim.faults(a[2]), seed + 1000, with, path.getFirst()[0], path.getFirst()[1], path.getFirst()[2], first.goalX, first.goalZ, 40);
                        fly(two, memory);
                        double[] x = numbers(one), y = numbers(two);
                        synchronized (all) {
                            all.add(new double[][]{x, y});
                            if (Boolean.getBoolean("rows")) System.out.printf("ROW %s %d %s %s%n", file.getFileName(), seed, java.util.Arrays.toString(x), java.util.Arrays.toString(y));
                            pages[0] = Math.max(pages[0], search.most);
                            pages[1] = Math.max(pages[1], with.most);
                            if (x[0] != y[0] || x[6] != y[6] || x[7] != y[7]) System.out.printf("   . %s seed %d: without %s, lava %d, damage %.0f, %d s | with %s, lava %d, damage %.0f, %d s%n", file.getFileName(), seed,
                                one.dead ? "DEAD" : one.end, one.lavaTouches, one.damage, one.t / 20, two.dead ? "DEAD" : two.end, two.lavaTouches, two.damage, two.t / 20);
                        }
                    } catch (Throwable e) {
                        e.printStackTrace(System.out);
                    } finally {
                        try (var in = Files.walk(folder)) {
                            for (Path p : in.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
                        }
                    }
                    return null;
                });
            }
            pool.shutdown();
            pool.awaitTermination(1, TimeUnit.HOURS);
        }
        System.out.printf("%s, %s, %d trips, most pages %d and %d%n%-16s %12s %12s   %s%n", a[2], a[6], all.size(), pages[0], pages[1], "", "without", "with", "trips where it is less / more");
        for (int i = 0; i < NAMES.length; i++) {
            double x = 0, y = 0;
            int less = 0, more = 0, n = 0;
            for (double[][] of : all) {
                // The length of a trip only counts where both got there.
                if (i >= 3 && i <= 5 && of[0][0] + of[1][0] < 2) continue;
                n++;
                x += of[0][i];
                y += of[1][i];
                if (of[1][i] < of[0][i]) less++;
                if (of[1][i] > of[0][i]) more++;
                if (i == 15) { x = Math.max(x - of[0][i], of[0][i]); y = Math.max(y - of[1][i], of[1][i]); }
            }
            boolean sum = i < 3 || i >= 6 && i <= 10 || i == 15;
            System.out.printf(Locale.ROOT, "%-16s %12.2f %12.2f   %d / %d%n", NAMES[i], sum ? x : x / n, sum ? y : y / n, less, more);
        }
    }
}
