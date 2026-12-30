package dev.chxis.zenithpilot.fly;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class AnglesTest {
    /** As Minecraft 1.21.4 does it. */
    private static double table(float radians, float quarter) {
        return Math.sin(((int) (radians * 10430.378f + quarter) & 0xFFFF) * Math.PI * 2 / 65536);
    }

    @Test void theTableAndTheRealSineAgree() {
        var random = new Random(4);
        float from = 12.3f;
        for (int i = 0; i < 20_000; i++) {
            float want = from + random.nextFloat() * 10 - 5, yaw = Angles.yaw(want, from);
            assertEquals(want, yaw, 0.02f);
            yaw = from + (yaw - from);
            float radians = -yaw * (float) (Math.PI / 180);
            assertEquals(Math.sin(Math.toRadians(-yaw)), table(radians, 0), 6e-6);
            assertEquals(Math.cos(Math.toRadians(-yaw)), table(radians, 16384), 6e-6);
            from = yaw;
        }
    }

    @Test void pitchToo() {
        for (float want = -90; want <= 90; want += 0.013f) {
            float pitch = Angles.pitch(want), radians = pitch * (float) (Math.PI / 180);
            assertEquals(want, pitch, 0.02f);
            assertEquals(Math.sin(radians), table(radians, 0), 6e-6);
            assertEquals(Math.cos(radians), table(radians, 16384), 6e-6);
        }
    }

    @Test void staysWhenThereAlready() {
        float yaw = Angles.yaw(37, 36);
        assertEquals(yaw, Angles.yaw(yaw, yaw));
    }
}
