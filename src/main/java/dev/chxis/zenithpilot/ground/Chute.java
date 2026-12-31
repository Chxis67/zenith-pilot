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
    private static final int TRIES = 12, AGAIN = 4, LONGEST = 500, GIVE_UP = 30;
    private static final double MISS = 1.2, SOFT = 0.4, HALF = 0.4, TALL = 1.8, FAR = 60;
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
                if (lost > GIVE_UP) {
                    site = null;
                    return null;
                }
                if (lost > 0) {
                    hold = held;
                    yaw = y;
                    pitch = p;
                }
            }
        }
        if (hold <= 0) return down(now, site);
        hold--;
        return new Lander.Look(yaw, pitch);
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
    static boolean softly(Blocks b, Glide now, Cell to, float yaw, float pitch, int hold) {
        Glide g = now.copy();
        for (int t = 0; t < LONGEST; t++) {
            if (t < hold) {
                g.yaw = yaw;
                g.pitch = pitch;
            } else {
                var look = down(g, to);
                g.yaw = look.yaw();
                g.pitch = look.pitch();
            }
            g.tick(true);
            if (g.y <= to.y()) return Math.max(Math.abs(to.middleX() - g.x), Math.abs(to.middleZ() - g.z)) < MISS && g.vy > -SOFT && Math.hypot(g.vx, g.vz) < SOFT;
            if (!free(b, g, to)) return false;
        }
        return false;
    }

    private static boolean free(Blocks b, Glide g, Cell to) {
        int y1 = (int) Math.floor(g.y), y2 = (int) Math.floor(g.y + TALL);
        for (int x = (int) Math.floor(g.x - HALF); x <= (int) Math.floor(g.x + HALF); x++) for (int z = (int) Math.floor(g.z - HALF); z <= (int) Math.floor(g.z + HALF); z++)
            for (int y = y1; y <= y2; y++) if (!b.at(x, y, z).free()) return false;
        return true;
    }
}
