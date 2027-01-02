package dev.chxis.zenithpilot.nether;

import dev.chxis.zenithpilot.measure.Measure;
import dev.chxis.zenithpilot.measure.Numbers;

import java.util.Random;

/** Trips of 1200 blocks through made-up nether, each in land of its own, and starts from deep in lava. Whether it arrived is judged by where it is. */
public final class NetherMeasure implements Measure.Part {
    private static final double X = Halls.WIDE / 2.0, FROM = 20.5, TO = Halls.LONG - 30, NEAR = 20;

    @Override public void measure(Numbers into, boolean quick) {
        into.measure("Nether", quick ? 40 : 200, new String[][]{
            {"Nether: trips that arrive", Numbers.SHARE, "+"},
            {"Nether: trips that end in death", Numbers.SHARE, "-"},
            {"Nether: health lost on a trip", "", "-"},
            {"Nether: times in lava on a trip", "", "-"},
            {"Nether: way flown, 1 is a straight line", "", "-"},
            {"Nether: rockets for 1000 blocks", "", "-"},
        }, NetherMeasure::trip);
        into.measure("In lava", quick ? 30 : 120, new String[][]{
            {"In lava: gets out alive", Numbers.SHARE, "+"},
            {"In lava: health lost", "", "-"},
            {"In lava: seconds in it", "", "-"},
        }, NetherMeasure::lava);
    }

    private static double[] trip(long seed) {
        // About like 2b2t, the same where the server doesn't let it glide after moving it back, rockets that fail all the time, and
        // everything that has gone wrong there at once, with ghasts.
        String[] kinds = {"2b2t", "refused", "duds", "rough"};
        var faults = NetherSim.faults(kinds[(int) (seed % 4)]);
        if (seed % 4 == 3) faults.ghasts = 100;
        var g = new FakeGame(Halls.make(seed), faults, seed, new RouteSearch(), X + 0.5, Halls.HEIGHT, FROM, X, TO, NEAR);
        double straight = TO - FROM - NEAR, way = 0, rockets = 0;
        int there = 0;
        // After arriving it has to stay alive there for a while.
        while (g.t < 20 * 900 && there <= FakeGame.CIRCLES) {
            double x = g.x, z = g.z;
            boolean on = g.tick();
            if (there > 0 || Math.hypot(g.x - X, g.z - TO) <= NEAR) there++;
            else {
                way += Math.hypot(g.x - x, g.z - z);
                rockets = g.usedRockets;
            }
            if (!on) break;
        }
        boolean arrived = there > FakeGame.CIRCLES && !g.dead;
        return new double[]{arrived ? 100 : 0, g.dead ? 100 : 0, g.damage, g.lavaTouches, arrived ? way / straight : Double.NaN, arrived ? rockets / straight * 1000 : Double.NaN};
    }

    /** As in {@link LavaSim}, but in made-up land. */
    private static double[] lava(long seed) {
        Random r = new Random(seed * 7919);
        Terrain land = Halls.make(seed);
        int x, y, z;
        do {
            x = 20 + r.nextInt(Halls.WIDE - 40);
            y = 20 + r.nextInt(11);
            z = 100 + r.nextInt(Halls.LONG - 200);
        } while (!pool(land, x, y, z));
        var faults = NetherSim.faults("2b2t");
        faults.startFalling = false;
        var g = new FakeGame(land, faults, seed, new RouteSearch(), x + 0.5, y + 0.1, z + 0.5, X, z < Halls.LONG / 2 ? TO : FROM, NEAR);
        g.vy = -r.nextDouble();
        g.gliding = r.nextInt(4) > 0;
        g.inLava = true;
        boolean out = LavaSim.fly(g);
        return new double[]{out && !g.dead ? 100 : 0, g.damage, g.lavaTicks / 20.0};
    }

    /** Lava up to the top of the sea, and open air above. */
    private static boolean pool(Terrain land, int x, int y, int z) {
        for (int i = y; i < Halls.SEA + 12; i++) if (land.block(x, i, z) != (i < Halls.SEA ? Terrain.LAVA : Terrain.AIR)) return false;
        return true;
    }
}
