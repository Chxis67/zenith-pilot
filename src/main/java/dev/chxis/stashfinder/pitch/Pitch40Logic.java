package dev.chxis.stashfinder.pitch;

/**
 * Decides where to look up or down so a glide keeps going without rockets: dive to gain speed, pull up hard, push over at
 * the top. Knows nothing about Minecraft, so it can be simulated. Speeds are blocks per tick.
 *
 * <p>It only pulls up with enough speed. Pulling up slowly at a fixed height gains nothing and sinks a little every time.
 * To know whether there is room for that, it flies the next dive in advance over the terrain ahead.
 */
public final class Pitch40Logic {
    public enum Phase { DIVE, PULL_UP, ROCKET }

    /** @param speed horizontal, @param boosted whether a rocket is pushing the player right now */
    public record State(double y, double speed, double vy, double pitch, boolean gliding, boolean boosted) { }

    /** Terrain along the way the player moves. */
    public interface Ground {
        /** Y of the free space above the highest block around the point this many blocks ahead. */
        double top(double ahead);
    }

    /**
     * @param rocket    use one rocket now
     * @param danger    it can't get back up by itself from here
     * @param turnLimit most degrees of yaw per tick that don't cost height for good
     */
    public record Output(double pitch, Phase phase, boolean rocket, boolean danger, double turnLimit) { }

    /** Best values from simulating vanilla flight: about 30 blocks per second, and small errors hardly matter. */
    static final double DIVE = 39.2, CLIMB = -60.4, PULL = 7.8, EASE = 0.9;
    /** From the lowest to the highest point of a steady flight, straight ahead. */
    public static final int SWING = 114;
    /** Speed for pulling up, best choice first. The first gains most height below the bound but needs more room. */
    private static final double[] GATES = {2.2, 1.8, 1.6, 1.4, 1.2, 0.9};
    private static final double NORMAL_GATE = 1.8;
    /** Pulling up slower than this sinks a little every time, so it is only for getting over something. */
    private static final double SUSTAINING_GATE = 1.6;
    /** This far below the bound it is climbing back rather than flying as usual. */
    private static final double BELOW = 10;
    /** Blocks to keep between the planned path and the ground. */
    static final double CLEARANCE = 12;
    /** Blocks above terrain that is higher than the bound. */
    private static final double OVER_TERRAIN = 25;
    private static final int LOOK_AHEAD = 300, PLAN_TICKS = 500;
    /** Level enough to use a rocket, the angle to climb at while it burns, and how fast to turn for it. */
    private static final double ROCKET_READY = 5, ROCKET_LEVEL = -5, ROCKET_CLIMB = -50, ROCKET_TURN = 12;
    /** Ticks to wait for a rocket to start pushing before trying another. */
    private static final int ROCKET_WAIT = 40;
    /** A glide that is back within this time goes on where it was. */
    private static final int KEEP_TICKS = 40;

    private Phase phase = Phase.DIVE;
    private double pitch;
    private int rocketWait, lost;
    private boolean wasBoosted, climbingBack, rocketClimb;

    /** Start from the way the player looks now. */
    public void start(double pitch) {
        this.pitch = Math.max(-90, Math.min(90, pitch));
        phase = Phase.DIVE;
        rocketWait = lost = 0;
        wasBoosted = climbingBack = rocketClimb = false;
    }

    /** Use rockets until it is up at the bound, once. They are only asked for while this is on. */
    public void rocketClimb(boolean on) { rocketClimb = on; }
    public boolean rocketClimbing() { return rocketClimb; }

    /** Whether a flight could begin like this without ever needing a rocket. */
    public boolean canStart(State s, double lower, Ground ground) {
        return s.gliding && gate(s, Phase.DIVE, s.pitch, Math.max(lower, over(ground)), ground) >= SUSTAINING_GATE;
    }

    public boolean climbingBack() { return climbingBack; }

    /** The rocket asked for could not be used yet, so ask again. */
    public void rocketNotUsed() { rocketWait = 0; }

    /** Once per tick, after the player's last movement. The pitch in the answer is for the next one. */
    public Output tick(double lowerBound, State s, Ground ground) {
        if (!s.gliding) {
            // Short breaks are normal with lag and chest swaps. The pitch then has to fit the speed again.
            if (++lost > KEEP_TICKS && phase != Phase.DIVE) phase = Phase.DIVE;
            return new Output(pitch, phase, false, false, 0.3);
        }
        lost = 0;
        double lower = Math.max(lowerBound, over(ground));
        if (s.y < lower - BELOW) climbingBack = true;
        else if (s.y >= lower) climbingBack = false;
        if (s.y >= lower) rocketClimb = false;

        if (phase == Phase.ROCKET && s.boosted) {
            wasBoosted = true;
            pitch = towards(pitch, ROCKET_CLIMB, ROCKET_TURN);
            return new Output(pitch, phase, false, false, 3);
        }
        if (rocketWait > 0) rocketWait--;
        if (wasBoosted) {
            wasBoosted = false;
            rocketWait = 0;
            phase = Phase.DIVE;
        }
        Phase from = phase == Phase.ROCKET ? Phase.DIVE : phase;
        double gate = gate(s, from, pitch, lower, ground);
        if (gate < 0) {
            // Fly level, which sinks slowest, and climb once a rocket pushes.
            phase = Phase.ROCKET;
            pitch = towards(pitch, ROCKET_LEVEL, ROCKET_TURN);
            boolean rocket = rocketWait == 0 && pitch <= ROCKET_READY;
            if (rocket) rocketWait = ROCKET_WAIT;
            return new Output(pitch, phase, rocket, true, 3);
        }
        if (rocketClimb) {
            phase = Phase.ROCKET;
            pitch = towards(pitch, ROCKET_LEVEL, ROCKET_TURN);
            boolean rocket = rocketWait == 0 && pitch <= ROCKET_READY;
            if (rocket) rocketWait = ROCKET_WAIT;
            return new Output(pitch, phase, rocket, false, 3);
        }
        phase = next(from, pitch, s.y, s.speed, lower, gate);
        pitch = pitchFor(phase, pitch);
        return new Output(pitch, phase, false, false, turnLimit(s.speed));
    }

    private double turnLimit(double speed) {
        // Turns cost least height at the slow top of the climb.
        if (climbingBack) return speed < 1 ? 2 : speed < 1.9 ? 0.5 : 0.3;
        if (phase == Phase.PULL_UP) return 1;
        return speed < 1 ? 6 : speed < 1.9 ? 3 : 1.5;
    }

    private static Phase next(Phase phase, double pitch, double y, double speed, double lower, double gate) {
        if (phase == Phase.DIVE && y <= lower && speed >= gate && pitch >= 0) return Phase.PULL_UP;
        if (phase == Phase.PULL_UP && pitch <= CLIMB + 1e-6) return Phase.DIVE;
        return phase;
    }

    private static double pitchFor(Phase phase, double pitch) {
        if (phase == Phase.PULL_UP) return Math.max(CLIMB, pitch - PULL);
        return pitch > DIVE ? Math.max(DIVE, pitch - PULL) : Math.min(DIVE, pitch + EASE);
    }

    private static double towards(double from, double to, double step) {
        return from + Math.max(-step, Math.min(step, to - from));
    }

    private static double over(Ground ground) {
        double top = Double.NEGATIVE_INFINITY;
        for (int d = 0; d <= LOOK_AHEAD; d += 4) top = Math.max(top, ground.top(d));
        return top + OVER_TERRAIN;
    }

    /** The best speed to pull up at that stays clear of the ground, or -1 when nothing does. */
    private double gate(State s, Phase phase, double pitch, double lower, Ground ground) {
        for (double gate : GATES) {
            if (gate > NORMAL_GATE && s.y > lower - BELOW) continue;
            if (clears(s, phase, pitch, lower, gate, ground)) return gate;
        }
        return -1;
    }

    /** Flies on until it has pulled up and climbs again. */
    private static boolean clears(State s, Phase phase, double pitch, double lower, double gate, Ground ground) {
        var m = new Motion(s.speed, s.vy);
        double y = s.y, ahead = 0;
        boolean pulledUp = false;
        for (int t = 0; t < PLAN_TICKS; t++) {
            Phase was = phase;
            phase = next(phase, pitch, y, m.speed, lower, gate);
            pulledUp |= was == Phase.DIVE && phase == Phase.PULL_UP;
            pitch = pitchFor(phase, pitch);
            m.glide(pitch);
            y += m.vy;
            ahead += m.speed;
            if (y - ground.top(ahead) < CLEARANCE && m.vy < 0) return false;
            if (y < ground.top(ahead)) return false;
            if (pulledUp && m.vy > 0 && phase == Phase.DIVE) return true;
        }
        return true;
    }
}
