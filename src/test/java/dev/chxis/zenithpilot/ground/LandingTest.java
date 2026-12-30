package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LandingTest {
    private static final int LANDS = 60 * Integer.getInteger("many", 1), STARTS = 25;

    /** Finds a place, glides down and lands, with everything that can go wrong on the way. */
    @Test void landsUnhurtWhereverThereIsAPlace() {
        int landed = 0, noPlace = 0, up = 0, hurt = 0, worstTicks = 0;
        double miss = 0, down = 0, worst = 0;
        for (int land = 0; land < LANDS; land++) {
            Hills hills = new Hills(land);
            for (int start = 0; start < STARTS; start++) {
                Random r = new Random(land * 1000L + start);
                hills.changed.clear();
                Glide g = new Glide();
                g.x = r.nextDouble(-400, 400);
                g.z = r.nextDouble(-400, 400);
                g.y = r.nextDouble(330, 620);
                double a = r.nextDouble(6.283), s = r.nextDouble(0.5, 2.6);
                g.vx = s * Math.cos(a);
                g.vz = s * Math.sin(a);
                g.vy = r.nextDouble(-1.6, 1);
                g.yaw = (float) Math.toDegrees(Math.atan2(-g.vx, g.vz));
                g.pitch = r.nextFloat(-60, 40);
                SiteSearch search = new SiteSearch();
                Cell site = null;
                for (int t = 0; t < 120 && site == null; t++) site = search.look(hills, g.x + g.vx * 25, g.z + g.vz * 25, g.y, List.of(), c -> true);
                if (site == null) {
                    noPlace++;
                    continue;
                }
                assertNull(Site.wrong(hills, site, List.of()));
                Descent way = new Descent(site, true);
                boolean trouble = start % 2 == 1;
                double spoilAt = trouble && r.nextInt(3) == 0 ? r.nextDouble(2, 70) : -1;
                int lost = 0, t = 0;
                Descent.Step step = Descent.Step.DOWN;
                for (; t < 3000; t++) {
                    Cell feet = Cell.at(g.x, g.y, g.z);
                    boolean onGround = hills.at(feet).full() || g.y - feet.y() < 0.01 && hills.at(feet.up(-1)).full();
                    if (spoilAt > 0 && g.y - way.site().y() < spoilAt) {
                        hills.changed.put(way.site().add(r.nextInt(-3, 4), -1, r.nextInt(-3, 4)), Kind.LAVA);
                        spoilAt = -1;
                    }
                    step = way.tick(hills, g.x, g.y, g.z, onGround, List.of(), null);
                    if (step != Descent.Step.DOWN) break;
                    var look = way.look(g.x, g.y, g.z, g.vx, g.vy, g.vz, g.yaw, g.pitch);
                    g.yaw = look.yaw();
                    g.pitch = look.pitch();
                    if (trouble && r.nextInt(400) == 0) lost = r.nextInt(1, 8);
                    if (trouble && r.nextInt(700) == 0) {
                        // Moved back by the server, standing still.
                        g.x -= g.vx * 3;
                        g.y -= g.vy * 3;
                        g.z -= g.vz * 3;
                        g.vx = g.vy = g.vz = 0;
                    }
                    g.tick(lost-- <= 0);
                    // What it flies into, if anything.
                    Cell into = Cell.at(g.x, g.y, g.z);
                    if (hills.at(into).full() || !hills.at(into).free()) {
                        double damage = damage(g);
                        if (damage > 0) hurt++;
                        worst = Math.max(worst, damage);
                        if (damage > 4) {
                            System.out.printf("hurt: land %d start %d, %s, side %.2f down %.2f, %.0f blocks from the place, %.0f above it, moved to another %s, lost %d%n", land, start, hills.at(into), Math.hypot(g.vx, g.vz), -g.vy,
                                Math.hypot(g.x - way.site().x(), g.z - way.site().z()), g.y - way.site().y(), !way.site().equals(site), lost);
                        }
                    }
                }
                worstTicks = Math.max(worstTicks, t);
                if (step == Descent.Step.UP) {
                    assertTrue(g.y - way.site().y() >= 7, "climbs away with room");
                    up++;
                    continue;
                }
                assertEquals(Descent.Step.LANDED, step, "still in the air after " + t);
                landed++;
                miss = Math.max(miss, Math.hypot(g.x - way.site().middleX(), g.z - way.site().middleZ()));
                down = Math.max(down, -g.vy);
            }
        }
        System.out.printf("landings: %d landed, %d climbed away, %d without a place, %d hurt, %.1f health at most; worst miss %.2f, down %.2f, %d ticks%n", landed, up, noPlace, hurt, worst, miss, down, worstTicks);
        assertTrue(worst < 6, "hurt " + worst);
        assertTrue(landed > LANDS * STARTS / 2, "landed " + landed);
    }

    /** The game's rule for flying into a wall, and for falling, counted from the speed. */
    private static double damage(Glide g) {
        return Math.max(Math.hypot(g.vx, g.vz) * 10 - 3, g.vy < -0.65 ? g.vy * g.vy / 0.15 - 3 : 0);
    }

    @Test void comesDownWhereItIsWhenCutOffLow() {
        int none = 0, hurt = 0, n = 0;
        double worst = 0;
        for (int land = 0; land < 300; land++) {
            Hills hills = new Hills(land);
            for (int start = 0; start < 10; start++) {
                Random r = new Random(land * 77L + start);
                Glide g = new Glide();
                g.x = r.nextDouble(-400, 400);
                g.z = r.nextDouble(-400, 400);
                g.y = Site.surface(hills, (int) Math.floor(g.x), (int) Math.floor(g.z)).y() + r.nextDouble(3, 40);
                assertTrue(Descent.isLow(hills, g.x, g.y, g.z));
                Descent way = Descent.low(hills, g.x, g.y, g.z);
                if (way == null) {
                    none++;
                    continue;
                }
                n++;
                for (int t = 0; ; t++) {
                    assertTrue(t < 2000);
                    Cell c = Cell.at(g.x, g.y, g.z);
                    if (hills.at(c).full()) {
                        double damage = damage(g);
                        if (damage > 0) hurt++;
                        worst = Math.max(worst, damage);
                        break;
                    }
                    if (hills.at(c) == Kind.WATER) break;
                    var look = way.look(g.x, g.y, g.z, g.vx, g.vy, g.vz, g.yaw, g.pitch);
                    g.yaw = look.yaw();
                    g.pitch = look.pitch();
                    g.tick(t > 5);
                }
            }
        }
        System.out.printf("low starts: %d down, %d without anything dry, %d hurt, %.1f health at most%n", n, none, hurt, worst);
        assertTrue(worst < 8, "hurt " + worst);
    }

    @Test void refusesBadGround() {
        Flat f = new Flat();
        Cell c = new Cell(0, 64, 0);
        assertNull(Site.wrong(f, c, List.of()));
        assertEquals("a mob", Site.wrong(f, c, List.of(new Site.Thing(10, 64, 10))));
        f.set(5, 63, 5, Kind.LAVA);
        assertNotNull(Site.wrong(f, c, List.of()));
        f.set(5, 63, 5, Kind.GROUND);
        for (int y = 64; y < 80; y++) f.set(14, y, 0, Kind.BLOCK);
        assertEquals("something high", Site.wrong(f, c, List.of()));
        assertNotNull(Site.wrong(f, new Cell(100, 64, 0), List.of()), "not loaded");
    }

    @Test void onlyByDay() {
        assertTrue(Site.day(1000, false));
        assertFalse(Site.day(1000, true));
        assertFalse(Site.day(10_000, false), "too short before dusk");
        assertFalse(Site.day(18_000, false));
        assertTrue(Site.day(-6000, false), "the sun stands still at noon");
        assertFalse(Site.dusk(12_000, false));
        assertTrue(Site.dusk(13_000, false));
    }
}
