package dev.chxis.zenithpilot.ground;

import java.util.List;
import java.util.Random;

/**
 * Landing where there is no open sky. It only begins when the whole way down, worked out with the game's own movement, ends
 * softly on the place without touching anything, and it is worked out again all the time. Until then someone else flies.
 *
 * <p>The way is one look held for a while, for getting slow or nearer, and then {@link Lander} for the rest.
 */
public final class Chute {
    private static final int TRIES = 12, AGAIN = 4, LONGEST = 500, GIVE_UP = 30, SAFE = 12;
    private static final double MISS = 1.2, SOFT = 0.4, HALF = 0.4, TALL = 1.8, FAR = 60, LAVA = 1.2;
    private static final float[] TURNS = {0, 30, -30, 60, -60, 90, -90, 135, -135, 180}, PITCHES = {-45, -20, 0, 20, 45, 70};
    private static final int[] HOLDS = {0, 6, 12, 20, 32};

    private final Random random;
    private Cell site;
    private float yaw, pitch;
    private int hold, ticks, lost;

    public Chute() { this(new Random()); }
    Chute(Random random) { this.random = random; }

    /** Where it is landing, or null. */
    public Cell site() { return site; }
    public void stop() { site = null; }

    /**
     * Once per tick in the air.
     * @param sites that would do, the best first
     * @return how to look, or null when someone else has to fly
     */
    public Lander.Look tick(Blocks b, Glide now, List<Cell> sites) {
        if (site == null) {
            for (int i = 0; i < TRIES && !sites.isEmpty() && site == null; i++) plan(b, now, sites.get(Math.min(random.nextInt(sites.size()), random.nextInt(sites.size()))));
            if (site == null) return null;
        } else if (++ticks % AGAIN == 0 || lost > 0) {
            if (softly(b, now, site, yaw, pitch, hold)) lost = 0;
            else {
                lost++;
                Cell same = site;
                int held = hold;
                float y = yaw, p = pitch;
                for (int i = 0; i < 2 * TRIES && lost > 0; i++) if (plan(b, now, same)) lost = 0;
                if (lost > 0) {
                    hold = held;
                    yaw = y;
                    pitch = p;
                }
                // Until it finds another way it goes on like this, but not into something or past the place.
                if (lost > GIVE_UP || lost > 0 && !goesOn(b, now, site, yaw, pitch, hold, SAFE)) {
                    site = null;
                    return null;
                }
            }
        }
        if (hold <= 0) return down(now, site);
        hold--;
        return new Lander.Look(yaw, pitch);
    }

    /** Where it would be when it brakes as hard as it can from now on: looking back takes a fifth of the speed each tick. */
    static Glide stops(Glide now) {
        Glide g = now.copy();
        g.yaw = back(now);
        g.pitch = 0;
        for (int t = 0; t < BRAKES; t++) g.tick(true);
        return g;
    }
    private static float back(Glide g) { return (float) Math.toDegrees(Math.atan2(g.vx, -g.vz)); }
    private static final int BRAKES = 10;

    /** Brakes for a place that is right below where it stops then. @return whether that ends well */
    boolean brake(Blocks b, Glide now, Cell to) {
        if (site != null || !softly(b, now, to, back(now), 0, BRAKES)) return false;
        site = to;
        yaw = back(now);
        pitch = 0;
        hold = BRAKES;
        ticks = lost = 0;
        return true;
    }

    private boolean plan(Blocks b, Glide now, Cell to) {
        double dx = to.middleX() - now.x, dz = to.middleZ() - now.z;
        if (Math.hypot(dx, dz) > FAR || now.y < to.y() + 1) return false;
        float y = (float) Math.toDegrees(Math.atan2(-dx, dz)) + TURNS[random.nextInt(TURNS.length)], p = PITCHES[random.nextInt(PITCHES.length)];
        int h = HOLDS[random.nextInt(HOLDS.length)];
        if (!softly(b, now, to, y, p, h)) return false;
        site = to;
        yaw = y;
        pitch = p;
        hold = h;
        ticks = lost = 0;
        return true;
    }

    private static Lander.Look down(Glide g, Cell to) {
        return Lander.look(to.middleX() - g.x, to.middleZ() - g.z, g.y - to.y(), g.vx, g.vy, g.vz, g.yaw, g.pitch);
    }

    /** Whether it gets there like this, touching nothing on the way and without falling. */
    static boolean softly(Blocks b, Glide now, Cell to, float yaw, float pitch, int hold) { return way(b, now, to, yaw, pitch, hold, LONGEST, false); }

    /** Whether nothing is in the way for so many ticks, and it is still above the place then. */
    private static boolean goesOn(Blocks b, Glide now, Cell to, float yaw, float pitch, int hold, int ticks) { return way(b, now, to, yaw, pitch, hold, ticks, true); }

    private static boolean way(Blocks b, Glide now, Cell to, float yaw, float pitch, int hold, int ticks, boolean end) {
        Glide g = now.copy();
        for (int t = 0; t < ticks; t++) {
            if (t < hold) {
                g.yaw = yaw;
                g.pitch = pitch;
            } else {
                var look = down(g, to);
                g.yaw = look.yaw();
                g.pitch = look.pitch();
            }
            double x = g.x, y = g.y, z = g.z;
            g.tick(true);
            if (g.y <= to.y()) return Math.max(Math.abs(to.middleX() - g.x), Math.abs(to.middleZ() - g.z)) < MISS && g.vy > -SOFT && Math.hypot(g.vx, g.vz) < SOFT;
            // Fast it moves more than a block in a tick, so also in between.
            int parts = (int) Math.ceil(Math.max(Math.abs(g.y - y), Math.max(Math.abs(g.x - x), Math.abs(g.z - z))) / HALF);
            for (int i = 1; i <= parts; i++) if (!free(b, x + (g.x - x) * i / parts, y + (g.y - y) * i / parts, z + (g.z - z) * i / parts)) return false;
        }
        return end;
    }

    private static boolean free(Blocks b, double gx, double gy, double gz) {
        int y1 = (int) Math.floor(gy), y2 = (int) Math.floor(gy + TALL);
        for (int x = (int) Math.floor(gx - HALF); x <= (int) Math.floor(gx + HALF); x++) for (int z = (int) Math.floor(gz - HALF); z <= (int) Math.floor(gz + HALF); z++)
            for (int y = y1; y <= y2; y++) if (!b.at(x, y, z).free()) return false;
        // The real way is never quite the one worked out here, and lava doesn't forgive that.
        for (int i = 0; i < 4; i++) for (int y = y1; y <= y2; y += Math.max(1, y2 - y1)) if (b.at((int) Math.floor(gx + (i < 2 ? -LAVA : LAVA)), y, (int) Math.floor(gz + (i % 2 == 0 ? -LAVA : LAVA))) == Kind.LAVA
            || b.at((int) Math.floor(gx + (i == 0 ? -LAVA : i == 1 ? LAVA : 0)), y, (int) Math.floor(gz + (i == 2 ? -LAVA : i == 3 ? LAVA : 0))) == Kind.LAVA) return false;
        return true;
    }
}
