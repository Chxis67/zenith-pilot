package dev.chxis.zenithpilot.trip;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RoadsTest {
    private static final Roads ROADS = new Roads(300, 2000);

    @Test void axesAndDiagonals() {
        assertTrue(ROADS.near(100, 90_000));
        assertTrue(ROADS.near(-50_000, -250));
        assertTrue(ROADS.near(-40_000, 40_100));
        assertTrue(ROADS.near(700, 1500), "spawn");
        assertFalse(ROADS.near(10_000, 5000));
        assertFalse(ROADS.near(-9000, 400));
        assertFalse(Roads.NONE.near(0, 0));
    }

    /** Straight over one, but not along it. */
    @Test void crossesButDoesNotFollow() {
        assertNull(ROADS.by(-2000, 9000, 2000, 9100));
        assertNull(ROADS.by(9000, 3000, 12_000, 4000));
        double before = 0, after = 0;
        for (int run = 0; run < 2000; run++) {
            Random r = new Random(run);
            double x = r.nextDouble(8000, 20_000), z = r.nextDouble(-200, 200), a = r.nextDouble(-0.05, 0.05), far = r.nextDouble(3000, 8000);
            double tx = x + far * Math.cos(a), tz = z + far * Math.sin(a), along = ROADS.along(x, z, tx, tz);
            var by = ROADS.by(x, z, tx, tz);
            before += along;
            if (by == null) {
                after += along;
                continue;
            }
            assertTrue(Math.hypot(by.x() - x, by.z() - z) + Math.hypot(tx - by.x(), tz - by.z()) <= 1.15 * far + 1);
            after += ROADS.along(x, z, by.x(), by.z()) + ROADS.along(by.x(), by.z(), tx, tz);
        }
        System.out.printf("along a highway: %.0f blocks before, %.0f after%n", before / 2000, after / 2000);
        assertTrue(after < before / 2);
    }

    @Test void warnsAtTheStart() {
        assertNull(ROADS.warn(80_000, 40_000, 90_000, 60_000));
        assertTrue(ROADS.warn(80_000, 40_000, 90_000, 1000).contains("ends"));
        assertTrue(ROADS.warn(800, 40_000, 90_000, 60_000).contains("starts"));
        assertTrue(ROADS.warn(-80_000, 40_000, 80_000, -39_000).contains("passes"));
        assertNull(Roads.NONE.warn(0, 0, 10, 10));
    }
}
