package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Starts deep inside lava, run by hand: folder of strips, which ones, how many starts for each strip, threads, first seed, and
 * what it has with it: "all", "apples" for only ordinary golden ones and no totem, or "nothing".
 */
public final class LavaSim {
    static final int DEEPEST = 20, TICKS = 1200;

    /** What came of the starts at one depth. */
    private static final class Row {
        int starts, lived, leftIn, apple, totem, second, died, proof, never;
        long lavaTicks;
        double least = 20;
        final Map<String, Integer> ends = new TreeMap<>();

        synchronized void add(FakeGame g, boolean proof, boolean out) {
            starts++;
            if (g.dead) died++;
            else lived++;
            if (g.leftInLava > 0) leftIn++;
            if (!out && !g.dead) never++;
            if (g.ateEnchanted > 0) apple++;
            if (g.pops > 0) totem++;
            if (g.pops > 1) second++;
            if (proof) this.proof++;
            lavaTicks += g.lavaTicks;
            least = Math.min(least, g.dead ? 0 : g.least);
            if (g.end != null) ends.merge(g.end.replaceAll("[0-9]+", "#"), 1, Integer::sum);
        }

        void show(String name) {
            if (starts > 0) System.out.printf("%-12s %6d starts, %5d fireproof | lived %6d (%.2f%%) died %d, logged out in lava %d, never got out %d | ate enchanted %d, totem %d, a second %d | lowest health %.1f, %.0f ticks in lava %s%n", name, starts, proof, lived, 100.0 * lived / starts, died, leftIn, never, apple, totem, second, least, (double) lavaTicks / starts, ends);
        }
    }

    /** A place in lava this deep, with open air near enough above or beside it. */
    private static double[] place(Terrain land, Random r, int depth, boolean ceiling) {
        for (int tries = 0; tries < 200_000; tries++) {
            int x = land.x * 16 + 40 + r.nextInt(land.width * 16 - 80), z = land.z * 16 + 40 + r.nextInt(land.length * 16 - 80), y = 6 + r.nextInt(26);
            int top = 0;
            while (top <= depth && land.block(x, y + top, z) == Terrain.LAVA) top++;
            if (top != depth || land.block(x, y + top, z) != (ceiling ? Terrain.SOLID : Terrain.AIR)) continue;
            if (open(land, x, y, z)) return new double[]{x + 0.5, y + 0.1, z + 0.5};
        }
        return null;
    }

    /** Whether lava alone leads to open air within 20 blocks to each side. Some pools are closed all around. */
    private static boolean open(Terrain land, int x, int y, int z) {
        int wide = 41;
        boolean[] been = new boolean[wide * wide * Land.HEIGHT];
        var next = new ArrayDeque<int[]>();
        next.add(new int[]{x, y, z});
        while (!next.isEmpty()) {
            int[] p = next.poll();
            int a = p[0] - x + wide / 2, c = p[2] - z + wide / 2;
            if (a < 0 || c < 0 || a >= wide || c >= wide || p[1] < 1 || p[1] > 60) continue;
            int i = (c * wide + a) * Land.HEIGHT + p[1], kind = land.block(p[0], p[1], p[2]);
            if (been[i]) continue;
            been[i] = true;
            if (kind == Terrain.AIR && land.inRoom(p[0], p[1] + 2, p[2])) return true;
            if (kind != Terrain.LAVA) continue;
            for (int k = 0; k < 6; k++) next.add(new int[]{p[0] + (k == 0 ? 1 : k == 1 ? -1 : 0), p[1] + (k == 2 ? 1 : k == 3 ? -1 : 0), p[2] + (k == 4 ? 1 : k == 5 ? -1 : 0)});
        }
        return false;
    }

    static FakeGame game(Terrain land, long seed, String with, RouteSearch search, int depth, boolean ceiling, boolean[] proof) {
        Random r = new Random(seed * 7919);
        double[] p = place(land, r, depth, ceiling);
        if (p == null) return null;
        var f = new FakeGame.Faults();
        f.pingFrom = 0;
        f.pingTo = 500;
        f.jitter = 2;
        f.dud = Double.parseDouble(System.getProperty("dud", r.nextInt(3) == 0 ? "0.3" : "0.03"));
        f.burst = 0.1;
        f.eatsLonger = 8;
        f.eatFails = 0.02;
        f.bundle = 4;
        var g = new FakeGame(land, f, seed, search, p[0], p[1], p[2], p[0], p[2] + (r.nextBoolean() ? 1500 : -1500), 30);
        double yaw = r.nextDouble() * Math.PI * 2, pitch = (r.nextDouble() - 0.5) * Math.PI, speed = r.nextInt(3) == 0 ? 0 : r.nextDouble() * 1.8;
        g.vx = Math.sin(yaw) * Math.cos(pitch) * speed;
        g.vy = Math.sin(pitch) * speed;
        g.vz = Math.cos(yaw) * Math.cos(pitch) * speed;
        g.gliding = r.nextInt(4) > 0;
        if (g.gliding && r.nextInt(3) == 0) g.burningUntil = 1 + r.nextInt(40);
        if (r.nextInt(10) == 0) g.wear = 1 + r.nextInt(3);
        g.inLava = true;
        g.atHand = !Boolean.getBoolean("bag");
        proof[0] = r.nextInt(4) == 0;
        if (proof[0]) g.proofUntil = 100 + r.nextInt(6000);
        g.health = r.nextInt(3) == 0 ? 12 + r.nextInt(9) : 20;
        if (!with.equals("all")) {
            g.enchanted = g.totems = 0;
            g.totemInHand = false;
            if (with.equals("nothing")) g.apples = 0;
        }
        if (with.equals("totems")) {
            g.totems = 5;
            g.totemInHand = true;
        }
        g.flight.eatFirst = Boolean.getBoolean("eatFirst");
        g.flight.keepTotems(Integer.getInteger("keep", NetherFlight.TOTEMS_KEPT));
        return g;
    }

    /** Whether it is out of the lava and no longer burning, or logged out somewhere else. */
    static boolean fly(FakeGame g) {
        int out = 0;
        while (g.t < TICKS) {
            if (!g.tick()) return g.leftInLava == 0 && !g.dead;
            out = g.inLava || g.fireTicks > 0 ? 0 : out + 1;
            if (out > 100 && g.pops == 0) return true;
        }
        return !g.inLava;
    }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        int each = Integer.parseInt(a[2]), threads = Integer.parseInt(a[3]);
        long first = Long.parseLong(a[4]);
        Row[][] rows = new Row[2][DEEPEST + 1];
        for (Row[] row : rows) for (int i = 0; i <= DEEPEST; i++) row[i] = new Row();
        Row sum = new Row();
        for (Path file : files) {
            Terrain land = Terrain.read(file).findRoom();
            String name = file.getFileName().toString().replace(".strip", "");
            var pool = Executors.newFixedThreadPool(threads);
            for (int i = 0; i < threads; i++) {
                int from = i;
                pool.submit(() -> {
                    RouteSearch search = new RouteSearch();
                    for (int k = from; k < each; k += threads) {
                        int depth = 1 + k % DEEPEST;
                        boolean ceiling = k / DEEPEST % 4 == 3;
                        boolean[] proof = {false};
                        try {
                            FakeGame g = game(land, first + k, a[5], search, depth, ceiling, proof);
                            if (g == null) continue;
                            g.keepLog = a.length > 6;
                            boolean out = fly(g);
                            if (g.dead || g.leftInLava > 0 || !out || Boolean.getBoolean("show")) synchronized (System.out) {
                                System.out.printf("   . %s seed %d depth %d%s%s: %s, %d ticks in lava, totems %d, t %d, wear %d%n", name, first + k, depth, ceiling ? " under a ceiling" : "", proof[0] ? " fireproof" : "", g.end, g.lavaTicks, g.pops, g.t, g.wear);
                                if (g.keepLog) g.log.forEach(System.out::println);
                            }
                            rows[ceiling ? 1 : 0][depth].add(g, proof[0], out);
                            sum.add(g, proof[0], out);
                        } catch (Throwable e) {
                            synchronized (System.out) { e.printStackTrace(System.out); }
                        }
                    }
                });
            }
            pool.shutdown();
            pool.awaitTermination(5, TimeUnit.HOURS);
        }
        for (int c = 0; c < 2; c++) for (int d = 1; d <= DEEPEST; d++) rows[c][d].show((c == 1 ? "ceiling " : "open ") + d);
        sum.show("ALL");
    }
}
