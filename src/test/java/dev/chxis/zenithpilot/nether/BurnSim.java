package dev.chxis.zenithpilot.nether;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

/**
 * In the air it burns for 15 seconds, as after lava at a portal, and in most flights a fireball hits it meanwhile, run by hand:
 * folder of strips, which ones, flights for each, first seed, ordinary golden apples it has.
 */
public final class BurnSim {
    public static void main(String[] a) throws Exception {
        List<Path> files;
        try (var all = Files.list(Path.of(a[0]))) {
            files = all.filter(f -> f.toString().endsWith(".strip") && (a[1].equals("all") || List.of(a[1].split(",")).stream().anyMatch(n -> f.getFileName().toString().startsWith(n)))).sorted().toList();
        }
        // From 16 health and more, below that, and below that with a fireball too.
        String[] names = {"from 16 to 20", "from 11 to 16", "from 16, fireball", "from 11, fireball"};
        int[][] n = new int[4][8];
        double[] least = {20, 20, 20, 20}, sum = new double[4];
        for (Path file : files) {
            Terrain land = Terrain.read(file).findRoom();
            for (int k = 0; k < Integer.parseInt(a[2]); k++) {
                long seed = Long.parseLong(a[3]) + k;
                FakeGame g = NetherSim.game(land, "normal", seed, new RouteSearch(), 1500, 4000);
                if (g == null) continue;
                Random r = new Random(seed * 17);
                g.ping = 2 + r.nextInt(5);
                g.faults.eatsLonger = 6;
                g.faults.eatFails = 0.02;
                g.apples = Integer.parseInt(a[4]);
                g.enchanted = 64;
                int when = 100 + r.nextInt(200);
                while (g.t < when && g.tick()) { }
                boolean hurt = r.nextBoolean(), ball = r.nextInt(3) > 0;
                g.health = hurt ? 11 + r.nextDouble() * 5 : 16 + r.nextDouble() * 4;
                g.food = 18 + r.nextInt(3);
                g.saturation = r.nextInt(6);
                g.fireTicks = 300;
                g.least = g.health;
                int hits = when + 20 + r.nextInt(260);
                while (g.t < when + 600 && g.tick()) if (ball && g.t == hits) g.hurt(5, "a fireball");
                int row = (ball ? 2 : 0) + (hurt ? 1 : 0);
                n[row][0]++;
                if (g.dead) n[row][1]++;
                if (g.pops > 0) n[row][2]++;
                if (g.least < 10) n[row][3]++;
                if (g.least < 5) n[row][4]++;
                n[row][5] += g.ateEnchanted;
                n[row][6] += g.ateApples;
                n[row][7] += g.ateFood;
                least[row] = Math.min(least[row], g.least);
                sum[row] += g.least;
            }
        }
        for (int i = 0; i < 4; i++) System.out.printf("%-18s %4d | died %d, totem %d, below 10 %d, below 5 %d | lowest %.1f, mean of the lowest %.1f | enchanted %d, golden %d, food %d%n", names[i], n[i][0], n[i][1], n[i][2], n[i][3], n[i][4], least[i], sum[i] / Math.max(1, n[i][0]), n[i][5], n[i][6], n[i][7]);
    }
}
