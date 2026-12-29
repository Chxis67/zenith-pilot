package dev.chxis.stashfinder.flight;

/** Average speed along the pattern. Starts from the usual one and trusts its own numbers more the longer it flies. */
final class Pace {
    /** Blocks per second with Pitch40. */
    static final double USUAL = 30;
    /** The usual speed weighs as much as a minute of flying, and only about the last five minutes count. */
    private static final int START = 1200, MOST = 6000;

    private double speed = USUAL;
    private int weight = START;

    /** @param blocks flown along the pattern this tick */
    void add(double blocks) {
        weight = Math.min(weight + 1, MOST);
        speed += (blocks * 20 - speed) / weight;
    }

    /** Blocks per second. */
    double speed() { return Math.max(1, speed); }
}
