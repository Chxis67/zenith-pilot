package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class LanderTest {
    /** LivingEntity.updateFallFlyingMovement from Minecraft 1.21.11. */
    static double[] step(double[] v, float yaw, float pitch) {
        double p = Math.toRadians(pitch), y = Math.toRadians(yaw);
        double lx = -Math.sin(y) * Math.cos(p), lz = Math.cos(y) * Math.cos(p), d = Math.hypot(lx, lz), e = Math.hypot(v[0], v[2]);
        double h = Math.cos(p) * Math.cos(p), x = v[0], yy = v[1] + 0.08 * (-1 + h * 0.75), z = v[2];
        if (yy < 0 && d > 0) { double i = yy * -0.1 * h; x += lx * i / d; yy += i; z += lz * i / d; }
        if (p < 0 && d > 0) { double i = e * -Math.sin(p) * 0.04; x -= lx * i / d; yy += i * 3.2; z -= lz * i / d; }
        if (d > 0) { x += (lx / d * e - x) * 0.1; z += (lz / d * e - z) * 0.1; }
        return new double[]{x * 0.99F, yy * 0.98F, z * 0.99F};
    }

    @Test void landsSoftlyOnTheSpotFromAnywhere() {
        Random r = new Random(1);
        double worstMiss = 0, worstDown = 0, worstSide = 0; int longest = 0; double lowest = 999, widest = 0;
        for (int run = 0; run < 3000; run++) {
            double x = r.nextDouble(-150, 150), z = r.nextDouble(-150, 150), h = r.nextDouble(90, 400);
            double a = r.nextDouble(6.283), s = r.nextDouble(0, 3);
            double[] v = {s * Math.cos(a), r.nextDouble(-2, 1), s * Math.sin(a)};
            float yaw = (float) Math.toDegrees(Math.atan2(-v[0], v[2])), pitch = r.nextFloat(-40, 40);
            int t = 0;
            for (; h > 0 && t < 10_000; t++) {
                Lander.Look l = Lander.look(-x, -z, h, v[0], v[1], v[2], yaw, pitch);
                // Calm to look at.
                assertTrue(Math.abs(l.yaw() - yaw) <= 18.01 && Math.abs(l.pitch() - pitch) <= 6.01);
                yaw = l.yaw(); pitch = l.pitch();
                v = step(v, l.yaw(), l.pitch());
                x += v[0]; h += v[1]; z += v[2];
                // Only low where it is going to land.
                if (Math.hypot(x, z) > 25) lowest = Math.min(lowest, h);
                if (h < 25) widest = Math.max(widest, Math.hypot(x, z));
            }
            worstMiss = Math.max(worstMiss, Math.hypot(x, z)); worstDown = Math.max(worstDown, -v[1]);
            worstSide = Math.max(worstSide, Math.hypot(v[0], v[2])); longest = Math.max(longest, t);
        }
        System.out.printf("miss %.2f down %.3f side %.3f ticks %d lowest far away %.0f widest below 25 %.1f%n", worstMiss, worstDown, worstSide, longest, lowest, widest);
        assertTrue(worstMiss < 1.5, "miss " + worstMiss);
        assertTrue(worstDown < 0.45, "down " + worstDown);
        assertTrue(worstSide < 0.35, "side " + worstSide);
        assertTrue(lowest > 35, "low far away " + lowest);
        assertTrue(widest < 15, "wide " + widest);
        assertTrue(longest < 700, "ticks " + longest);
    }
}
