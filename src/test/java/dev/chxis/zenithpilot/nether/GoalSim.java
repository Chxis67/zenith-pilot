package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Goals that are hard or impossible to get to, run by hand: folder of strips, which ones, faults, goals for each, threads, first
 * seed. "closed" has a wall of rock around it, 20 to 60 blocks away, "door" the same with one way in on any side, and "rock" are
 * goals the land itself has closed in.
 */
public final class GoalSim {
    private static final String[] KINDS = {"closed", "door", "rock"};
    private static final int LONGEST = 20 * 1800;

    private static final class Row {
        int flights, arrived, no, lands, other, dead;
        final List<Double> seconds = new ArrayList<>(), blocks = new ArrayList<>(), strayed = new ArrayList<>(), total = new ArrayList<>(), rockets = new ArrayList<>();

        synchronized void add(FakeGame g, double seconds, double blocks, double strayed) {
            flights++;
            if (g.dead) dead++;
            else if (g.flight.arrived()) arrived++;
            else if (g.end != null && g.end.startsWith("Found no way")) no++;
            else if (g.end != null && g.end.startsWith("Asks to be landed")) lands++;
            else other++;
            this.seconds.add(seconds);
            this.blocks.add(blocks);
            this.strayed.add(strayed);
            total.add(g.t / 20.0);
            rockets.add((double) g.usedRockets);
        }

        private static String spread(List<Double> v) {
            Collections.sort(v);
            return v.isEmpty() ? "-" : String.format("%.0f / %.0f / %.0f", v.get(v.size() / 2), v.get((int) (v.size() * 0.95)), v.get(v.size() - 1));
        }

        void show(String name) {
            System.out.printf("%-7s %4d flights: arrived %d, no way %d, asks to be landed %d, other %d, DEAD %d%n   middle / 95%% / most. After it was nearest: seconds %s, blocks flown %s, blocks from the goal %s | in all: seconds %s, rockets %s | over a minute after it was nearest: %d, two: %d, over 300 blocks away: %d%n",
                name, flights, arrived, no, lands, other, dead, spread(seconds), spread(blocks), spread(strayed), spread(total), spread(rockets),
                seconds.stream().filter(v -> v > 60).count(), seconds.stream().filter(v -> v > 120).count(), strayed.stream().filter(v -> v > 300).count());
        }
    }

    /** The land with the wall and a start 100 to 400 blocks from the goal. Null when this seed gives none. */
    static FakeGame game(Terrain land, int kind, String faults, long seed, RouteSearch search) {
        Random r = new Random(seed * 7919);
        int wide = land.width * 16, along = land.length * 16;
        for (int tries = 0, walls = 0; tries < 20_000 && walls < 30; tries++) {
            double x = land.x * 16 + 40 + r.nextInt(wide - 80) + 0.5, z = land.z * 16 + 40 + r.nextInt(along - 80) + 0.5, y = 40 + r.nextInt(60);
            double turn = r.nextDouble() * 7, far = 100 + r.nextInt(300), gx = x + Math.cos(turn) * far, gz = z + Math.sin(turn) * far, tolerance = 8 + r.nextInt(12);
            if (gx < land.x * 16 + 100 || gz < land.z * 16 + 100 || gx > land.x * 16 + wide - 100 || gz > land.z * 16 + along - 100) continue;
            boolean open = land.inRoom(x, y, z);
            for (int i = 0; i < 9 * 9 * 9 && open; i++) open = land.block((int) Math.floor(x) + i % 9 - 4, (int) y + i / 9 % 9 - 4, (int) Math.floor(z) + i / 81 - 4) == Terrain.AIR;
            if (!open || land.reachable(gx, gz, kind == 2 ? tolerance : tolerance - 5) != (kind != 2)) continue;
            Terrain t = kind == 2 ? land : land.walled(gx, gz, 20 + r.nextInt(41), 5, kind == 1 ? r.nextDouble() * 7 : Double.NaN);
            walls++;
            if (kind < 2 && t.leads(gx, gz, tolerance - 3, x, y, z) != (kind == 1)) continue;
            return new FakeGame(t, NetherSim.faults(faults), seed, search, x, y, z, gx, gz, tolerance);
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        int each = Integer.parseInt(a[3]), threads = Integer.parseInt(a[4]);
        long first = Long.parseLong(a[5]);
        Row[] rows = {new Row(), new Row(), new Row()};
        for (Path file : files) {
            Terrain land = Terrain.read(file).findRoom();
            var pool = Executors.newFixedThreadPool(threads);
            for (int i = 0; i < threads; i++) {
                int from = i;
                pool.submit(() -> {
                    RouteSearch search = new RouteSearch();
                    for (int k = from; k < each * 3; k += threads) try {
                        // Every thread gets all three kinds.
                        int kind = k / threads % 3;
                        FakeGame g = game(land, kind, a[2], first + k, search);
                        if (g != null) one(g, kind, file.getFileName() + " " + KINDS[kind] + " seed " + (first + k), rows[kind]);
                    } catch (Throwable e) {
                        synchronized (System.out) { e.printStackTrace(System.out); }
                    }
                });
            }
            pool.shutdown();
            pool.awaitTermination(5, TimeUnit.HOURS);
        }
        for (int i = 0; i < 3; i++) if (rows[i].flights > 0) rows[i].show(KINDS[i]);
    }

    private static void one(FakeGame g, int kind, String name, Row row) {
        double best = 1e9, flown = 0, strayed = 0;
        int at = 0;
        double path = 0, x = g.x, z = g.z;
        while (g.t < LONGEST && g.tick() && !g.flight.arrived()) {
            path += Math.hypot(g.x - x, g.z - z);
            x = g.x;
            z = g.z;
            double d = Math.hypot(x - g.goalX, z - g.goalZ);
            if (d < best - 8) {
                best = d;
                at = g.t;
                flown = path;
                strayed = 0;
            }
            strayed = Math.max(strayed, d);
        }
        if ((kind == 1) != g.flight.arrived() || g.dead) synchronized (System.out) {
            System.out.printf("   . %s: %s, nearest %.0f, went %.0f away, t %d%n", name, g.end, best, strayed, g.t);
        }
        row.add(g, (g.t - at) / 20.0, path - flown, strayed);
    }
}
