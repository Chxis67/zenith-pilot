package dev.chxis.zenithpilot.fly;

/** Finds a direction with nothing in the way for a take-off. Knows nothing about Minecraft, so it can be tested. */
public final class Runway {
    /** Steep, so that little around us matters, but not straight up. */
    static final float PITCH = -70;
    private static final double AWAY = Math.tan(Math.toRadians(90 + PITCH));
    private static final int DIRECTIONS = 16;
    /** Half the player's width and a bit, and more once it moves fast. */
    private static final double CLOSE = 0.35, WIDE = 1.1;
    /** How far from the middle it stands at most. */
    private static final double SPARE = 0.12;
    private static final int CLOSE_UP_TO = 3, TALL = 2;

    public interface Blocks {
        /** Whether a player bumps into something there. Not for chunks that haven't arrived. */
        boolean solid(int x, int y, int z);
    }

    private Runway() { }

    /**
     * @param y       of the feet
     * @param highest where no blocks can be any more
     * @return the clear direction closest to the wanted one, or NaN
     */
    static float find(double x, double y, double z, float want, int highest, Blocks blocks) {
        return clear(x, y, z, want, highest, blocks, 0) ? want : find(x, y, z, want, highest, blocks, 0);
    }

    /** Whether there is one from anywhere near the middle of a block, wherever it wants to go by then. */
    public static boolean any(double x, double y, double z, int highest, Blocks blocks) { return !Float.isNaN(find(x, y, z, 0, highest, blocks, SPARE)); }

    /** Always the same directions, or a place that was good a moment ago isn't when it wants to go somewhere else. */
    private static float find(double x, double y, double z, float want, int highest, Blocks blocks, double spare) {
        int nearest = Math.round(want * DIRECTIONS / 360);
        for (int i = 0; i < DIRECTIONS; i++) {
            float yaw = FlyModule.wrap((nearest + (i % 2 == 0 ? -i / 2 : (i + 1) / 2)) * 360f / DIRECTIONS);
            if (clear(x, y, z, yaw, highest, blocks, spare)) return yaw;
        }
        return Float.NaN;
    }

    /** Whether nothing is right above the player, all the way up. */
    static boolean openAbove(double x, double y, double z, int highest, Blocks blocks) {
        int feet = (int) Math.floor(y + 0.01);
        for (int up = TALL; feet + up < highest; up++)
            for (int i = 0; i < 4; i++)
                if (blocks.solid((int) Math.floor(x + (i < 2 ? -CLOSE : CLOSE)), feet + up, (int) Math.floor(z + (i % 2 == 0 ? -CLOSE : CLOSE)))) return false;
        return true;
    }

    private static boolean clear(double x, double y, double z, float yaw, int highest, Blocks blocks, double spare) {
        double dx = -Math.sin(Math.toRadians(yaw)) * AWAY, dz = Math.cos(Math.toRadians(yaw)) * AWAY;
        int feet = (int) Math.floor(y + 0.01);
        for (int up = 1; feet + up < highest; up++) {
            // The player is in this layer from its head arriving until its feet leave.
            for (int late = 0; late <= TALL; late++) {
                double ahead = Math.max(0, up - late), wide = (up <= CLOSE_UP_TO ? CLOSE : WIDE) + spare;
                double px = x + dx * ahead, pz = z + dz * ahead;
                for (int bx = (int) Math.floor(px - wide); bx <= (int) Math.floor(px + wide); bx++)
                    for (int bz = (int) Math.floor(pz - wide); bz <= (int) Math.floor(pz + wide); bz++)
                        if (blocks.solid(bx, feet + up, bz)) return false;
            }
        }
        return true;
    }
}
