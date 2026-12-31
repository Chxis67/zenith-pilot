package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Many flights through real nether, run by hand: folder of strips, which ones (a part of the name, or all), which faults,
 * kilometres for each strip, threads, first seed. "one" instead of a number of kilometres flies only that seed and shows it.
 */
public final class NetherSim {
    static FakeGame.Faults faults(String name) {
        var f = new FakeGame.Faults();
        switch (name) {
            case "normal" -> { }
            case "all" -> {
                f.pingFrom = 50;
                f.pingTo = 800;
                f.jitter = 4;
                f.viewFrom = 4;
                f.viewTo = 9;
                f.chunksFrom = 15;
                f.chunksTo = 100;
                f.drought = 1 / 1200.0;
                f.droughtSeconds = 15;
                f.never = 0.002;
                f.moveBack = 0.002;
                f.lateGlideOff = 0.2;
                f.dud = 0.15;
                f.burst = 0.15;
                f.fireball = 1 / 600.0;
                f.elytraBreaks = 1 / 6000.0;
                f.kick = 1 / 12000.0;
                f.startFalling = true;
                f.routeTicks = 20;
                f.stall = 1 / 2400.0;
                f.dudsInARow = 1 / 2400.0;
                f.stopRefused = 0.3;
                f.swapFails = 0.1;
                f.bundle = 20;
                f.eatsLonger = 12;
                f.eatFails = 0.05;
            }
            // About what the notes say of 2b2t, a bit worse.
            case "2b2t" -> {
                f.pingFrom = 80;
                f.pingTo = 180;
                f.jitter = 2;
                f.bundle = 4;
                f.eatsLonger = 6;
                f.eatFails = 0.02;
                f.viewFrom = 7;
                f.chunksFrom = 30;
                f.chunksTo = 60;
                f.drought = 1 / 12000.0;
                f.droughtSeconds = 10;
                f.never = 0.0002;
                f.moveBack = 1 / 6000.0;
                f.dud = 0.03;
                f.burst = 0.05;
                f.fireball = 1 / 4000.0;
                f.elytraBreaks = 1 / 200000.0;
                f.kick = 1 / 100000.0;
                f.stall = 1 / 12000.0;
                f.stopRefused = 0.3;
                f.startFalling = true;
                f.routeTicks = 8;
            }
            // Land nobody was at, which a slow server has to make first.
            case "newland" -> {
                f = faults("2b2t");
                f.viewTo = 10;
                f.chunksFrom = Double.parseDouble(System.getProperty("land", "6"));
                f.chunksTo = Double.parseDouble(System.getProperty("land", "20"));
            }
            // As on 2b2t, but now and then something hits hard.
            case "blows" -> {
                f = faults("2b2t");
                f.blow = 1 / 4000.0;
                f.poorly = true;
            }
            // Everything that has gone wrong lately at once: hangs of 2 to 20 s, move-backs, fireballs and a skull on top of land
            // that comes slowly.
            case "rough" -> {
                f = faults("newland");
                f.stall = 1 / 2400.0;
                f.longStalls = true;
                f.moveBack = 1 / 400.0;
                f.fireball = 1 / 600.0;
                f.skull = true;
                f.farBack = true;
            }
            // Rockets that fail in a row and move-backs all the time, for how much room there has to be below.
            case "duds" -> {
                f = faults("all");
                f.dudsInARow = 1 / 80.0;
                f.moveBack = 0.006;
                f.loseGlide = 0.6;
            }
            // As on 2b2t, but after a move-back the server doesn't let it glide for a while.
            case "refused" -> {
                f = faults("2b2t");
                f.moveBack = 1 / 1200.0;
                f.loseGlide = f.refuse = 1;
                f.refuseStays = Double.parseDouble(System.getProperty("stays", "0"));
            }
            case "slow" -> {
                f.chunksFrom = 10;
                f.chunksTo = 35;
                f.drought = 1 / 600.0;
                f.droughtSeconds = 30;
                f.never = 0.005;
            }
            case "backs" -> {
                f.pingFrom = 200;
                f.pingTo = 800;
                f.moveBack = 0.004;
                f.loseGlide = 0.6;
                f.lateGlideOff = 0.4;
            }
            default -> throw new IllegalArgumentException(name);
        }
        return f;
    }

    static final String[] PINGS = {"under 100 ms", "100 to 200 ms", "250 to 300 ms", "over 300 ms"};
    static int pingClass(int ticks) { return ticks < 2 ? 0 : ticks <= 4 ? 1 : ticks <= 6 ? 2 : 3; }

    /** A start in the open and a goal some way off, or null when this seed gives none. */
    static FakeGame game(Terrain land, String faults, long seed, RouteSearch search, double shortest, double longest) {
        FakeGame g = begin(land, faults, seed, search, shortest, longest);
        if (g != null && g.faults.skull) g.skullAt = 100 + (int) (seed * 7919 % 3000);
        if (g != null && Boolean.getBoolean("noTotems")) {
            g.totems = 0;
            g.totemInHand = false;
        }
        return g;
    }

    private static FakeGame begin(Terrain land, String faults, long seed, RouteSearch search, double shortest, double longest) {
        Random r = new Random(seed * 7919);
        if (NARROW) return narrow(land, faults, seed, search, shortest, longest, r);
        int wide = land.width * 16, along = land.length * 16;
        for (int tries = 0; tries < 2000; tries++) {
            double x = land.x * 16 + 40 + r.nextInt(wide - 80) + 0.5, z = land.z * 16 + 40 + r.nextInt(along - 80) + 0.5, y = 34 + r.nextInt(70);
            double gx = land.x * 16 + 40 + r.nextInt(wide - 80), gz = z + (r.nextBoolean() ? 1 : -1) * (shortest + r.nextDouble() * (longest - shortest));
            if (gz < land.z * 16 + 40 || gz > (land.z + land.length) * 16 - 40) continue;
            boolean open = true;
            for (int i = 0; i < 9 * 9 * 9 && open; i++) open = land.block((int) x + i % 9 - 4, (int) y + i / 9 % 9 - 4, (int) z + i / 81 - 4) == Terrain.AIR;
            double tolerance = 16 + r.nextInt(85);
            // Goals that can't be reached are only for trying out how it says so.
            if (open && land.inRoom(x, y, z) && land.reachable(gx, gz, tolerance - 5) != Boolean.getBoolean("unreachable")) return new FakeGame(land, faults(faults), seed, search, x, y, z, gx, gz, tolerance);
        }
        return null;
    }

    /** Starts standing in a cave high up, as after coming through a portal there, with a way out of it that is 3 blocks wide or more. */
    private static final boolean NARROW = Boolean.getBoolean("narrow");

    private static FakeGame narrow(Terrain land, String faults, long seed, RouteSearch search, double shortest, double longest, Random r) {
        int wide = land.width * 16, along = land.length * 16;
        for (int tries = 0; tries < 200_000; tries++) {
            int x = land.x * 16 + 40 + r.nextInt(wide - 80), z = land.z * 16 + 40 + r.nextInt(along - 80), y = 80 + r.nextInt(36);
            if (land.block(x, y - 1, z) != Terrain.SOLID || !cube(land, x, y + 1, z) || lavaNear(land, x, y, z)) continue;
            // In a cave: rock within 7 blocks to both sides, and above.
            if (!rock(land, x, y + 1, z, 1, 0, 0) || !rock(land, x, y + 1, z, -1, 0, 0) || !rock(land, x, y + 1, z, 0, 0, 1) && !rock(land, x, y + 1, z, 0, 0, -1) || !rock(land, x, y + 1, z, 0, 1, 0)) continue;
            double gx = land.x * 16 + 40 + r.nextInt(wide - 80), gz = z + (r.nextBoolean() ? 1 : -1) * (shortest + r.nextDouble() * (longest - shortest));
            if (gz < land.z * 16 + 40 || gz > (land.z + land.length) * 16 - 40) continue;
            double tolerance = 16 + r.nextInt(85);
            if (!land.reachable(gx, gz, tolerance - 5) || !leadsOut(land, x, y + 1, z)) continue;
            var g = new FakeGame(land, faults(faults), seed, search, x + 0.5, y, z + 0.5, gx, gz, tolerance);
            g.gliding = false;
            g.onGround = true;
            return g;
        }
        return null;
    }

    /** Where lava already runs down on us at the start there is nothing to choose. */
    private static boolean lavaNear(Terrain land, int x, int y, int z) {
        for (int i = 0; i < 9 * 9; i++) for (int up = -3; up < 12; up++) if (land.block(x + i % 9 - 4, y + up, z + i / 9 - 4) == Terrain.LAVA) return true;
        return false;
    }

    private static boolean rock(Terrain land, int x, int y, int z, int dx, int dy, int dz) {
        for (int i = 1; i <= 7; i++) if (land.block(x + dx * i, y + dy * i, z + dz * i) == Terrain.SOLID) return true;
        return false;
    }

    /** Whether there is nothing in 3 by 3 by 3 blocks. */
    private static boolean cube(Terrain land, int x, int y, int z) {
        for (int i = 0; i < 27; i++) if (land.block(x + i % 3 - 1, y + i / 3 % 3 - 1, z + i / 9 - 1) != Terrain.AIR) return false;
        return true;
    }

    private static boolean leadsOut(Terrain land, int x, int y, int z) {
        var been = new java.util.HashSet<Long>();
        var next = new java.util.ArrayDeque<int[]>();
        next.add(new int[]{x, y, z});
        while (!next.isEmpty() && been.size() < 30_000) {
            int[] p = next.poll();
            if (!been.add((long) (p[0] & 0xFFFFF) << 40 | (long) (p[2] & 0xFFFFF) << 16 | p[1]) || p[1] < 34 || p[1] > 121 || !cube(land, p[0], p[1], p[2])) continue;
            if (land.inRoom(p[0], p[1], p[2])) return true;
            for (int k = 0; k < 6; k++) next.add(new int[]{p[0] + (k == 0 ? 1 : k == 1 ? -1 : 0), p[1] + (k == 2 ? 1 : k == 3 ? -1 : 0), p[2] + (k == 4 ? 1 : k == 5 ? -1 : 0)});
        }
        return false;
    }

    private static final class Sum {
        long wide, wideRockets, hung, hungRockets, waited, waitRockets;
        final long[] lowOver = new long[3];
        long flips;
        int atStart, mostTurns;
        int longestWide, wides, longestHang, hangs, mostAMinute;
        final List<Integer> aMinute = new ArrayList<>();
        double net, flown, damage, least = 20, seconds;
        int pages, flights, arrived, dead, gaveUp, late, still, touches, soft, landings, lava, ran, lavaTicks, rockets, worn, backs, own, holds, stops, waits, noOut, rejoins, shots, ballHits, walls, hardWalls, pops, popped, wentOn, food, apples, enchanted;
        long ticks, nanos, worst, searches, searchNanos, worstSearch;
        final double[] in = new double[Terrain.BIOMES.length];
        double worstWall;
        final int[] touchesIn = new int[Terrain.BIOMES.length];
        final Map<String, Integer> why = new TreeMap<>(), after = new TreeMap<>(), left = new TreeMap<>(), did = new TreeMap<>(), usedWhile = new TreeMap<>();
        final List<Integer> search = new ArrayList<>(), tick = new ArrayList<>();

        final double[][] byPing = new double[4][9];

        synchronized void add(FakeGame g, double net, boolean late) {
            flights++;
            this.net += net;
            double[] of = byPing[pingClass(g.ping)];
            of[0]++; of[1] += g.flown; of[2] += g.dead ? 1 : 0; of[3] += g.lavaTouches; of[4] += g.walls; of[5] += g.hardWalls; of[6] = Math.max(of[6], g.worstWall); of[7] += g.touches; of[8] += g.landings;
            flown += g.flown;
            damage += g.damage;
            least = Math.min(least, g.least);
            if (g.dead) dead++;
            else if (g.flight.arrived()) arrived++;
            else if (late) this.late++;
            else gaveUp++;
            if (g.end != null) why.merge(g.end.replaceAll("[0-9]+", "#"), 1, Integer::sum);
            g.left.forEach((k, v) -> left.merge(k, v, Integer::sum));
            still += g.stoodStill;
            touches += g.touches;
            walls += g.walls;
            hardWalls += g.hardWalls;
            worstWall = Math.max(worstWall, g.worstWall);
            soft += g.softTouches;
            landings += g.landings;
            lava += g.lavaTouches;
            ran += g.ranTouches;
            lavaTicks += g.lavaTicks;
            rockets += g.usedRockets;
            for (int i = 0; i < 3; i++) lowOver[i] += g.lowOver[i];
            flips += g.flips;
            mostTurns = Math.max(mostTurns, g.mostTurns);
            if (g.lavaAtStart) atStart++;
            worn += g.wornOff;
            backs += g.backs;
            own += g.ownBacks;
            holds += g.holds;
            stops += g.stops;
            waits += g.waits;
            noOut += g.noWayOut;
            rejoins += g.rejoins;
            shots += g.shots;
            ballHits += g.ballHits;
            pops += g.pops;
            hung += g.hungTicks;
            wide += g.wideTicks;
            wideRockets += g.wideUsed;
            longestWide = Math.max(longestWide, g.longestWide);
            if (g.wideTicks > 0) wides++;
            hungRockets += g.hungRockets;
            waited += g.waitTicks;
            waitRockets += g.waitRockets;
            longestHang = Math.max(longestHang, g.longestHang);
            if (g.hungTicks > 0) hangs++;
            mostAMinute = Math.max(mostAMinute, g.mostAMinute);
            aMinute.add(g.mostAMinute);
            if (g.pops > 0) popped++;
            // Flown for a minute after a totem went off.
            if (g.pops > 0 && g.t - g.firstPop > 1200) {
                wentOn++;
                after.merge(g.dead ? "died" : g.end == null ? "arrived" : g.end.replaceAll("[0-9]+", "#"), 1, Integer::sum);
            }
            food += g.ateFood;
            apples += g.ateApples;
            enchanted += g.ateEnchanted;
            ticks += g.t;
            nanos += g.nanos;
            worst = Math.max(worst, g.worstNanos);
            searches += g.searches;
            searchNanos += g.searchNanos;
            worstSearch = Math.max(worstSearch, g.worstSearch);
            g.did.forEach((k, v) -> did.merge(k.replaceAll("[0-9]+", "#"), v, Integer::sum));
            g.usedWhile.forEach((k, v) -> usedWhile.merge(k.replaceAll("[0-9]+", "#"), v, Integer::sum));
            for (int i = 0; i < in.length; i++) {
                in[i] += g.flownIn[i];
                touchesIn[i] += g.touchesIn[i];
            }
            if (search.size() < 400_000) search.addAll(g.searchMicros);
            if (tick.size() < 400_000) tick.addAll(g.tickMicros);
        }

        synchronized void add(Sum o) {
            for (int i = 0; i < 3; i++) lowOver[i] += o.lowOver[i];
            flips += o.flips;
            atStart += o.atStart;
            mostTurns = Math.max(mostTurns, o.mostTurns);
            wide += o.wide; wideRockets += o.wideRockets; longestWide = Math.max(longestWide, o.longestWide); wides += o.wides; hung += o.hung; hungRockets += o.hungRockets; waited += o.waited; waitRockets += o.waitRockets; longestHang = Math.max(longestHang, o.longestHang); hangs += o.hangs; mostAMinute = Math.max(mostAMinute, o.mostAMinute); aMinute.addAll(o.aMinute);
            pages = Math.max(pages, o.pages); net += o.net; flown += o.flown; damage += o.damage; least = Math.min(least, o.least); flights += o.flights; arrived += o.arrived; dead += o.dead; gaveUp += o.gaveUp; late += o.late; still += o.still;
            for (int i = 0; i < byPing.length; i++) for (int j = 0; j < 9; j++) byPing[i][j] = j == 6 ? Math.max(byPing[i][j], o.byPing[i][j]) : byPing[i][j] + o.byPing[i][j];
            walls += o.walls; hardWalls += o.hardWalls; worstWall = Math.max(worstWall, o.worstWall); touches += o.touches; soft += o.soft; landings += o.landings; lava += o.lava; ran += o.ran; lavaTicks += o.lavaTicks; rockets += o.rockets; worn += o.worn; backs += o.backs; own += o.own; holds += o.holds; stops += o.stops; waits += o.waits;
            noOut += o.noOut; rejoins += o.rejoins; shots += o.shots; ballHits += o.ballHits; pops += o.pops; popped += o.popped; wentOn += o.wentOn; food += o.food; apples += o.apples; enchanted += o.enchanted;
            o.after.forEach((k, v) -> after.merge(k, v, Integer::sum)); ticks += o.ticks; nanos += o.nanos; worst = Math.max(worst, o.worst); searches += o.searches; searchNanos += o.searchNanos; worstSearch = Math.max(worstSearch, o.worstSearch);
            for (int i = 0; i < in.length; i++) {
                in[i] += o.in[i];
                touchesIn[i] += o.touchesIn[i];
            }
            o.did.forEach((k, v) -> did.merge(k, v, Integer::sum));
            o.usedWhile.forEach((k, v) -> usedWhile.merge(k, v, Integer::sum));
            o.why.forEach((k, v) -> why.merge(k, v, Integer::sum));
            o.left.forEach((k, v) -> left.merge(k, v, Integer::sum));
            if (search.size() < 400_000) search.addAll(o.search);
            if (tick.size() < 400_000) tick.addAll(o.tick);
        }

        private static String spread(List<Integer> micros) {
            if (micros.isEmpty()) return "-";
            Collections.sort(micros);
            return String.format("middle %.2f, 99%% %.2f, 99.9%% %.2f", micros.get(micros.size() / 2) / 1e3, micros.get((int) (micros.size() * 0.99)) / 1e3, micros.get((int) (micros.size() * 0.999)) / 1e3);
        }

        void show(String name) {
            double km = flown / 1000;
            System.out.printf("%s: %d flights, %.0f km flown (%.0f km as the crow flies) at %.1f blocks/s | arrived %d, DEAD %d, gave up %d, too late %d, stood still %d%n", name, flights, km, net / 1000, flown / ticks * 20, arrived, dead, gaveUp, late, still);
            System.out.printf("   hurt at a wall: %.2f per 1000 km (%d), more than 3 of it %d, the worst %.1f%n", walls / km * 1000, walls, hardWalls, worstWall);
            for (int i = 0; i < byPing.length; i++) if (byPing[i][0] > 0) System.out.printf("   ping %s: %.0f flights, %.0f km, dead %.0f, lava %.0f, walls %.0f, over 3 %.0f, worst %.1f, touches %.0f, landed %.0f%n", PINGS[i], byPing[i][0], byPing[i][1] / 1000, byPing[i][2], byPing[i][3], byPing[i][4], byPing[i][5], byPing[i][6], byPing[i][7], byPing[i][8]);
            System.out.printf("   per 1000 km: touches %.2f (%d), soft %.2f, landed %.2f, lava %.2f (%d, %d of it running, %d ticks), damage %.1f | lowest health %.0f%n", touches / km * 1000, touches, soft / km * 1000, landings / km * 1000, lava / km * 1000, lava, ran, lavaTicks, damage / km * 1000, least);
            System.out.printf("   per 1000 blocks: %.1f rockets, %.1f elytra | moved back %d (own fault %d), joined again %d, fireballs %d, hits %d | waiting %.2f%%, held %.2f%%, stopped in the air %d times, no way out %.3f%% of ticks%n", rockets / km, worn / km, backs, own, rejoins, shots, ballHits, 100.0 * waits / ticks, 100.0 * holds / ticks, stops, 100.0 * noOut / ticks);
            System.out.printf("   ms a tick: mean %.3f, %s, worst %.1f | ms a search: mean %.2f, %s, worst %.1f, most pages %d%n", nanos / 1e6 / ticks, spread(tick), worst / 1e6, searchNanos / 1e6 / Math.max(1, searches), spread(search), worstSearch / 1e6, pages);
            System.out.printf("   eaten per 1000 blocks: food %.4f (%d), golden apples %.4f (%d), enchanted %.4f (%d) | totems used %d in %d flights, %d of them went on: %s%n", food / km, food, apples / km, apples, enchanted / km, enchanted, pops, popped, wentOn, after);
            Collections.sort(aMinute);
            System.out.printf("   within 10 blocks: on its way %.0f s in %d flights, the longest %.0f s, %d rockets | waiting %.0f s, %d rockets | most rockets in a minute: middle %d, 95%% %d, most %d%n", hung / 20.0, hangs, longestHang / 20.0, hungRockets, waited / 20.0, waitRockets, aMinute.get(aMinute.size() / 2), aMinute.get((int) (aMinute.size() * 0.95)), mostAMinute);
            System.out.printf("   within 40 blocks for over 30 s, whatever for: %.0f s in %d flights, the longest %.0f s, %d rockets%n", wide / 20.0, wides, longestWide / 20.0, wideRockets);
            System.out.printf("   over the lava sea: %.2f s within 3 blocks, %.2f within 6, %.2f within 10 per 1000 blocks | lava at the start %d | turned around in %.2f%% of ticks, at most %d turns a second%n", lowOver[0] / 20.0 / km, lowOver[1] / 20.0 / km, lowOver[2] / 20.0 / km, atStart, 100.0 * flips / ticks, mostTurns);
            System.out.printf("   logged out to join again: %s%n", left);
            StringBuilder s = new StringBuilder("   km in");
            for (int i = 0; i < in.length; i++) if (in[i] > 0) s.append(String.format(" %s %.0f (%d touches)", Terrain.BIOMES[i], in[i] / 1000, touchesIn[i]));
            System.out.println(s);
            System.out.printf("   per 1000 blocks nearer to the goal: %.1f rockets, %.0f s |", rockets / net * 1000, ticks / 20.0 / net * 1000);
            did.forEach((k, v) -> { if (v > ticks / 200) System.out.printf(" %s %.0f%% with %.1f rockets a minute,", k, 100.0 * v / ticks, usedWhile.getOrDefault(k, 0) * 1200.0 / v); });
            System.out.println();
            if (!why.isEmpty()) System.out.println("   ended: " + why);
        }
    }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        long first = Long.parseLong(a[5]);
        int threads = Integer.parseInt(a[4]);
        double shortest = Double.parseDouble(System.getProperty("shortest", "1500")), longest = Double.parseDouble(System.getProperty("longest", "7000"));
        boolean trace = Boolean.getBoolean("trace");
        Sum total = new Sum();
        for (Path file : files) {
            Terrain land = Terrain.read(file);
            int times = Integer.getInteger("springs", 1);
            if (times > 1) System.out.printf("%s: %.2f more springs a chunk%n", file.getFileName(), land.moreSprings(times) / (double) (land.width * land.length));
            land.findRoom();
            String name = file.getFileName().toString().replace(".strip", "");
            if (a[3].equals("one")) {
                one(land, a[2], first, shortest, longest);
                continue;
            }
            double km = Double.parseDouble(a[3]);
            Sum sum = new Sum();
            long[] next = {first};
            var pool = Executors.newFixedThreadPool(threads, r -> {
                Thread t = new Thread(r);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
            for (int i = 0; i < threads; i++) pool.submit(() -> {
                RouteSearch search = new RouteSearch();
                while (true) {
                    synchronized (sum) { sum.pages = Math.max(sum.pages, search.most); }
                    long seed;
                    synchronized (next) {
                        synchronized (sum) { if (sum.flown >= km * 1000) return; }
                        seed = next[0]++;
                    }
                    try {
                        FakeGame g = game(land, a[2], seed, search, shortest, longest);
                        if (g == null) continue;
                        g.keepLog = trace;
                        g.name = name + " seed " + seed;
                        double x = g.x, z = g.z;
                        boolean late = fly(g);
                        if (g.dead || g.hardWalls > 0 || g.touches > 0 || g.lavaTicks > 0 || g.pops > 0 || late || g.landings > 3 || g.ownBacks > 0 || g.stoodStill > 0 || g.hungTicks > 0 || g.wideTicks > 0 || !g.flight.arrived())
                            synchronized (System.out) { System.out.printf("   . %s seed %d: %s, touches %d, lava ticks %d, health %.0f, t %d, at %.0f %.0f %.0f, left %.0f, landed %d, own backs %d, totems %d, hung %d s with %d rockets, %d s in 40 blocks with %d%s%n", name, seed, g.end != null ? g.end : late ? "TOO LATE " + g.flight.doing() : "arrived", g.touches, g.lavaTicks, g.least, g.t, g.x, g.y, g.z, g.flight.left(g.x, g.z), g.landings, g.ownBacks, g.pops, g.hungTicks / 20, g.hungRockets, g.wideTicks / 20, g.wideUsed, g.stoodStill > 0 ? ", stood still" : ""); }
                        sum.add(g, Math.hypot(g.x - x, g.z - z), late);
                    } catch (Throwable e) {
                        synchronized (System.out) { System.out.println("   . " + name + " seed " + seed + " BROKE"); e.printStackTrace(System.out); }
                    }
                }
            });
            pool.shutdown();
            pool.awaitTermination(10, TimeUnit.HOURS);
            sum.show(name + " " + a[2]);
            total.add(sum);
        }
        if (files.size() > 1 && total.flights > 0) total.show("TOTAL " + a[2]);
    }

    /** Returns whether it took far too long. After arriving it still has to circle for a while. */
    static boolean fly(FakeGame g) {
        int most = 20 * 3600, circled = 0;
        while (g.t < most) {
            if (g.t > 0 && g.t % 15000 == 0) System.out.printf("   . still flying after %d ticks: %s, at %.0f %.0f %.0f, left %.0f, %d searches%n", g.t, g.name, g.x, g.y, g.z, g.flight.left(g.x, g.z), g.searches);
            if (!g.tick()) return false;
            if (g.flight.arrived() && ++circled > FakeGame.CIRCLES) return false;
        }
        return true;
    }

    private static void one(Terrain land, String faults, long seed, double shortest, double longest) {
        FakeGame g = game(land, faults, seed, new RouteSearch(), shortest, longest);
        g.keepLog = true;
        int touches = 0, circled = 0, lava = 0, rejoins = 0;
        int from = Integer.getInteger("from", -1), to = Integer.getInteger("to", -1);
        while (g.t < 20 * 3600) {
            boolean on = g.tick();
            if (g.t >= from && g.t <= to) System.out.println(g.log.peekLast());
            if (from < 0 && g.t % 200 == 0) {
                double[][] way = g.flight.way();
                System.out.println(g.log.peekLast() + String.format(" left %.0f ", g.flight.left(g.x, g.z)) + (way.length > 0 ? java.util.Arrays.toString(way[way.length - 1]) + (g.land.ready(way[way.length - 1][0], way[way.length - 1][2]) ? " seen" : "") : ""));
            }
            if (from < 0 && (g.touches + g.softTouches > touches || g.lavaTicks > 0 && lava == 0)) {
                System.out.println("---- " + (g.touches + g.softTouches > touches ? "touch" : "lava"));
                g.log.forEach(System.out::println);
                System.out.println("----");
                touches = g.touches + g.softTouches;
                lava = g.lavaTicks;
            }
            if (g.rejoins > rejoins) System.out.println("joined again: " + g.how);
            rejoins = g.rejoins;
            if (!on || g.flight.arrived() && ++circled > FakeGame.CIRCLES) break;
        }
        System.out.println("END " + g.end + " t " + g.t);
    }
}
