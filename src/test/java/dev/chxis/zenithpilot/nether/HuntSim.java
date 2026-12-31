package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Flights with ghasts and withers around, run by hand: folder of strips, which ones, flights for each strip, threads, first seed,
 * a ghast in a square of so many blocks (0 for none), the same for withers, and "blind" to leave the bot without news of what
 * they shoot, so that it flies straight on. "skull" lets one skull hit it after ten seconds, whether
 * there is a wither or not, and "stops" makes the server stand still once a minute and put it far back.
 */
public final class HuntSim {
    private int flights, arrived, dead, left, pops, popped, met, shots, hits, skulls, late;
    private int backs, lava, touches;
    private double km, farthest, least = 20;
    private int arrows, arrowHits, rockets, food, apples, enchanted, below10;
    private long ticks, nanos, worst;
    private final Map<String, Integer> hitWhile = new TreeMap<>(), did = new TreeMap<>(), ends = new TreeMap<>();
    private String first = "";

    private synchronized void add(FakeGame g, boolean late, long seed, String land) {
        flights++;
        km += g.flown / 1000;
        if (g.dead) dead++;
        else if (g.flight.arrived()) arrived++;
        else if (late) this.late++;
        else left++;
        if (g.dead && first.isEmpty()) first = "(" + land + " seed " + seed + ")";
        if (g.end != null) ends.merge(g.end.replaceAll("[0-9]+", "#"), 1, Integer::sum);
        backs += g.farBacks;
        arrows += g.arrowsShot;
        arrowHits += g.arrowHits;
        rockets += g.usedRockets;
        food += g.ateFood;
        apples += g.ateApples;
        enchanted += g.ateEnchanted;
        least = Math.min(least, g.least);
        if (g.least < 10) below10++;
        ticks += g.t;
        nanos += g.nanos;
        worst = Math.max(worst, g.worstNanos);
        farthest = Math.max(farthest, g.farthest);
        lava += g.lavaTouches;
        touches += g.touches;
        pops += g.pops;
        if (g.pops > 0) popped++;
        met += g.met;
        shots += g.hunterShots;
        hits += g.hunterHits;
        skulls += g.skullHits;
        g.hitWhile.forEach((k, v) -> hitWhile.merge(k.replaceAll("[0-9]+", "#"), v, Integer::sum));
        g.did.forEach((k, v) -> did.merge(k.replaceAll("[0-9]+", "#"), v, Integer::sum));
    }

    private void show(String name) {
        System.out.printf(Locale.ROOT, "%s: %d flights, %.0f km, %d arrived, %d dead %s, %d left, %d too late | met %d, shots %d, hits %d (%d by skulls), %.2f for 100 km | %d totems in %d flights%n", name, flights, km, arrived, dead, first, left, late, met, shots, hits, skulls, hits / km * 100, pops, popped);
        var rate = new TreeMap<String, String>();
        did.forEach((k, v) -> rate.put(k, String.format(Locale.ROOT, "%d hits in %.0f min", hitWhile.getOrDefault(k, 0), v / 1200.0)));
        System.out.println("    " + rate + " " + ends);
        if (arrows > 0) {
            double waited = did.entrySet().stream().filter(e -> e.getKey().startsWith("Standing") || e.getKey().startsWith("Waiting for land")).mapToInt(Map.Entry::getValue).sum() / 72000.0;
            int hit = hitWhile.entrySet().stream().filter(e -> e.getKey().startsWith("Standing") || e.getKey().startsWith("Waiting for land")).mapToInt(Map.Entry::getValue).sum();
            System.out.printf(Locale.ROOT, "    arrows %d, hits %d | waiting %.1f h, %.1f hits an hour of it | lowest health %.1f, below 10 in %d flights | %.1f rockets for 1000 blocks, %.1f h in all | eaten: food %d, golden %d, enchanted %d | %.3f ms a tick, worst %.0f%n",
                arrows, arrowHits, waited, hit / Math.max(0.01, waited), least, below10, rockets / km, ticks / 72000.0, food, apples, enchanted, nanos / 1e6 / ticks, worst / 1e6);
        }
        if (backs > 0) System.out.printf(Locale.ROOT, "    put far back %d times, by %.0f blocks at most; %d times in lava, touched something %d times%n", backs, farthest, lava, touches);
    }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        HuntSim total = new HuntSim();
        for (Path file : files) {
            Terrain land = Terrain.read(file).findRoom();
            String name = file.getFileName().toString().replace(".strip", "");
            long from = Long.parseLong(a[4]);
            int threads = Integer.parseInt(a[3]), flights = Integer.parseInt(a[2]);
            var pool = Executors.newFixedThreadPool(threads);
            for (int i = 0; i < threads; i++) {
                int part = i;
                pool.submit(() -> {
                    RouteSearch search = new RouteSearch();
                    for (long seed = from + part; seed < from + flights; seed += threads) try {
                        FakeGame g = NetherSim.game(land, System.getProperty("faults", "2b2t"), seed, search, 700, 4000);
                        if (g == null) continue;
                        g.faults.fireball = 0;
                        g.faults.ghasts = Integer.parseInt(a[5]);
                        g.faults.withers = Integer.parseInt(a[6]);
                        // Skeletons on the ground, in a square of so many blocks each.
                        g.faults.archers = Integer.getInteger("archers", 0);
                        g.faults.seesBalls = a.length < 8 || !a[7].equals("blind");
                        if (a.length > 7 && a[7].equals("stops")) {
                            g.faults.stall = 1 / 1200.0;
                            g.faults.farBack = true;
                            g.faults.loseGlide = 0.5;
                        }
                        if (a.length > 7 && a[7].equals("skull")) g.skullAt = 200;
                        g.totems = 4;
                        g.enchanted = 64;
                        g.apples = 0;
                        total.add(g, NetherSim.fly(g), seed, name);
                    } catch (Throwable e) {
                        e.printStackTrace(System.out);
                    }
                });
            }
            pool.shutdown();
            pool.awaitTermination(1, TimeUnit.HOURS);
        }
        total.show("ghasts " + a[5] + ", withers " + a[6] + (a.length > 7 ? " " + a[7] : ""));
    }
}
