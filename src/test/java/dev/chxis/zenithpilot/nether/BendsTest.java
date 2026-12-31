package dev.chxis.zenithpilot.nether;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BendsTest {
    private static final int AFTER = 7;

    /** A corridor of 3 by 3 blocks, a shaft of the same size down at its end, and rock below that. Where it finds nothing more there has to be something left to do. */
    @Test void neverFliesARowToWhereNothingGoesOn() {
        for (int deep = 24; deep <= 60; deep++) {
            int bottom = 100 - deep;
            Land land = RouteSearchTest.seen(Terrain.made(4, 6, (x, y, z) -> Math.abs(x - 31) <= 1
                && (Math.abs(y - 101) <= 1 && z >= 20 && z <= 50 || Math.abs(z - 49) <= 1 && y >= bottom && y <= 102) ? Terrain.AIR : Terrain.SOLID), -2, 8);
            double[][] way = new double[(30 + deep) / 2][];
            for (int i = 0; i < way.length; i++) way[i] = i < 14 ? new double[]{31.5, 101, 22 + i * 2} : new double[]{31.5, 101 - (i - 14) * 2, 49.5};
            var bends = new Bends(land);
            Glide g = new Glide().set(31.5, 101, 24, 0, 0, 1), was = new Glide().set(g);
            var look = new Glide.Look();
            int ticks = 0;
            for (; ticks < 200 && bends.find(g, way, on(way, g), 99, 0); ticks++) {
                was.set(g);
                g.step(look.at(bends.yaw, bends.pitch));
                assertTrue(land.clear(was.x, was.y, was.z, g.x, g.y, g.z, 0), "hit something " + deep + " deep");
                g.push(look);
            }
            assertTrue(ticks > 6, ticks + " ticks " + deep + " deep");
            assertTrue(goesOn(land, g), "nothing goes on " + deep + " deep");
        }
    }

    private static int on(double[][] way, Glide g) {
        int best = 0;
        for (int i = 1; i < way.length; i++) if (far(way[i], g) < far(way[best], g)) best = i;
        return best;
    }

    private static double far(double[] p, Glide g) { return Math.abs(p[0] - g.x) + Math.abs(p[1] - g.y) + Math.abs(p[2] - g.z); }

    private static boolean goesOn(Land land, Glide from) {
        Glide g = new Glide();
        var look = new Glide.Look();
        for (int yaw = 0; yaw < 360; yaw += 10) for (int pitch = -80; pitch <= 80; pitch += 10) {
            g.set(from);
            look.at(yaw, pitch);
            int t = 0;
            for (; t < AFTER; t++) {
                double x = g.x, y = g.y, z = g.z;
                g.step(look);
                if (!land.clear(x, y, z, g.x, g.y, g.z, 0)) break;
                g.push(look);
            }
            if (t == AFTER) return true;
        }
        return false;
    }
}
