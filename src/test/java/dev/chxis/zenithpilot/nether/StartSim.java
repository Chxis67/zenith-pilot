package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * In flight the server moves it back and doesn't take the next 5 starts of a glide, run by hand: folder of strips, which
 * ones, how many flights for each, threads, first seed. By how high it was above the lava or the ground.
 */
public final class StartSim {
    private static final int[] HEIGHTS = {5, 10, 20, 30, 45, 60, 128};

    private static final class Row {
        int flights, dead, popped, lava, left, logouts, forGood, on;
        double least = 20, starts;
        final Map<String, Integer> why = new TreeMap<>();

        synchronized void add(FakeGame g, int lava, int left) {
            flights++;
            starts += g.refusedStarts;
            if (g.dead) dead++;
            else if (g.end != null) forGood++;
            else on++;
            if (g.pops > 0) popped++;
            if (lava > 0) this.lava++;
            if (left > 0) this.left++;
            logouts += left;
            least = Math.min(least, g.least);
            if (g.end != null) why.merge(g.end.replaceAll("[0-9]+", "#"), 1, Integer::sum);
        }

        void show(String name) {
            if (flights > 0) System.out.printf("%-22s %5d | touched lava %4d (%.1f%%) died %d, totem %d, logged out %d (%d times), for good %d, flew on %d | lowest health %.1f | %.1f starts lost %s%n", name, flights, lava, 100.0 * lava / flights, dead, popped, left, logouts, forGood, on, least, starts / flights, why);
        }
    }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        int each = Integer.parseInt(a[2]), threads = Integer.parseInt(a[3]);
        long first = Long.parseLong(a[4]);
        Row[][] rows = new Row[2][HEIGHTS.length];
        for (Row[] row : rows) for (int i = 0; i < row.length; i++) row[i] = new Row();
        Row sum = new Row();
        for (Path file : files) {
            Terrain land = Terrain.read(file).findRoom();
            var pool = Executors.newFixedThreadPool(threads);
            for (int k = 0; k < each; k++) {
                long seed = first + k;
                pool.execute(() -> {
                    try {
                        one(land, seed, rows, sum);
                    } catch (Throwable e) {
                        e.printStackTrace();
                    }
                });
            }
            pool.shutdown();
            pool.awaitTermination(1, TimeUnit.HOURS);
        }
        for (int o = 0; o < 2; o++) for (int i = 0; i < HEIGHTS.length; i++) rows[o][i].show((o == 0 ? "lava" : "ground") + " up to " + HEIGHTS[i] + " below");
        sum.show("ALL");
    }

    private static void one(Terrain land, long seed, Row[][] rows, Row sum) {
        FakeGame g = NetherSim.game(land, "normal", seed, new RouteSearch(), 1500, 4000);
        if (g == null) return;
        Random r = new Random(seed * 31);
        g.ping = r.nextInt(3) == 0 ? r.nextInt(11) : 2 + r.nextInt(3);
        g.faults.refuseStays = Double.parseDouble(System.getProperty("stays", "0"));
        g.faults.joinRefuses = Integer.getInteger("join", 0);
        if (Boolean.getBoolean("slow")) g.chunksPerTick = 0.3;
        int when = 100 + r.nextInt(400);
        while (g.t < when) if (!g.tick()) return;
        int down = 0;
        while (g.y - down > 1 && land.block((int) Math.floor(g.x), (int) Math.floor(g.y) - down, (int) Math.floor(g.z)) == Terrain.AIR) down++;
        boolean lava = land.block((int) Math.floor(g.x), (int) Math.floor(g.y) - down, (int) Math.floor(g.z)) == Terrain.LAVA;
        g.refuseStarts();
        g.back(new double[]{g.x, g.y, g.z, g.vx, g.vy, g.vz});
        g.gliding = false;
        int joined = g.rejoins, touched = g.lavaTicks;
        while (g.t < when + 1200 && g.tick()) { }
        int row = 0;
        while (HEIGHTS[row] < down) row++;
        rows[lava ? 0 : 1][row].add(g, g.lavaTicks - touched, g.rejoins - joined);
        sum.add(g, g.lavaTicks - touched, g.rejoins - joined);
    }
}
