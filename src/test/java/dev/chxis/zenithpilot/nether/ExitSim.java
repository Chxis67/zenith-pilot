package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Takes off beside a portal the game made high up in the nether, run by hand: folder of strips, which ones, how many for each,
 * first seed. The portal comes to the nearest place with room for its frame, as in the game, and stands in the way itself.
 */
public final class ExitSim {
    /** Blocks around the wanted place the game looks at, how high the portal has to be, and how far away counts as out. */
    private static final int AROUND = 16, HIGH = 100, OUT = 48, MOST = 4800;

    private record Exit(Terrain land, double x, double y, double z) { }

    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        int each = Integer.parseInt(a[2]), n = 0, out = 0, said = 0, never = 0, dead = 0, inTheAir = 0;
        long first = Long.parseLong(a[3]);
        double least = 20, worst = 0;
        int walls = 0, hard = 0;
        double[][] byPing = new double[4][7];
        // Of those that get out and of the others: ticks, rockets, touches and health lost.
        double[][] sum = new double[2][4];
        List<Integer> outAfter = new ArrayList<>(), saidAfter = new ArrayList<>();
        Map<String, Integer> why = new TreeMap<>();
        var threads = java.util.concurrent.Executors.newFixedThreadPool(Integer.getInteger("threads", 5));
        String faults = System.getProperty("faults", "normal");
        for (Path file : files) {
            Terrain land = Terrain.read(file).findRoom();
            var flown = new ArrayList<java.util.concurrent.Future<Flown>>();
            for (long seed = first; seed < first + each; seed++) {
                long s = seed;
                flown.add(threads.submit(() -> fly(land, s, faults)));
            }
            for (int i = 0; i < flown.size(); i++) {
                Flown f = flown.get(i).get();
                if (f == null) continue;
                long seed = first + i;
                Exit e = f.e;
                var g = f.g;
                boolean there = f.there;
                n++;
                if (g.dead) dead++;
                if (there) out++;
                else if (g.end != null) said++;
                else never++;
                if (!there && !g.onGround) inTheAir++;
                int which = there ? 0 : 1;
                (there ? outAfter : saidAfter).add(g.t);
                sum[which][0] += g.t;
                sum[which][1] += g.usedRockets;
                sum[which][2] += g.touches;
                sum[which][3] += g.damage;
                walls += g.walls;
                double[] of = byPing[NetherSim.pingClass(g.ping)];
                of[0]++; of[1] += there ? 1 : 0; of[2] += g.dead ? 1 : 0; of[3] += g.walls; of[4] += g.hardWalls; of[5] = Math.max(of[5], g.worstWall); of[6] += g.lavaTouches;
                hard += g.hardWalls;
                worst = Math.max(worst, g.worstWall);
                least = Math.min(least, g.least);
                if (!there) why.merge(g.end == null ? "NOTHING" : g.end.replaceAll("[0-9]+", "#").replaceAll("to the [a-z-]+", "to the ?"), 1, Integer::sum);
                if (Boolean.getBoolean("list")) System.out.printf("%s seed %d at %.1f %.0f %.1f %s after %d ticks, %d rockets, %d touches, %.1f lost, lava " + g.lavaTouches + (g.lavaAtStart ? " at the start" : "") + ", walls " + g.walls + " " + String.format(java.util.Locale.ROOT, "%.1f", g.worstWall) + ", ends %.1f %.1f %.1f %s | %s%n", file.getFileName(), seed, e.x, e.y, e.z, there ? "OUT" : "STAYS", g.t, g.usedRockets, g.touches, g.damage, g.x, g.y, g.z, g.onGround ? "standing" : "in the air", g.end);
            }
        }
        System.out.printf("%d starts: %d out, %d said so, %d neither, %d dead, not out and in the air %d, lowest health %.1f%n", n, out, said, never, dead, inTheAir, least);
        System.out.printf("  hurt at a wall %d times, %d of them more than 3, the worst %.1f%n", walls, hard, worst);
        for (int i = 0; i < 4; i++) if (byPing[i][0] > 0) System.out.printf("  ping %s: %.0f starts, %.0f out, %.0f dead, walls %.0f, over 3 %.0f, worst %.1f, lava %.0f%n", NetherSim.PINGS[i], byPing[i][0], byPing[i][1], byPing[i][2], byPing[i][3], byPing[i][4], byPing[i][5], byPing[i][6]);
        show("out", out, sum[0], outAfter);
        show("not out", n - out, sum[1], saidAfter);
        System.out.println(why);
        threads.shutdown();
    }

    private record Flown(Exit e, FakeGame g, boolean there) { }

    private static Flown fly(Terrain land, long seed, String faults) {
        Random r = new Random(seed * 7919);
        Exit e = null;
        for (int tries = 0; tries < 500 && e == null; tries++) e = exit(land, land.x * 16 + 60 + r.nextInt(land.width * 16 - 120), land.z * 16 + 60 + r.nextInt(land.length * 16 - 120), r);
        if (e == null) return null;
        double gx, gz;
        do {
            gx = land.x * 16 + 40 + r.nextInt(land.width * 16 - 80);
            gz = land.z * 16 + 40 + r.nextInt(land.length * 16 - 80);
        } while (Math.hypot(gx - e.x, gz - e.z) < 400 || !land.reachable(gx, gz, 25));
        // Behind a real portal there is only the land of the first seconds, and more comes at 10 chunks a second.
        double fresh = Double.parseDouble(System.getProperty("fresh", "-1"));
        var f = NetherSim.faults(faults);
        if (fresh >= 0) {
            f.startFalling = true;
            f.chunksFrom = f.chunksTo = 10;
        }
        var g = new FakeGame(e.land, f, seed, new RouteSearch(), e.x, e.y, e.z, gx, gz, 30);
        if (fresh >= 0) g.stood((int) (fresh * 20 * r.nextDouble()));
        g.gliding = false;
        g.onGround = true;
        if (faults.equals("normal")) g.ping = 2 + (int) (seed % 3);
        boolean there = false;
        g.keepLog = Long.getLong("trace", -1) == seed;
        while (g.t < MOST && !there && g.tick()) {
            there = Math.hypot(g.x - e.x, g.z - e.z) > OUT || e.y - g.y > OUT;
            while (g.keepLog && !g.log.isEmpty()) System.out.println(g.log.poll());
        }
        return new Flown(e, g, there);
    }

    private static void show(String name, int n, double[] sum, List<Integer> after) {
        if (n == 0) return;
        after.sort(null);
        System.out.printf("  %-8s %4d | ticks half %d, 9 of 10 %d, most %d | each %.1f rockets, %.2f touches, %.2f health lost%n", name, n, after.get(n / 2), after.get(n * 9 / 10), after.get(n - 1), sum[1] / n, sum[2] / n, sum[3] / n);
    }

    /** The nearest place to one right under the roof where the frame has floor and air, best with that also before and behind it. */
    private static Exit exit(Terrain land, int px, int pz, Random r) {
        int py = 90 + r.nextInt(38);
        boolean along = r.nextBoolean();
        int[] best = null;
        double near = 1e9;
        boolean wide = false;
        for (int x = px - AROUND; x <= px + AROUND; x++) for (int z = pz - AROUND; z <= pz + AROUND; z++) for (int y = 122; y > 4; y--) {
            double d = (x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz);
            if (wide && d >= near || land.block(x, y, z) != Terrain.AIR || land.block(x, y - 1, z) != Terrain.SOLID || !hosts(land, x, y, z, along, 0)) continue;
            boolean deep = hosts(land, x, y, z, along, 1) && hosts(land, x, y, z, along, -1);
            if (deep == wide && d >= near || wide && !deep) continue;
            wide = deep;
            near = d;
            best = new int[]{x, y, z};
        }
        if (best == null || best[1] < HIGH) return null;
        int bx = best[0], by = best[1], bz = best[2];
        Terrain with = land.with(bx - 1, bz - 1, bx + 2, bz + 2, (x, y, z) -> {
            int i = along ? x - bx : z - bz, k = along ? z - bz : x - bx, j = y - by;
            if (k != 0 || i < -1 || i > 2 || j < -1 || j > 3) return land.block(x, y, z);
            return i < 0 || i > 1 || j < 0 || j > 2 ? Terrain.SOLID : Terrain.SOFT;
        });
        // It steps out where there is room to stand, on either side.
        List<double[]> stand = new ArrayList<>();
        for (int far = 1; far <= 2 && stand.isEmpty(); far++) for (int side = -far; side <= far; side += 2 * far) for (int i = 0; i < 2; i++) for (int y = by - 1; y <= by + 1; y++) {
            int x = along ? bx + i : bx + side, z = along ? bz + side : bz + i;
            if (with.block(x, y - 1, z) == Terrain.SOLID && with.block(x, y, z) == Terrain.AIR && with.block(x, y + 1, z) == Terrain.AIR) stand.add(new double[]{x + 0.5, y, z + 0.5});
        }
        if (stand.isEmpty()) return null;
        double[] at = stand.get(r.nextInt(stand.size()));
        return new Exit(with, at[0], at[1], at[2]);
    }

    private static boolean hosts(Terrain land, int x, int y, int z, boolean along, int deep) {
        for (int i = -1; i < 3; i++) for (int j = -1; j < 4; j++) {
            int kind = land.block(along ? x + i : x + deep, y + j, along ? z + deep : z + i);
            if (j < 0 ? kind != Terrain.SOLID : kind != Terrain.AIR && kind != Terrain.SOFT) return false;
        }
        return true;
    }
}
