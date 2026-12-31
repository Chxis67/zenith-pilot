package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ChuteTest {
    private static final int RUNS = 150 * Integer.getInteger("many", 1);

    /** Somewhere else in the open around there, on the way to anywhere. */
    private static void circle(Caves c, Glide g, Random r, double mx, double mz) {
        for (int i = 0; i < 50; i++) {
            double x = mx + r.nextDouble(-40, 40), y = r.nextDouble(50, 112), z = mz + r.nextDouble(-40, 40);
            if (Walk.space(c, Cell.at(x, y, z), 4, 500) < 500) continue;
            double a = r.nextDouble(2 * Math.PI), v = r.nextDouble(0.4, 1.6);
            g.x = x;
            g.y = y;
            g.z = z;
            g.vx = Math.sin(a) * v;
            g.vy = 0;
            g.vz = Math.cos(a) * v;
            g.yaw = (float) -Math.toDegrees(a);
            return;
        }
    }

    @Test void landsInCaves() {
        int landed = 0, noSite = 0, noWay = 0, gaveUp = 0, touched = 0, bad = 0, low = 0;
        long thought = 0, ticks = 0;
        for (int run = 0; run < RUNS; run++) {
            Random r = new Random(run);
            Caves c = new Caves(run / 3);
            Glide g = new Glide();
            int tries = 0;
            do {
                g.x = r.nextDouble(-60, 60);
                g.y = r.nextDouble(50, 112);
                g.z = r.nextDouble(-60, 60);
            } while (Walk.space(c, Cell.at(g.x, g.y, g.z), 6, 900) < 900 && ++tries < 200);
            NetherSites s = new NetherSites();
            while (s.rounds() == 0) s.look(c, g.x, g.z, true);
            if (tries == 200 || s.found().isEmpty()) {
                noSite++;
                continue;
            }
            double a = r.nextDouble(2 * Math.PI), v = r.nextDouble(0.4, 1.3);
            g.vx = Math.sin(a) * v;
            g.vz = Math.cos(a) * v;
            g.yaw = (float) -Math.toDegrees(a);
            Chute chute = new Chute(r);
            Lander.Look look = null;
            int t = 0;
            // The flyer would go on circling meanwhile, and be somewhere else each time.
            double mx = g.x, mz = g.z;
            for (; look == null && t < 1200; t++) {
                if (t % 10 == 9) circle(c, g, r, mx, mz);
                look = chute.tick(c, g, s.found());
            }
            thought += t;
            if (look == null) {
                noWay++;
                continue;
            }
            for (t = 0; ; t++) {
                assertTrue(t < 1500, "run " + run + " never got down");
                g.yaw = look.yaw();
                g.pitch = look.pitch();
                if (r.nextInt(150) == 0) { // moved back a bit
                    g.x -= g.vx;
                    g.y -= g.vy;
                    g.z -= g.vz;
                }
                double vy = g.vy, h = Math.hypot(g.vx, g.vz);
                g.tick(true);
                Cell feet = Cell.at(g.x, g.y, g.z);
                if (!c.at(feet).free() || !c.at(feet.up(1)).free()) {
                    if (chute.site() != null && g.y <= chute.site().y() && Math.abs(g.x - chute.site().middleX()) < 1.5 && Math.abs(g.z - chute.site().middleZ()) < 1.5 && vy > -0.5 && h < 0.5) {
                        landed++;
                        ticks += t;
                        if (chute.site().y() < 70) low++;
                    } else touched++;
                    break;
                }
                look = chute.tick(c, g, s.found());
                if (look == null) {
                    gaveUp++;
                    break;
                }
            }
        }
        System.out.printf("caves: %d landed (%d below 70), %d without a place, %d without a way, %d given back, %d touched something; %d ticks to find a way, %d down%n",
            landed, low, noSite, noWay, gaveUp, touched, thought / RUNS, ticks / Math.max(1, landed));
        assertEquals(0, touched);
        assertTrue(landed > RUNS / 3);
    }
}
