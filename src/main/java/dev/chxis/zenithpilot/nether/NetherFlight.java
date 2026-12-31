package dev.chxis.zenithpilot.nether;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One flight through the nether, from where the bot is to near a place. Once per tick it is told how things are and answers
 * what to do. It never stops without saying why, and knows nothing of ZenithProxy, so the simulator in the tests flies with
 * this same code.
 */
public final class NetherFlight {
    public enum Kind {
        FLY,
        /** Don't move at all in this tick, like the game does where the land isn't loaded. */
        HOLD,
        LOG_OUT
    }

    /**
     * How things are at the start of a tick.
     * @param rocket    whether a rocket of ours is burning now
     * @param rockets   how many we have
     * @param wearLeft  what the elytra we wear can still take
     * @param spares    other elytras worth wearing
     * @param pingTicks from sending something to its answer
     * @param movedBack whether the server moved us since the last tick
     */
    public record Now(double x, double y, double z, double vx, double vy, double vz, boolean onGround, boolean inLava, boolean gliding,
                      boolean rocket, double health, int rockets, int wearLeft, int spares, int pingTicks, boolean movedBack, List<Fireball> fireballs) { }

    public record Fireball(double x, double y, double z, double vx, double vy, double vz) { }

    /**
     * @param swap     put on another elytra, from another place in the inventory than the last time
     * @param why      for LOG_OUT, what to tell the user
     * @param comeBack for LOG_OUT, whether joining again after some minutes and going on is worth it
     */
    public record Order(Kind kind, float yaw, float pitch, boolean jump, boolean rocket, boolean swap, String why, boolean comeBack) { }

    /** One more fireball still leaves something. */
    static final int HEALTH_OUT = 10, ROCKETS_KEPT = 8, WEAR_CHANGE = 40, WEAR_BROKEN = 1;
    /** Ticks after which a rocket that was used and doesn't show up counts as failed, on top of the ping. */
    static final int ROCKET_LATE = 8;
    private static final int ROUTE_EVERY = 20, ROUTE_SOON = 5, ROUTE_CALM = 600, STRAYED = 24, SEARCH_SHARE = 5;
    /** Blocks of known land ahead below which it looks for another way, waits, and goes on again. */
    private static final int LOOK_AHEAD_BELOW = 60, WAIT_AHEAD = 28, GO_AHEAD = 44;
    private static final int GO_AROUND = 200, WAIT_MOST = 2400, GOING_WELL = 200, COME_BACKS = 3, COME_BACK_NEW = 500;
    private static final int BACKS_FEW = 3, BACKS_FEW_TICKS = 200, BACKS_MANY = 10, BACKS_MANY_TICKS = 1200;
    private static final int NO_PROGRESS = 1200, NO_NEARER = 24000, STRIKES = 3, NEARER = 8, NEW_LAND = 30;
    private static final int BOXED_IN = 1200, CLOSED = 600, BOXED_NEAR = 6;
    private static final int LOOK_AHEAD = 11, UNDER_CEILING = 5, SHORTEST_BURN = 40, FIRE_AGAIN = 6, STOP_BEFORE = 2, STOP_MOST = 60, SWAP_LATE = 4, SWAP_AGAIN = 6, TIDY_EVERY = 100;
    private static final long NO_CHUNK = Long.MIN_VALUE;
    private static final double SEE_MARGIN = 0.4;

    private final Land land;
    private final Router router;
    private final Steer steer;
    private final Squeeze squeeze;
    private final double goalX, goalZ, tolerance;
    private double lowest, highest = Land.HEIGHT;
    private final Glide glide = new Glide();
    private final Glide.Look look = new Glide.Look();
    private final List<double[]> avoid = new ArrayList<>();
    private final ArrayDeque<Integer> backs = new ArrayDeque<>();

    private int ticks;
    private boolean jumped, arrived, mayStop = true;
    private int stopped;
    private String over;
    private boolean coming;
    private int sinceFired, failed, burned, swapping;
    private double[][] way = new double[0][];
    private boolean wayArrives;
    /** Whether the last search began with the way out of a closed room, and how many points of the way that is. */
    private boolean squeezing;
    private int narrow;
    private int at, sinceAsked = 1000, askedAt;
    /** Ticks to leave between two searches when they take long, so that one core has time for other things. */
    private int searchTook;
    private boolean waiting;
    /** Ticks it waited for each chunk. */
    private final Map<Long, Integer> waitedFor = new HashMap<>();
    private int waitedInAll, going, held, slowUntil, comeBacks;
    private double[] rest, newRest;
    private double nearest = Double.MAX_VALUE, cameBackAt = Double.MAX_VALUE, boxX, boxZ;
    private int nearerAt, newLandAt, landThen, strikes, boxedSince, closedSince;
    private double tx, ty, tz;
    private double fellFrom = -1;
    private String doing = "Starting";

    /** @param tolerance how near is near enough, in nether blocks, at least 8 */
    public NetherFlight(Land land, double goalX, double goalZ, double tolerance) { this(land, goalX, goalZ, tolerance, new RouteThread()); }

    NetherFlight(Land land, double goalX, double goalZ, double tolerance, Router router) {
        this.land = land;
        this.router = router;
        this.goalX = goalX;
        this.goalZ = goalZ;
        this.tolerance = Math.max(8, tolerance);
        steer = new Steer(land);
        squeeze = new Squeeze(land);
    }

    /**
     * Whether it may stand still in the air for up to three seconds when that is all that is left before hitting something.
     * FlyModule does the same next to land that hasn't loaded, and there 2b2t takes it. Elsewhere nobody has tried.
     */
    public void mayStop(boolean may) { mayStop = may; }

    /** The goal is only between these heights. The nether has several floors, and without this it may arrive on any of them. */
    public void between(double lowest, double highest) {
        this.lowest = lowest;
        this.highest = highest;
    }

    /** It is near the goal and circles there until someone else takes over. */
    public boolean arrived() { return arrived; }
    /** Why it can't go on, or null. */
    public String over() { return over; }
    public String doing() { return doing; }
    /** Blocks left as the crow flies. */
    public double left(double x, double z) { return Math.max(0, Math.hypot(x - goalX, z - goalZ) - tolerance); }
    /** Rockets in a row that never pushed. */
    int failed() { return failed; }
    boolean waiting() { return waiting; }
    boolean wayOut() { return steer.wayOut; }
    double[][] way() { return way; }

    /** Joined again after a break, somewhere in the air. What was seen before is still known. */
    public void rejoined() {
        land.leftAll();
        jumped = coming = waiting = false;
        way = new double[0][];
        rest = null;
        waitedFor.clear();
        waitedInAll = held = closedSince = narrow = 0;
        backs.clear();
        boxedSince = nearerAt = newLandAt = ticks;
    }

    public void close() { router.close(); }

    public Order tick(Now now) {
        ticks++;
        sinceAsked++;
        if (over != null) return out(over, false);
        glide.set(now.x, now.y, now.z, now.vx, now.vy, now.vz);
        String wrong = wrong(now);
        if (wrong != null) return out(wrong, false);
        if (now.movedBack) movedBack();
        if (backs.size() >= BACKS_MANY) return again("The server moved it back " + BACKS_MANY + " times in a minute");
        if (!land.ready(now.x, now.z)) return hold(now);
        held = 0;
        if (ticks % TIDY_EVERY == 0) land.tidy(now.x, now.z);
        rockets(now);
        way(now);
        if (!arrived && Math.hypot(now.x - goalX, now.z - goalZ) <= tolerance && now.y >= lowest - RouteSearch.CELL && now.y <= highest + RouteSearch.CELL) {
            arrived = true;
            rest = null;
        }
        wrong = progress(now);
        if (wrong != null) return out(wrong, false);
        if (now.gliding || now.onGround || now.inLava || fellFrom < now.y) fellFrom = now.y;
        if (deadlyFall(now)) return again("It fell and couldn't open the elytra again");
        if (waitedInAll > WAIT_MOST) return again("The land ahead doesn't load");
        return fly(now);
    }

    private String wrong(Now now) {
        if (now.health <= HEALTH_OUT) return "Only " + (int) Math.ceil(now.health) + " health left";
        if (now.rockets <= ROCKETS_KEPT && !arrived) return "Only " + now.rockets + " rockets left";
        if (now.wearLeft <= WEAR_BROKEN && now.spares == 0) return "No elytra left";
        return null;
    }

    /** Whether hitting the ground in the next two ticks costs too much. The server only knows us to be where we last said we are. */
    private boolean deadlyFall(Now now) {
        double soon = now.y + 2 * now.vy - 0.3;
        return !now.gliding && now.vy < 0 && now.health - (fellFrom - soon - 3) <= HEALTH_OUT && land.below(now.x, now.y, now.z, 6) < now.y - soon;
    }

    private Order out(String why, boolean comeBack) {
        if (!comeBack) over = why;
        doing = why;
        return new Order(Kind.LOG_OUT, 0, 0, false, false, false, why, comeBack);
    }

    private Order again(String why) {
        cameBackAt = nearest;
        return ++comeBacks > COME_BACKS ? out(why + ", also after joining again", false) : out(why, true);
    }

    private Order hold(Now now) {
        doing = "Waiting for the world to load";
        jumped = false;
        if (++held > WAIT_MOST) return again("The land here doesn't load");
        return new Order(Kind.HOLD, (float) glide.yaw(), 0, false, false, swap(now), null, false);
    }

    private void movedBack() {
        backs.add(ticks);
        while (ticks - backs.peek() > BACKS_MANY_TICKS) backs.poll();
        if (backs.stream().filter(t -> ticks - t <= BACKS_FEW_TICKS).count() >= BACKS_FEW) slowUntil = ticks + BACKS_FEW_TICKS;
        // The old way may start on the other side of a wall now.
        sinceAsked = ROUTE_CALM;
    }

    private void rockets(Now now) {
        if (now.rocket) {
            if (burned == 0) coming = false;
            burned++;
            failed = 0;
        } else burned = 0;
        if (coming && ++sinceFired > now.pingTicks + ROCKET_LATE) {
            coming = false;
            failed++;
        }
    }

    // ---- the way ----

    private void way(Now now) {
        var found = router.take();
        if (found != null) {
            newRest = found.rest();
            searchTook = (int) (found.nanos() / 1_000_000 * SEARCH_SHARE / 50);
            // An old way is better than none, but not for long.
            if (found.points().length > 0) {
                way = found.points();
                narrow = 0;
                if (squeezing) {
                    double[][] first = squeeze.to(way[0]), rest = way;
                    narrow = first.length;
                    way = Arrays.copyOf(first, narrow + rest.length);
                    System.arraycopy(rest, 0, way, narrow, rest.length);
                }
                wayArrives = found.arrives();
                at = 0;
                closedSince = 0;
            } else {
                way = new double[0][];
                // Everything it can get to is known. Unless one of the chunks that didn't come does now.
                if (closedSince == 0 && !found.cut()) closedSince = ticks;
                lookAgain();
            }
        }
        nearestPoint(now);
        if (at >= narrow) narrow = 0;
        int last = at;
        while (last + 1 < way.length && land.ready(way[last + 1][0], way[last + 1][2])) last++;
        int ahead = way.length == 0 ? 0 : (last - at) * RouteSearch.CELL;
        boolean lost = way.length == 0 || distance(now, way[at]) > STRAYED;
        // Otherwise it keeps to the one it has. Going back and forth between two that are almost as good gets nowhere.
        // Where the old way ended there is land now.
        boolean news = !lost && !wayArrives && land.count() != askedAt && land.ready(way[way.length - 1][0], way[way.length - 1][2]);
        if (!router.busy() && sinceAsked >= Math.max(closedSince > 0 ? ROUTE_EVERY : lost || news ? ROUTE_SOON : ahead < LOOK_AHEAD_BELOW || ticks % ROUTE_EVERY == 0 && blocked() ? ROUTE_EVERY : ROUTE_CALM, searchTook)) {
            squeezing = narrow > 0 || closedSince > 0;
            double[][] starts = squeezing ? squeeze.starts(now.x, now.y, now.z) : starts(now);
            if (starts.length > 0) {
                sinceAsked = 0;
                askedAt = land.count();
                avoid.removeIf(p -> p[3] < ticks);
                router.ask(new RouteSearch.Want(land, starts, goalX, goalZ, Math.max(6, tolerance - 3), List.copyOf(avoid), lowest, highest));
            }
        }
        boolean open = way.length > 0 && wayArrives && last == way.length - 1;
        waiting = !open && ahead < (waiting ? GO_AHEAD : WAIT_AHEAD);
        if (!waiting) {
            if (++going > GOING_WELL) waitedInAll = 0;
            return;
        }
        going = 0;
        if (closedSince > 0) return;
        waitedInAll++;
        // Counted for each chunk, also when it goes back and forth in front of it in between.
        boolean more = last + 1 < way.length;
        int x = more ? Land.chunk(way[last + 1][0]) : 0, z = more ? Land.chunk(way[last + 1][2]) : 0;
        if (waitedFor.merge(more ? (long) x << 32 | z & 0xFFFFFFFFL : NO_CHUNK, 1, Integer::sum) < GO_AROUND) return;
        if (more) {
            waitedFor.remove((long) x << 32 | z & 0xFFFFFFFFL);
            if (land.seen(x, z) == null) land.missing(x, z);
        } else lookAgain();
    }

    private void lookAgain() {
        waitedFor.clear();
        land.lookAgain();
    }

    private void nearestPoint(Now now) {
        double best = Double.MAX_VALUE;
        int from = Math.max(0, at - 6), to = Math.min(way.length, at + 16);
        for (int i = from; i < to; i++) {
            double d = distance(now, way[i]);
            if (d < best) {
                best = d;
                at = i;
            }
        }
    }

    private static double distance(Now now, double[] p) {
        double x = p[0] - now.x, y = p[1] - now.y, z = p[2] - now.z;
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Whether something is in the way now that wasn't. */
    private boolean blocked() {
        for (int i = Math.max(at + 1, narrow); i < way.length; i++) if (!free(way[i])) return true;
        return false;
    }

    private boolean free(double[] p) {
        int x = RouteSearch.cell(p[0]), y = RouteSearch.cell(p[1]), z = RouteSearch.cell(p[2]);
        var c = land.seen(x >> 2, z >> 2);
        return c == null || (c.free[(z & 3) * 4 + (x & 3)] >>> y & 1) != 0;
    }

    /** The free cells around that we get to in a straight line, or if there are none all free ones. */
    private double[][] starts(Now now) {
        int cx = RouteSearch.cell(now.x), cy = RouteSearch.cell(now.y), cz = RouteSearch.cell(now.z);
        List<double[]> seen = new ArrayList<>(), any = new ArrayList<>();
        for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++) {
            var c = land.seen(cx + dx >> 2, cz + dz >> 2);
            if (c == null) continue;
            int free = c.free[(cz + dz & 3) * 4 + (cx + dx & 3)];
            for (int dy = -3; dy <= 3; dy++) {
                int y = cy + dy;
                if (y < 1 || y > 30 || (free >>> y & 1) == 0) continue;
                double[] p = {RouteSearch.middle(cx + dx), RouteSearch.level(y), RouteSearch.middle(cz + dz), 0};
                p[3] = distance(now, p);
                (land.sees(now.x, now.y, now.z, p[0], p[1], p[2], 0.02) ? seen : any).add(p);
            }
        }
        return (seen.isEmpty() ? any : seen).toArray(new double[0][]);
    }

    /** What is wrong when it gets nowhere, or null. */
    private String progress(Now now) {
        if (arrived) return null;
        double d = Math.hypot(now.x - goalX, now.z - goalZ);
        if (d < nearest - NEARER) {
            nearest = d;
            nearerAt = newLandAt = ticks;
            strikes = 0;
            if (d < cameBackAt - COME_BACK_NEW) comeBacks = 0;
        }
        if (land.size() > landThen + NEW_LAND) {
            landThen = land.size();
            newLandAt = ticks;
        }
        // Waiting for land has its own end.
        if (waiting && waitedInAll > 0) newLandAt++;
        if (!now.onGround && Math.hypot(now.x - boxX, now.z - boxZ) > BOXED_NEAR || boxedSince == 0) {
            boxX = now.x;
            boxZ = now.z;
            boxedSince = ticks;
        }
        String no = "Found no way to the goal. The nearest it came is " + (int) nearest + " blocks";
        if (closedSince > 0 && ticks - closedSince > CLOSED) return no;
        if (now.onGround && ticks - boxedSince > BOXED_IN) return "There is no room to take off";
        if (ticks - newLandAt <= NO_PROGRESS && ticks - nearerAt <= NO_NEARER) return null;
        if (++strikes > STRIKES || ticks - nearerAt > NO_NEARER) return no;
        newLandAt = ticks;
        avoid.add(new double[]{now.x, now.y, now.z, ticks + 2 * NO_PROGRESS});
        lookAgain();
        return null;
    }

    // ---- flying ----

    private void aim(Now now, boolean stay) {
        if (stay) {
            if (rest == null || !land.sees(now.x, now.y, now.z, rest[0], rest[1], rest[2], 0.1))
                rest = newRest != null && land.sees(now.x, now.y, now.z, newRest[0], newRest[1], newRest[2], 0.1) ? newRest : rest != null ? rest : new double[]{now.x, now.y, now.z};
            tx = rest[0];
            ty = rest[1] + Math.max(0, lift(now));
            tz = rest[2];
            return;
        }
        rest = null;
        int to = Math.min(way.length - 1, at + 1);
        for (int i = Math.min(way.length - 1, at + LOOK_AHEAD); i > at; i--) {
            if (!land.sees(now.x, now.y, now.z, way[i][0], way[i][1], way[i][2], SEE_MARGIN)) continue;
            to = i;
            break;
        }
        tx = way[to][0];
        ty = way[to][1];
        tz = way[to][2];
    }

    /** Waiting is best done high up, so that there is time for another rocket when one fails. */
    private int lift(Now now) {
        int need = Steer.need(now.pingTicks), below = land.below(rest[0], rest[1], rest[2], need);
        if (below >= need) return 0;
        // Only as far as the cells are free. Up a narrow shaft there may be no way back.
        int x = RouteSearch.cell(rest[0]), y = RouteSearch.cell(rest[1]), z = RouteSearch.cell(rest[2]), above = 0;
        var c = land.seen(x >> 2, z >> 2);
        while (c != null && y + above < 30 && (c.free[(z & 3) * 4 + (x & 3)] >>> y + above + 1 & 1) != 0) above++;
        return Math.min(need - below, above * RouteSearch.CELL - UNDER_CEILING);
    }

    /** Falling with a broken one it doesn't wait to hear whether that worked. The next one comes from another place, so it can't do harm. */
    private boolean swap(Now now) {
        if (swapping > 0) swapping--;
        boolean broken = now.wearLeft <= WEAR_BROKEN;
        if (now.spares == 0 || !broken && (now.wearLeft > WEAR_CHANGE || !steer.wayOut || now.inLava)) return false;
        if (swapping > (broken && now.spares > 1 ? Math.max(0, now.pingTicks + SWAP_LATE - SWAP_AGAIN) : 0)) return false;
        swapping = now.pingTicks + SWAP_LATE;
        return true;
    }

    private Order fly(Now now) {
        boolean stay = arrived || waiting || way.length == 0 || ticks < slowUntil;
        doing = arrived ? "Circling at the goal" : ticks < slowUntil ? "Going slowly, the server moved it back" : closedSince > 0 ? "Looking for a way" : stay ? "Waiting for land to load" : "Flying";
        aim(now, stay);
        boolean swap = swap(now);
        // Jump has to be let go before it can be pressed again. Right after landing it is a tick in the air, and a glide
        // begun there ends at once.
        boolean landed = !now.onGround && now.vy > -0.2 && now.y - Math.floor(now.y) < 0.3 && land.below(now.x, now.y, now.z, 2) < 2;
        boolean jump = !now.gliding && !jumped && !landed;
        if (now.onGround) {
            steer.launch(glide, tx, tz);
            return order(jump, false, swap);
        }
        // When it gets tight it doesn't wait to hear that one failed. Two at once push no faster than one.
        boolean mayFire = now.gliding && !now.rocket && now.rockets > 0 && (!coming || !steer.wayOut && sinceFired >= FIRE_AGAIN);
        if (now.inLava) {
            // Straight up and out. Holding jump helps.
            steer.yaw = (float) Math.toDegrees(Math.atan2(-(tx - now.x), tz - now.z));
            steer.pitch = -85;
            return order(now.gliding || jump, mayFire, swap);
        }
        boolean early = now.gliding && burned > SHORTEST_BURN - now.pingTicks && !coming && now.rockets > 0;
        steer.choose(glide, tx, ty, tz, now.rocket, coming, mayFire, early, stay, now.pingTicks, now.fireballs);
        // Right before hitting something it stops in the air until the rocket that is on its way pushes.
        boolean stop = mayStop && now.gliding && !steer.wayOut && steer.left <= STOP_BEFORE && (coming || steer.fire) && stopped < STOP_MOST;
        stopped = stop ? stopped + 1 : steer.wayOut ? 0 : stopped;
        if (stop) return new Order(Kind.HOLD, steer.yaw, steer.pitch, false, order(false, steer.fire, swap).rocket, swap, null, false);
        glide.step(look.at(steer.yaw, steer.pitch));
        if (!land.readyAround(glide.x, glide.z, Land.HALF + 0.1)) {
            jumped = jump;
            return new Order(Kind.HOLD, steer.yaw, steer.pitch, false, false, false, null, false);
        }
        return order(jump, steer.fire, swap);
    }

    private Order order(boolean jump, boolean rocket, boolean swap) {
        jumped = jump;
        if (rocket) {
            coming = true;
            sinceFired = 0;
        }
        return new Order(Kind.FLY, steer.yaw, steer.pitch, jump, rocket, swap, null, false);
    }
}
