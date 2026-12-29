package dev.chxis.stashfinder.pitch;

/** Tells from the motion alone whether the player really falls, for when the game's own gliding flag can't be trusted. */
final class FallWatch {
    /** Falling with walking keys pressed is this close to a plain fall. */
    private static final double MATCH = 0.05;

    private double speed, vy;
    private boolean known;
    private int ticks;

    void reset() {
        known = false;
        ticks = 0;
    }

    /**
     * Once per tick with the motion after the last movement.
     * @param pitch  the one that movement was made with
     * @param pushed a rocket is changing the speed, so it can't be compared
     * @return ticks in a row that were a fall and not a glide
     */
    int tick(double nowSpeed, double nowVy, double pitch, boolean pushed) {
        if (known && !pushed) {
            Motion glide = new Motion(speed, vy), fall = new Motion(speed, vy);
            glide.glide(pitch);
            fall.fall();
            double off = fall.distance(nowSpeed, nowVy);
            ticks = off < MATCH && off * 2 < glide.distance(nowSpeed, nowVy) ? ticks + 1 : 0;
        } else ticks = 0;
        known = true;
        speed = nowSpeed;
        vy = nowVy;
        return ticks;
    }
}
