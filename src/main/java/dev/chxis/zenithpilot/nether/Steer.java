package dev.chxis.zenithpilot.nether;

import java.util.List;

/**
 * Chooses each tick where to look, by flying many directions ahead with the game's own numbers. It only takes one if there
 * is still a way out one tick later, whether a rocket then burns or not. So there is always something left to do, and next
 * tick the same is asked again.
 */
final class Steer {
    /** Slower than this it takes a rocket, and when it only has to stay in the air only below the second. */
    private static final double FIRE_BELOW = 1.2, FIRE_LOW = 0.7;
    private static final int LOW = 6, FAILS = 5;
    private static final double SINKS = 0.17;
    private static final int TICKS = 13, ENOUGH = 24, WAIT_MOST = 16, AGAIN = 12, TRIES = 14, TRIES_ROCKET = 6;
    private static final double[] MARGINS = {0.5, 0.2, 0.02};
    /** Right at a wall there is no margin left, and it still has to find the way off it. */
    private static final double TOUCHING = -0.01;
    private static final double[] PITCHES = {0, -8, 8, -16, 16, -28, 28, -45, 45}, YAWS = {0, 15, -15, 35, -35, 70, -70, 120, -120, 180};
    /** Ways out without a rocket: turned from where we fly, up or down, and how much it turns on each tick. */
    private static final double[][] FREE = {{180, -30, 0}, {180, 0, 0}, {170, -50, 0}, {-170, -50, 0}, {90, -20, 0}, {-90, -20, 0},
        {0, -20, 9}, {0, -20, -9}, {0, 0, 12}, {0, 0, -12}, {0, -60, 0}, {180, 20, 0}, {0, -10, 25}, {0, -10, -25}};
    /** The same with one. It pushes so hard that looking back stops us within two blocks, and turning on the spot keeps us there. */
    private static final double[][] PUSHED = {{180, 0, 0}, {180, -2, 90}, {180, -10, 0}, {90, -10, 0}, {-90, -10, 0}, {0, -5, 20}, {0, -5, -20}, {0, -60, 0}, {180, -45, 90}, {180, 20, 0}, {0, 88, 0}, {0, -88, 0}};
    /** Rockets used at speed burst on us with headings this far past a multiple of 90, see Glider. */
    private static final double BURST_FROM = 61, BURST_TO = 87, BURST_SPEED = 0.9;
    private static final double[] LAUNCH = {-50, -75, -30};
    private static final double TOO_FAST = 1.75, BALL_NEAR = 4, TURN_FREE = 40, COST_TURN = 0.04, COST_LOW = 0.4;
    private static final int HIGH = 12;

    private final Land land;
    private final Glide a = new Glide(), b = new Glide(), slid = new Glide();
    private final Glide.Look turning = new Glide.Look();
    private final Glide.Look[] looks = new Glide.Look[PITCHES.length * YAWS.length];
    private final double[] scores = new double[looks.length], lasts = new double[looks.length];
    private final int[] order = new int[looks.length];
    private double[][] balls = new double[0][];
    /** The way out that worked last, for each case, to try it first. */
    private int lastFree, lastPushed;
    /** The way out kept from the tick before. */
    private double keptYaw, keptPitch, keptTurn;
    private boolean kept, touching;

    /**
     * The server flies along with a speed of its own, each tick from where we said we are, and only what that loses at a wall hurts.
     * Mostly it is the same as ours. But it pushes from the tick we use a rocket in, and we see that rocket a whole ping later.
     * This is that speed, and whether a rocket pushes there.
     */
    final Glide theirs = new Glide();
    boolean theirPush;
    private final Glide after = new Glide(), along = new Glide();
    private int watch, watchFired, watchLeft, left0;
    private boolean pushes, pushes0;
    /** Losing less than this at a wall doesn't hurt. */
    private static final double HURTS = 0.3;
    private static final double SAME = 0.15, NEAR_WALL = 0.05;
    /** Ticks after a rocket has shown up until both are as fast again. */
    private static final int LEVELS = 4;

    /** Where it looked in the tick before. */
    double lookedAt;
    /** The answer. */
    float yaw, pitch;
    boolean fire, wayOut;
    /** Without a way out: ticks until it hits something. */
    int left;

    Steer(Land land) {
        this.land = land;
        for (int i = 0; i < looks.length; i++) looks[i] = new Glide.Look();
    }

    /**
     * @param burning whether a rocket pushes us in this tick
     * @param coming  whether one was used and hasn't shown up yet
     * @param rocket  whether one may be used now
     * @param early   whether the burning one is over by the time the next would push. Only waiting needs that, flying it is fast enough then
     * @param calm    stay near the place, slowly, instead of going there
     * @param wait    ticks until a rocket used now pushes
     */
    void choose(Glide now, double tx, double ty, double tz, boolean burning, boolean coming, boolean rocket, boolean early, boolean calm, int wait, List<NetherFlight.Fireball> fireballs) {
        touching = !land.clear(now.x, now.y, now.z, MARGINS[MARGINS.length - 1]);
        if (touching) now = slides(now);
        double dx = tx - now.x, dy = ty - now.y, dz = tz - now.z, flat = Math.sqrt(dx * dx + dz * dz), far = Math.max(1, Math.sqrt(flat * flat + dy * dy));
        double yaw0 = Math.toDegrees(Math.atan2(-dx, dz)), pitch0 = -Math.toDegrees(Math.atan2(dy, Math.max(1, flat)));
        double speed = now.speed();
        ahead = yaw0;
        height = ty;
        int need = need(wait);
        watchFired = wait + LEVELS;
        watch = theirPush != burning || coming || Math.abs(theirs.vx - now.vx) + Math.abs(theirs.vz - now.vz) > SAME ? watchFired : theirPush ? LEVELS : 0;
        boolean low = (rocket && speed < FIRE_BELOW || early && calm) && land.below(now.x, now.y, now.z, need) < need;
        boolean want = low || rocket && speed < FIRE_BELOW && (calm ? now.y < ty - 5 : ty > now.y - 6 || speed < FIRE_LOW);
        follow(fireballs);
        int n = 0;
        for (double dYaw : YAWS) for (double dPitch : PITCHES) {
            Glide.Look look = looks[n].at(yaw0 + dYaw, Math.max(-80, Math.min(60, pitch0 + dPitch)));
            a.set(now);
            beside(theirs, theirPush || want, want ? watchFired : watch);
            int free = roll(look, burning, TICKS, MARGINS[0], true);
            double x = a.x - now.x, y = a.y - now.y, z = a.z - now.z, on = (x * dx + y * dy + z * dz) / far, end = a.speed();
            double score = free * 1.5 - ballCost;
            if (calm) score -= Math.sqrt((dx - x) * (dx - x) + (dy - y) * (dy - y) + (dz - z) * (dz - z)) * 0.5 + end * 2;
            else score += on * 0.6 - Math.abs(y - dy / far * on) * 0.5 - Math.abs(x * dz - z * dx) / far * 0.3;
            // Of two ways as good the one with room to fall, for when rockets fail.
            score -= (HIGH - land.overLava(a.x, a.y, a.z, HIGH)) * COST_LOW;
            if (end > TOO_FAST) score -= (end - TOO_FAST) * 20;
            // Looking back each tick holds us in place with a rocket on, but that is whirling round. A curve does as well.
            score -= Math.max(0, Math.abs(Math.IEEEremainder(look.yaw - lookedAt, 360)) - TURN_FREE) * COST_TURN;
            double past = ((look.yaw % 90) + 90) % 90;
            if ((burning || coming || want) && speed > BURST_SPEED && past > BURST_FROM && past < BURST_TO) score -= 2;
            scores[n] = score;
            lasts[n] = free;
            // Best first.
            int i = n++;
            for (; i > 0 && scores[order[i - 1]] < score; i--) order[i] = order[i - 1];
            order[i] = n - 1;
        }
        int heed = land.heed();
        // Flying where lava will be, but isn't yet, is still better than hitting something.
        while (!safely(now, burning, coming, rocket, want, wait)) {
            if (land.heed() > Land.SOON && land.fallsNear(now.x, now.z)) land.heed(Land.SOON);
            else {
                longest(now, burning, rocket);
                break;
            }
        }
        land.heed(heed);
    }

    /** Pressed against a wall, the game stops us only that way. Otherwise every direction would look as if it hit the wall first. */
    private Glide slides(Glide now) {
        double x = now.x, y = now.y, z = now.z;
        return slid.set(x, y, z, land.clear(x, y, z, x + now.vx, y, z, TOUCHING) ? now.vx : 0, land.clear(x, y, z, x, y + now.vy, z, TOUCHING) ? now.vy : 0, land.clear(x, y, z, x, y, z + now.vz, TOUCHING) ? now.vz : 0);
    }

    /** Whether there is a direction after which there still is a way out. */
    private boolean safely(Glide now, boolean burning, boolean coming, boolean rocket, boolean want, int wait) {
        int ticks = ENOUGH + Math.min(WAIT_MOST, wait);
        // One rocket may fail, and still be missed only after a while.
        strict = true;
        if (take(now, MARGINS[0], ticks + Math.min(WAIT_MOST, wait) + AGAIN, burning, coming, want)) return true;
        want |= rocket && !burning;
        for (double margin : MARGINS) if (take(now, margin, ticks, burning, coming, want)) return true;
        strict = false;
        for (double margin : MARGINS) {
            if (take(now, margin, ticks, burning, coming, want)) return true;
            // Without a rocket there is nothing left, but with one there is.
            if (margin < MARGINS[0] && rocket && !burning && push(now, margin)) return true;
        }
        strict = true;
        // Without a rocket it only sinks like that, and one on its way may have failed. Down on a floor that is fine right after the start.
        boolean room = land.overLava(now.x, now.y, now.z, HIGH) == HIGH && (begins || land.below(now.x, now.y, now.z, need(wait)) == need(wait));
        if ((burning || coming && room) && brakes(now, burning)) return true;
        strict = false;
        if (!touching) return false;
        return take(now, TOUCHING, ticks, burning, coming, want) || rocket && !burning && push(now, TOUCHING);
    }

    /** From here on the next flight ahead looks after the server's speed too, for so many ticks. */
    private void beside(Glide from, boolean push, int ticks) {
        along.set(from);
        pushes = push;
        watchLeft = ticks;
    }

    /** Whether the server hits nothing in the tick that takes us to b, with or without a rocket used in it. What follows goes on from there. */
    private boolean first(Glide.Look look, boolean fired) {
        pushes0 = theirPush || fired;
        left0 = fired ? watchFired : watch;
        after.set(theirs);
        if (left0 > 0 && bumps(look, pushes0, after, b.x, b.y, b.z)) return false;
        if (!strict) return true;
        // What we say comes a little late now and then, and it flies on for one more tick from the same place.
        along.set(left0 > 0 ? after : theirs);
        if (left0 == 0) bumps(look, pushes0, along, b.x, b.y, b.z);
        return !bumps(look, pushes0, along, b.x, b.y, b.z);
    }
    private final Glide late = new Glide();
    private boolean strict;

    /** Its rocket is over a ping before ours, and nobody says so. Then it flies on as it was, whatever we do to stop. */
    private boolean over(Glide.Look look, boolean burning, double margin) {
        if (!theirEnd) return true;
        after.set(theirs);
        pushes0 = false;
        left0 = watchFired;
        return !bumps(look, false, after, b.x, b.y, b.z) && out(burning, watchFired, margin);
    }
    private final Glide.Look bent = new Glide.Look();
    /** Whether it took off from the ground only a moment ago. */
    boolean begins;
    /** Whether that rocket may be over there by now. */
    boolean theirEnd;

    /** Whether the server gets through the next tick with a direction from somewhere else. */
    boolean unhurt(Glide now, float yaw, float pitch, boolean burning, boolean fire) {
        b.set(now);
        b.step(bent.at(yaw, pitch));
        strict = true;
        Glide.Look look = bent.at(yaw, pitch);
        if (!first(look, fire)) return false;
        if (burning) b.push(look);
        return out(burning, LEVELS, MARGINS[2]) && over(look, burning, MARGINS[2]);
    }

    /** One tick of the server from where we are then. Returns whether it hurts. */
    boolean bumps(Glide.Look look, boolean push, Glide their, double x, double y, double z) {
        if (push) their.push(look);
        their.step(look);
        double fast = Math.hypot(their.vx, their.vz);
        if (fast < HURTS || land.clear(x, y, z, x + their.vx, y + their.vy, z + their.vz, NEAR_WALL)) return false;
        // Up and down come first in the game, then the faster of the two others.
        double ny = land.clear(x, y, z, x, y + their.vy, z, 0) ? y + their.vy : y, nx = x, nz = z;
        boolean xFirst = Math.abs(their.vx) >= Math.abs(their.vz);
        for (int i = 0; i < 2; i++) {
            if (xFirst == (i == 0)) {
                if (land.clear(nx, ny, nz, nx + their.vx, ny, nz, NEAR_WALL)) nx += their.vx;
                else their.vx = 0;
            } else if (land.clear(nx, ny, nz, nx, ny, nz + their.vz, NEAR_WALL)) nz += their.vz;
            else their.vz = 0;
        }
        return fast - Math.hypot(their.vx, their.vz) > HURTS;
    }

    /**
     * Looking nearly straight up or down takes away the speed to the sides within some ticks, and only losing that hurts. Changing
     * between the two keeps the height, and what is left to the side is slower than what hurts. So with a rocket on it gets on
     * also where it is too narrow for anything else.
     */
    private boolean brakes(Glide now, boolean burning) {
        if (!theirPush && watch == 0) return false;
        int up = 1;
        for (; up <= UP; up++) {
            int x = (int) Math.floor(now.x), y = (int) Math.floor(now.y) + up, z = (int) Math.floor(now.z);
            if (land.lava(x, y, z)) return false;
            if (!land.swims(x, y, z)) break;
        }
        boolean dry = land.overLava(now.x, now.y, now.z, HIGH) == HIGH, down = dry && now.y + now.vy > height && land.below(now.x, now.y, now.z, DOWN) == DOWN;
        // Best without touching the roof or the floor, which only stops it.
        for (int k = 0; k < 4; k++) {
            boolean dives = down == (k % 2 == 0);
            if (dives && !dry) continue;
            for (double turned : YAWS) {
                turning.at(ahead + turned, dives ? -CREEP : CREEP);
                if (land.clear(now.x, now.y, now.z, now.x + turning.x * CREEPS, now.y, now.z + turning.z * CREEPS, MARGINS[2]) && braked(now, burning, k < 2)) return true;
            }
        }
        turning.at(now.yaw(), -88);
        return braked(now, burning, false);
    }
    private static final double CREEP = -80, CREEPS = 5;
    private static final int DOWN = 4;
    private double ahead, height;

    private boolean braked(Glide now, boolean burning, boolean free) {
        b.set(now);
        if (bumps(turning, false, b, now.x, now.y, now.z)) return false;
        b.set(now);
        b.step(turning);
        boolean clear = land.clear(now.x, now.y, now.z, b.x, b.y, b.z, 0);
        if (free) {
            // Where it looks now shows in the tick after this one.
            if (!clear) return false;
            a.set(b);
            if (burning) a.push(turning);
            if (!land.clear(b.x, b.y, b.z, b.x + a.vx, b.y + a.vy, b.z + a.vz, 0)) return false;
        }
        if (!clear) b.set(now);
        if (!first(turning, false)) return false;
        answer(turning, false, true);
        return true;
    }
    private static final int UP = 8;

    /** With no way out: a rocket used now must not throw the server's side into a wall. Above lava it is worth that. */
    private void fires(Glide now) {
        strict = true;
        turning.at(yaw, pitch);
        b.set(now);
        b.step(turning);
        if (first(turning, true) && rolls(now) >= Math.min(watchFired, left)) return;
        fire = land.overLava(now.x, now.y, now.z, HIGH) < HIGH;
        if (fire) up(now, true);
    }

    /** Ticks the server's side gets on without hurting when a rocket is used now, before we see it. */
    private int rolls(Glide now) {
        a.set(now);
        beside(theirs, true, watchFired);
        return turn(yaw, pitch, keptTurn, false, watchFired, MARGINS[2]);
    }

    /** Room below for some rockets that fail, one after the other. */
    static int need(int wait) { return LOW + (int) (FAILS * (wait + NetherFlight.ROCKET_LATE) * SINKS); }

    private boolean take(Glide now, double margin, int ticks, boolean burning, boolean coming, boolean want) {
        int spare = -1, tried = 0;
        for (int k = 0; k < order.length && tried < (spare < 0 ? TRIES : TRIES_ROCKET); k++) {
            Glide.Look look = looks[order[k]];
            b.set(now);
            b.step(look);
            if (!land.clear(now.x, now.y, now.z, b.x, b.y, b.z, margin)) continue;
            if (!first(look, false)) continue;
            if (burning) b.push(look);
            tried++;
            if (!out(false, ticks, margin) || (burning || coming) && !out(true, ENOUGH, margin) || strict && !over(look, burning, margin)) continue;
            if (!want || first(look, true) && out(false, watchFired, margin) && out(true, ENOUGH, margin)) {
                answer(look, want, true);
                return true;
            }
            if (spare < 0) spare = order[k];
        }
        if (spare < 0) return false;
        answer(looks[spare], false, true);
        return true;
    }

    /** A direction that only works once a rocket pushes. */
    private boolean push(Glide now, double margin) {
        for (int k = 0; k < TRIES; k++) {
            Glide.Look look = looks[order[k]];
            b.set(now);
            b.step(look);
            if (!land.clear(now.x, now.y, now.z, b.x, b.y, b.z, margin) || !first(look, true) || !out(true, ENOUGH, margin)) continue;
            answer(look, true, false);
            return true;
        }
        return false;
    }

    /** No way out is known: whatever stays free the longest, first of all the way out kept from before, and a rocket to have a choice again. */
    private void longest(Glide now, boolean burning, boolean rocket) {
        double most = -1;
        double margin = touching ? TOUCHING : MARGINS[MARGINS.length - 1];
        if (kept) {
            a.set(now);
            beside(theirs, theirPush, watch);
            most = turn(keptYaw, keptPitch, keptTurn, burning, ENOUGH, margin) + 0.5;
            yaw = (float) keptYaw;
            pitch = (float) keptPitch;
        }
        double heading = now.yaw();
        for (double[] way : burning ? PUSHED : FREE) {
            a.set(now);
            beside(theirs, theirPush, watch);
            int free = turn(heading + way[0], way[1], way[2], burning, ENOUGH, margin);
            if (free <= most) continue;
            most = free;
            yaw = (float) (heading + way[0]);
            pitch = (float) way[1];
            keptTurn = way[2];
        }
        for (Glide.Look look : looks) {
            a.set(now);
            beside(theirs, theirPush, watch);
            int free = roll(look, burning, ENOUGH, margin, false);
            if (free <= most) continue;
            most = free;
            yaw = look.yaw;
            pitch = look.pitch;
            keptTurn = 0;
        }
        keep(yaw + keptTurn, pitch, keptTurn);
        left = (int) most;
        fire = rocket && !burning;
        wayOut = false;
        if (fire) fires(now);
        else if (theirPush && hurts(now, false)) up(now, false);
    }

    /** Whether the server's side is thrown into a wall in this tick, looking where it does. */
    private boolean hurts(Glide now, boolean fired) {
        strict = true;
        turning.at(yaw, pitch);
        b.set(now);
        b.step(turning);
        return !first(turning, fired);
    }

    /** Nothing to the side is free, and a rocket pushes there. Upwards it hurts nobody. */
    private void up(Glide now, boolean fired) {
        float y = yaw, p = pitch;
        pitch = UPWARDS;
        if (hurts(now, fired)) {
            yaw = y;
            pitch = p;
        }
    }
    private static final float UPWARDS = -88;

    private void answer(Glide.Look look, boolean fire, boolean wayOut) {
        yaw = look.yaw;
        pitch = look.pitch;
        this.fire = fire;
        this.wayOut = wayOut;
    }

    private void keep(double yaw, double pitch, double turn) {
        keptYaw = yaw;
        keptPitch = pitch;
        keptTurn = turn;
        kept = true;
    }

    /** Whether some way out from b stays free. */
    private boolean out(boolean pushed, int ticks, double margin) {
        double[][] ways = pushed ? PUSHED : FREE;
        int first = pushed ? lastPushed : lastFree;
        double heading = b.yaw();
        for (int i = -1; i < ways.length; i++) {
            if (i == first) continue;
            int k = i < 0 ? first : i;
            double[] way = ways[k];
            a.set(b);
            beside(after, pushes0, left0);
            if (turn(heading + way[0], way[1], way[2], pushed, ticks, margin) < ticks) continue;
            if (pushed) lastPushed = k;
            else {
                lastFree = k;
                keep(heading + way[0], way[1], way[2]);
            }
            return true;
        }
        return false;
    }

    /** Flies a on and returns the ticks it stays free. */
    private int turn(double yaw, double pitch, double turn, boolean pushed, int ticks, double margin) {
        turning.at(yaw, pitch);
        if (turn == 0) return roll(turning, pushed, ticks, margin, false);
        for (int t = 0; t < ticks; t++) {
            if (t > 0) turning.at(yaw + turn * t, pitch);
            if (roll(turning, pushed, 1, margin, false) == 0) return t;
        }
        return ticks;
    }

    /** On the ground: the direction with the most room to fly off with a rocket, rather towards where we want to go. */
    void launch(Glide now, double tx, double tz) {
        double yaw0 = Math.toDegrees(Math.atan2(-(tx - now.x), tz - now.z)), most = -1;
        for (int k = 0; k < 16; k++) for (double p : LAUNCH) {
            double turned = (k % 2 == 0 ? k / 2 : -(k + 1) / 2) * 22.5;
            a.set(now.x, now.y + 1, now.z, 0, 0, 0);
            double score = turn(yaw0 + turned, p, 0, true, ENOUGH, MARGINS[2]) - Math.abs(turned) / 90;
            if (score <= most) continue;
            most = score;
            yaw = (float) (yaw0 + turned);
            pitch = (float) p;
        }
        fire = false;
    }

    private double ballCost;

    private int roll(Glide.Look look, boolean pushed, int ticks, double margin, boolean watchBalls) {
        if (watchBalls) ballCost = 0;
        for (int t = 0; t < ticks; t++) {
            double x = a.x, y = a.y, z = a.z;
            a.step(look);
            if (!land.clear(x, y, z, a.x, a.y, a.z, margin)) {
                a.x = x;
                a.y = y;
                a.z = z;
                return t;
            }
            if (watchBalls) for (double[] ball : balls) {
                double bx = ball[t * 3] - a.x, by = ball[t * 3 + 1] - a.y, bz = ball[t * 3 + 2] - a.z, d = Math.sqrt(bx * bx + by * by + bz * bz);
                if (d < BALL_NEAR) ballCost = Math.max(ballCost, (BALL_NEAR - d) * 10);
            }
            if (watchLeft > 0) {
                watchLeft--;
                if (bumps(look, pushes, along, a.x, a.y, a.z) || strict && bumps(look, pushes, late.set(along), a.x, a.y, a.z)) return t;
            }
            if (pushed) a.push(look);
        }
        return ticks;
    }

    /** Where the fireballs will be. They get faster along the way they fly. */
    private void follow(List<NetherFlight.Fireball> fireballs) {
        balls = new double[fireballs.size()][];
        for (int i = 0; i < balls.length; i++) {
            var ball = fireballs.get(i);
            double x = ball.x(), y = ball.y(), z = ball.z(), vx = ball.vx(), vy = ball.vy(), vz = ball.vz();
            double speed = Math.max(1e-6, Math.sqrt(vx * vx + vy * vy + vz * vz)), ax = vx / speed * 0.1, ay = vy / speed * 0.1, az = vz / speed * 0.1;
            balls[i] = new double[TICKS * 3];
            for (int t = 0; t < TICKS; t++) {
                balls[i][t * 3] = x += vx;
                balls[i][t * 3 + 1] = y += vy;
                balls[i][t * 3 + 2] = z += vz;
                vx = (vx + ax) * 0.95;
                vy = (vy + ay) * 0.95;
                vz = (vz + az) * 0.95;
            }
        }
    }
}
