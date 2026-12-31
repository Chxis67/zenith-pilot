package dev.chxis.zenithpilot.fly;

/**
 * Notices when the server moves the account back again and again in one place, which would end in a kick. Only move-backs
 * count, and no time: standing still for land that is slow, or for a server that is, is no reason to leave.
 */
final class Nowhere {
    /** Move-backs in a row, ticks between two of them at most, and blocks that count as getting on. */
    static final int MOST = 30, BETWEEN = 40, GETS_ON = 2;
    /** Blocks and time in which it is the same trouble as before. */
    private static final double SAME = 16;
    private static final long SOON_MS = 60 * 60_000;

    private double x, y, z, lastX, lastY, lastZ;
    private int row, since;
    private long left;
    private boolean before;

    /** @param back whether it was moved back since the last tick, @return whether to leave */
    boolean tick(boolean back, double nowX, double nowY, double nowZ) {
        since++;
        if (!back) return false;
        if (since > BETWEEN || Math.hypot(Math.hypot(nowX - x, nowZ - z), nowY - y) > GETS_ON) row = 0;
        if (row == 0) {
            x = nowX;
            y = nowY;
            z = nowZ;
        }
        since = 0;
        return ++row >= MOST;
    }

    /** On another connection, or in another world. */
    void forget() { row = 0; }

    /** @return whether it left here already a short time ago, so that coming back once more is no use */
    boolean again(double nowX, double nowY, double nowZ, long now) {
        boolean same = before && now - left < SOON_MS && Math.hypot(Math.hypot(nowX - lastX, nowZ - lastZ), nowY - lastY) < SAME;
        before = true;
        left = now;
        lastX = nowX;
        lastY = nowY;
        lastZ = nowZ;
        row = 0;
        return same;
    }
}
