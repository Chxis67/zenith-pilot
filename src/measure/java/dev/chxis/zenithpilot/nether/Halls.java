package dev.chxis.zenithpilot.nether;

import java.util.Arrays;
import java.util.Random;

/**
 * Made-up nether that is harder than {@link Terrain#caves}: low halls over the lava sea, full of pillars and with springs of lava in
 * the roof, and between them walls with one door each. A tunnel from door to door is kept free, so there is always a way through.
 */
final class Halls {
    static final int WIDE = 160, LONG = 1280, SEA = 32, WALL = 6;
    /** Of the tunnel where it begins and where it ends. */
    static final double HEIGHT = 56;

    /** For each column: where the floor ends and the roof begins, how near the next pillar is, and the free tunnel: its height and half its size there. */
    private final short[] floor = new short[WIDE * LONG], roof = new short[WIDE * LONG];
    private final float[] pillar = new float[WIDE * LONG], tunnelY = new float[WIDE * LONG], tunnel = new float[WIDE * LONG];
    private final boolean[] wall = new boolean[LONG];
    private final byte[] spring = new byte[WIDE * LONG];

    static Terrain make(long seed) {
        Halls h = new Halls(new Random(seed * 104_729));
        return Terrain.made(WIDE / 16, LONG / 16, h::at);
    }

    private Halls(Random r) {
        Arrays.fill(pillar, 99);
        double a = r.nextDouble() * 6, b = r.nextDouble() * 6, c = r.nextDouble() * 6;
        for (int z = 0; z < LONG; z++) for (int x = 0; x < WIDE; x++) {
            floor[z * WIDE + x] = (short) (SEA + 13 * Math.sin(x / 17.0 + a) * Math.cos(z / 23.0 + c));
            roof[z * WIDE + x] = (short) (74 + 15 * Math.sin(z / 29.0 + b) * Math.cos(x / 15.0 + a));
        }
        for (int i = 0; i < 130; i++) {
            double px = r.nextInt(WIDE), pz = 40 + r.nextInt(LONG - 80), radius = 2 + r.nextInt(9);
            for (int z = (int) (pz - radius - 2); z <= pz + radius + 2; z++) for (int x = (int) Math.max(0, px - radius - 2); x <= Math.min(WIDE - 1, px + radius + 2); x++)
                pillar[z * WIDE + x] = Math.min(pillar[z * WIDE + x], (float) (Math.hypot(x - px, z - pz) - radius));
        }
        double x = WIDE / 2.0, y = HEIGHT, z = 0;
        while (z < LONG) {
            double toZ = z + 70 + r.nextInt(70), toX = 30 + r.nextInt(WIDE - 60), toY = 44 + r.nextInt(30), half = 3.5 + r.nextInt(3);
            // The last stretch ends in the middle, where the goal is.
            if (toZ > LONG - 80) {
                toZ = LONG;
                toX = WIDE / 2.0;
                toY = HEIGHT;
            } else for (int k = 0; k < WALL; k++) wall[(int) toZ + k] = true;
            for (int k = (int) z; k < toZ; k++) {
                // Through a door it goes straight.
                double t = Math.clamp((k - z - WALL) / (toZ - z - 2 * WALL), 0, 1);
                tunnel(k, x + (toX - x) * t, y + (toY - y) * t, half + 1.5);
            }
            x = toX;
            y = toY;
            z = toZ;
        }
        for (int i = 0; i < 60; i++) spring[(40 + r.nextInt(LONG - 80)) * WIDE + r.nextInt(WIDE)] = 1;
    }

    private void tunnel(int z, double x, double y, double half) {
        for (int i = (int) Math.ceil(x - half); i <= x + half; i++) {
            tunnel[z * WIDE + i] = (float) half;
            tunnelY[z * WIDE + i] = (float) y;
        }
    }

    private int at(int x, int y, int z) {
        int i = z * WIDE + x;
        if (y < 5 || y > 122) return Terrain.SOLID;
        if (tunnel[i] > 0 && Math.abs(y - tunnelY[i]) <= tunnel[i]) return Terrain.AIR;
        if (wall[z] || y < floor[i] || y > roof[i]) return y == roof[i] + 1 && spring[i] != 0 && !wall[z] ? Terrain.LAVA : Terrain.SOLID;
        if (pillar[i] < 1.5 * Math.sin(y / 9.0)) return Terrain.SOLID;
        return y < SEA ? Terrain.LAVA : Terrain.AIR;
    }
}
