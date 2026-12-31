package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Circles for minutes at goals close under the roof, as while someone looks for a place to land or to build, run by hand:
 * folder of strips, which ones ("made" for made-up rooms only), flights for each kind, first seed.
 */
public final class CircleSim {
    private static final int LONG = 2400;

    /** A flat roof with this much room below it, or caves as wide as that. */
    static Terrain under(int high, int wide) {
        return Terrain.made(14, 14, (x, y, z) -> y >= 126 || y < 126 - high || x < 8 || z < 8 || x > 215 || z > 215
            || wide > 0 && x % (wide + 6) >= wide && z % (wide + 6) >= wide ? Terrain.SOLID : Terrain.AIR);
    }

    /** What came of circling: ticks, those pressed against something, the longest time of that, those without a way out and the longest of those. */
    static final class Sum {
        int flights, ticks, pressed, longest, none, noneLongest, rockets, turned, dead, stuck, left;

        void add(FakeGame g, int quiet) {
            int most = 20 * 300, arrivedAt = -1, press = 0, no = 0, used = 0, flips = 0;
            while (g.t < most && (arrivedAt < 0 || g.t < arrivedAt + LONG)) {
                if (arrivedAt >= 0) g.flight.quiet(quiet == 1 || quiet == 2 && g.t / 40 % 2 == 1);
                if (!g.tick()) break;
                if (arrivedAt < 0) {
                    if (!g.flight.arrived()) continue;
                    arrivedAt = g.t;
                    used = g.usedRockets;
                    flips = g.flips;
                }
                ticks++;
                boolean touches = !g.land.clear(g.x, g.y, g.z, 0.02), none = !g.flight.wayOut();
                press = touches ? press + 1 : 0;
                no = none ? no + 1 : 0;
                if (touches) pressed++;
                if (none) this.none++;
                if (press == 60) stuck++;
                longest = Math.max(longest, press);
                noneLongest = Math.max(noneLongest, no);
            }
            if (arrivedAt < 0) return;
            flights++;
            if (g.dead) dead++;
            else if (g.end != null) left++;
            rockets += g.usedRockets - used;
            turned += g.flips - flips;
        }

        void show(String name) {
            if (ticks > 0) System.out.printf("%-26s %4d | pressed %5.2f%%, longest %4d, over 3 s %3d times | no way out %5.2f%%, longest %4d | %4.1f rockets a minute, turned round %.2f%% | dead %d, ended %d%n", name, flights,
                100.0 * pressed / ticks, longest, stuck, 100.0 * none / ticks, noneLongest, rockets * 1200.0 / ticks, 100.0 * turned / ticks, dead, left);
        }
    }

    static FakeGame game(Terrain land, String faults, int ping, long seed, RouteSearch search, boolean real) {
        Random r = new Random(seed * 7919);
        for (int i = 0; i < 100_000; i++) {
            double x = land.x * 16 + 40 + r.nextInt(land.width * 16 - 80) + 0.5, z = land.z * 16 + 40 + r.nextInt(land.length * 16 - 80) + 0.5, y = real ? 105 + r.nextInt(18) : 126 - 4;
            double turn = r.nextDouble() * 7, far = 40 + r.nextInt(50), gx = x + Math.cos(turn) * far, gz = z + Math.sin(turn) * far, near = 6 + r.nextInt(20);
            if (gx < land.x * 16 + 40 || gz < land.z * 16 + 40 || gx > land.x * 16 + land.width * 16 - 40 || gz > land.z * 16 + land.length * 16 - 40) continue;
            if (!land.inRoom(x, y, z) || !land.reachable(gx, gz, near)) continue;
            FakeGame g = new FakeGame(land, NetherSim.faults(faults), seed, search, x, y, z, gx, gz, near);
            // Real land: only up there, where the roof is.
            if (real) g.flight.between(100, 124);
            if (ping > 0) g.ping = ping;
            return g;
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        int each = Integer.parseInt(a[2]);
        long first = Long.parseLong(a[3]);
        String faults = System.getProperty("faults", "normal");
        RouteSearch search = new RouteSearch();
        Sum all = new Sum();
        List<Object[]> lands = new ArrayList<>();
        for (int[] k : new int[][]{{56, 0}, {20, 0}, {8, 0}, {20, 10}, {12, 6}, {8, 5}}) lands.add(new Object[]{k[0] + " high" + (k[1] > 0 ? ", caves " + k[1] : ", open"), under(k[0], k[1]).findRoom(), false});
        if (!a[1].equals("made")) try (var s = Files.list(Path.of(a[0]))) {
            for (Path f : s.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList()) lands.add(new Object[]{f.getFileName().toString().replace(".strip", ""), f, true});
        }
        for (Object[] l : lands) {
            Terrain land = l[1] instanceof Path p ? Terrain.read(p).findRoom() : (Terrain) l[1];
            for (int quiet = 0; quiet < 3; quiet++) {
                Sum sum = new Sum();
                for (int k = 0; k < each; k++) {
                    FakeGame g = game(land, faults, new int[]{1, 4, 10}[k % 3], first + k, search, (boolean) l[2]);
                    if (g == null) continue;
                    sum.add(g, quiet);
                }
                sum.show(l[0] + new String[]{"", ", quiet", ", by turns"}[quiet]);
                all.flights += sum.flights;
                all.ticks += sum.ticks;
                all.pressed += sum.pressed;
                all.longest = Math.max(all.longest, sum.longest);
                all.none += sum.none;
                all.noneLongest = Math.max(all.noneLongest, sum.noneLongest);
                all.rockets += sum.rockets;
                all.turned += sum.turned;
                all.dead += sum.dead;
                all.stuck += sum.stuck;
                all.left += sum.left;
            }
        }
        all.show("ALL");
    }
}
