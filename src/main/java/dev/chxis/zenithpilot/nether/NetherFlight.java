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

    /** What to hold the use key on, in the main hand. Changing it or using a rocket means beginning again. */
    public enum Use { NOTHING, FOOD, GOLDEN_APPLE, ENCHANTED_APPLE, FIRE_POTION }

    /**
     * @param extra     what golden apples and totems put on top of the health
     * @param food      0 to 20
     * @param fireproof ticks of fire resistance left
     * @param burning   whether we are on fire
     */
    public record Body(double health, double extra, int food, double saturation, int fireproof, boolean burning) { }

    /**
     * How many we have.
     * @param food        something ordinary that is good to eat
     * @param totems      with the one in the hand
     * @param totemInHand whether one is in either hand, where it has to be to work
     */
    public record Bag(int food, int apples, int enchanted, int potions, int totems, boolean totemInHand) { }

    /**
     * How things are at the start of a tick.
     * @param rocket    whether a rocket of ours is burning now
     * @param rockets   how many we have
     * @param wearLeft  what the elytra we wear can still take
     * @param spares    other elytras worth wearing
     * @param pingTicks from sending something to its answer
     * @param movedBack whether the server moved us since the last tick
     * @param popped    whether a totem saved us since the last tick
     */
    public record Now(double x, double y, double z, double vx, double vy, double vz, boolean onGround, boolean inLava, boolean gliding,
                      boolean rocket, Body body, Bag bag, int rockets, int wearLeft, int spares, int pingTicks, boolean movedBack, boolean popped, List<Fireball> fireballs) { }

    public record Fireball(double x, double y, double z, double vx, double vy, double vz) { }

    /**
     * Something that can shoot at us.
     * @param y     of its eyes
     * @param range blocks from which it does
     */
    public record Shooter(double x, double y, double z, double range) { }

    /**
     * @param use      what to eat or drink, never together with a rocket. It is held until this changes, and takes 32 ticks
     * @param totem    put another totem into the hand
     * @param swap     put on another elytra, from another place in the inventory than the last time
     * @param why      for LOG_OUT, what to tell the user
     * @param comeBack for LOG_OUT, whether joining again after some minutes and going on is worth it
     */
    public record Order(Kind kind, float yaw, float pitch, boolean jump, boolean rocket, Use use, boolean totem, boolean swap, String why, boolean comeBack) { }

    /** A fall that leaves less than this isn't worth it, one more fireball has to leave something. */
    static final int TOTEMS_KEPT = 2, FALL_LEAVES = 10, FALL_SMALL = 4, WEAR_CHANGE = 40, WEAR_BROKEN = 1;
    /** With less than this it asks to be landed while it still can choose where, and gives up when nobody does that for so many ticks. */
    static final int ROCKETS_KEPT = 25, WEAR_KEPT = 100, LAND_WAIT = 1200;
    private static final int LAND_SURE = 20, LAND_NEAR = 300, ROCKETS_NEAR = 8;
    /** Ticks after which a rocket that was used and doesn't show up counts as failed, on top of the ping. */
    static final int ROCKET_LATE = 8;
    /** A server that still runs tells us something at least every second, a slow one every other. */
    static final int SILENT = 30;
    /** On top of the ping: ticks after which a glide is one for the server too, and what one more try takes. One start may get lost. */
    private static final int GLIDE_SURE = 6, ONE_MORE = 6, LOST = 2;
    private static final int ROCKET_UNSEEN = 3;
    private static final int ROUTE_EVERY = 20, ROUTE_SOON = 5, ROUTE_CALM = 600, STRAYED = 24, SEARCH_SHARE = 5;
    /** Blocks of known land ahead below which it looks for another way, waits, and goes on again. */
    private static final int LOOK_AHEAD_BELOW = 60, WAIT_AHEAD = 28, GO_AHEAD = 44, STOOD_AHEAD = 72;
    private static final int GO_AROUND = 200, WAIT_MOST = 2400, WAITS_ANEW = 100, GOING_WELL = 200, COME_BACKS = 3, COME_BACK_NEW = 500;
    private static final int BACKS_FEW = 3, BACKS_FEW_TICKS = 200, BACKS_MANY = 10, BACKS_MANY_TICKS = 1200;
    /** Ticks and blocks for hanging in one place, and how far it has to get from there to be past it. */
    private static final int HANGS = 60, HANGS_NEAR = 10, SQUEEZED = 30;
    /** After so long there it looks for another way, and then it asks to be landed. The same when so many rockets went within so many blocks. */
    private static final int HANGS_LONG = 300, HANGS_MOST = 600, PLACE = 40, PLACE_MOST = 1200, PLACE_ROCKETS = 40;
    private static final int NO_PROGRESS = 1200, NO_NEARER = 24000, NO_NEARER_CLOSE = 3600, CLOSE = 60, STRIKES = 3, NEARER = 8, NEW_LAND = 30;
    private static final int BOXED_IN = 1200, CLOSED = 600, BOXED_NEAR = 6, GOAL_NEAR = 16;
    /** Searches in a row that find the goal closed in, and ticks without any way when it is near already. */
    private static final int CLOSED_IN = 4, CLOSED_SOON = 300, STRAYS = 150, STRAYS_TIMES = 5;
    private static final double[] OFF = {0, 0.06, -0.06};
    private static final int LOOK_AHEAD = 11, UNDER_CEILING = 5, SHORTEST_BURN = 40, FIRE_AGAIN = 6, STOP_BEFORE = 2, STOP_MOST = 60, SWAP_LATE = 4, SWAP_AGAIN = 6, TIDY_EVERY = 100;
    /** Lava falls a block in this many ticks, and a slow server can tell us this much late on top of the ping. */
    private static final int LAVA_FALLS = 10, LAVA_LATE = 20;
    /** In lava: how often to look for the way out, how long the first rocket may hold up the apple, and how far to climb after. */
    private static final int UP_EVERY = 10, ROCKET_FIRST = 6, CLIMB = 14, CLIMB_MOST = 100, FAST_ENOUGH = 5, STUCK = 30, MOVES = 3, JOINED = 3;
    /** What the user can do when it stays out for good. */
    private static final String ADVICE_FIRE = ". It has nothing with it against fire. When it joins, go up out of the lava at once and eat, or drink fire resistance",
        ADVICE_HURT = ". Something there keeps hurting it. Join by hand, fly away from it, and give it golden apples and totems before you start it again",
        ADVICE_LOW = ". Land it by hand, or give it more rockets or another elytra, and start it again",
        ADVICE_STUCK = ". Fly it out into the open by hand, and start it again",
        ADVICE_WAIT = ". That is the server or the connection. Start it again later",
        ADVICE_LAVA = ". IT HANGS IN THE AIR LOW OVER LAVA and falls as soon as anybody joins. Whoever does has to open the elytra at once and fly up with a rocket, and best has fire resistance ready",
        ADVICE_FALL = ". Check that it wears an elytra that isn't broken, then join by hand and open it";
    private static final long NO_CHUNK = Long.MIN_VALUE;
    private static final double SEE_MARGIN = 0.4;

    private final Land land;
    private final Traps traps;
    private final Router router;
    private final Steer steer;
    private final Squeeze squeeze;
    private final double goalX, goalZ, tolerance;
    private final Cover cover;
    private double lowest, highest = Land.HEIGHT;
    private final Glide glide = new Glide();
    private final Glide.Look look = new Glide.Look();
    private final List<double[]> avoid = new ArrayList<>();
    private final ArrayDeque<Integer> backs = new ArrayDeque<>();

    private int ticks;
    private boolean jumped, arrived, mayStop = true;
    /** Starts of the glide in a row that came to nothing, and for how long it has glided now. */
    private int stopped, lostStarts, glidesFor;
    private String over;
    private boolean coming;
    private int sinceFired, failed, burned, swapping;
    private double[][] way = new double[0][];
    private boolean wayArrives;
    /** Where searches begin: in the cells around us, or through gaps around us that are too narrow for cells, near or far. */
    private static final int CELLS = 0, GAPS = 1, GAPS_FAR = 2;
    /** And only to say where there is room to fly: on foot, or behind rock. */
    private static final int ON_FOOT = 3, BEHIND_ROCK = 4;
    /** How often the room has to turn out closed, ticks for getting down to its floor, and free cells up to which it does that by itself. */
    private static final int TIGHT_SURE = 2, SETTLES = 200, SMALL = 30, FLOOR_WITHIN = 40;
    /** On the ground: ticks without any way, and jumps that came to nothing. */
    private static final int TIGHT_SOON = 100, JUMPS = 10;
    /** What {@link #over} begins with when there is no room to fly out from where it is. */
    public static final String TIGHT = "It is too tight to fly here";
    private int tightFor, tightSince, jumps;
    private boolean tight;
    /** The nearest place with room, and where it last stood. */
    private double[] room, floor;
    private int roomKind;
    private int kind, workedKind, failedKinds;
    /** How many points of the way lead through gaps. */
    private int narrow;
    private int at, sinceAsked = 1000, askedAt, closedThen, closedOnWay;
    /** Whether one of the looks through gaps in this round ended in rock all around. */
    private boolean shutIn;
    /** Whether the way we fly has been closed. */
    private boolean shut;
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
    private Care care = new Care(TOTEMS_KEPT);
    private final WayUp wayUp;
    private double[][] up;
    private int silent;
    private double hangX, hangY, hangZ;
    private int hangsSince;
    private double placeX = 1e9, placeZ;
    private int placeSince, placeRockets;
    private boolean bending, stays, standing;
    /** It stays in one place, and something could shoot at it since it began to. */
    private boolean hides;
    private int lastReady, closedIn;
    private double waitX = 1e9, waitZ;
    /** Only the simulator turns it off, to compare. */
    boolean standsStill = true;
    private final Bends bends;
    private double stuckX, stuckY, stuckZ;
    private int stuckSince;
    private int upAt = -99, inLavaSince = -99, lavaFrom, climbUntil;
    private double climbTo;
    /** For trying out which is better in lava. */
    boolean eatFirst;
    private String doing = "Starting";
    private String mustLand;
    private int lowFor, landSince, joinedAt;

    /** @param tolerance how near is near enough, in nether blocks, at least 8 */
    public NetherFlight(Land land, double goalX, double goalZ, double tolerance) { this(land, new Traps(), goalX, goalZ, tolerance); }
    /** @param traps what flights before this one found out, and those after it are to know */
    public NetherFlight(Land land, Traps traps, double goalX, double goalZ, double tolerance) { this(land, traps, goalX, goalZ, tolerance, new RouteThread()); }

    NetherFlight(Land land, double goalX, double goalZ, double tolerance, Router router) { this(land, new Traps(), goalX, goalZ, tolerance, router); }
    NetherFlight(Land land, Traps traps, double goalX, double goalZ, double tolerance, Router router) {
        this.land = land;
        this.traps = traps;
        this.router = router;
        this.goalX = goalX;
        this.goalZ = goalZ;
        this.tolerance = Math.max(8, tolerance);
        steer = new Steer(land);
        squeeze = new Squeeze(land);
        bends = new Bends(land);
        wayUp = new WayUp(land);
        cover = new Cover(land);
    }

    /**
     * Whether it may stand still in the air for up to three seconds when that is all that is left before hitting something.
     * FlyModule does the same next to land that hasn't loaded, and there 2b2t takes it. Elsewhere nobody has tried.
     */
    public void mayStop(boolean may) { mayStop = may; }

    /** Someone wants to land, and for that nothing may push. So a rocket only when there is no other way out. */
    public void quiet(boolean on) { quiet = on; }
    private boolean quiet;

    /** The goal is only between these heights. The nether has several floors, and without this it may arrive on any of them. */
    public void between(double lowest, double highest) {
        this.lowest = lowest;
        this.highest = highest;
    }

    /** Right after the order: the rocket wasn't used, because it was still deep in the bag. */
    public void notUsed() {
        coming = steer.theirPush = false;
        placeRockets--;
    }

    /** Right after the order: the jump key wasn't pressed. */
    public void notJumped() { jumped = false; }

    /** Everything in sight that shoots, before each tick. It doesn't stand still where one of them sees it. */
    public void shooters(List<Shooter> all) { cover.shooters(all); }

    /** Everything on foot near it that hits, as x, y and z, before each tick. It doesn't go down to a floor where one of them stands. */
    public void monsters(List<double[]> all) { monsters = all; }
    private List<double[]> monsters = List.of();
    private static final int GUARDS = 24, GUARDS_UP = 3;
    private boolean guarded(Now now) {
        return monsters.stream().anyMatch(m -> Math.hypot(m[0] - now.x, m[2] - now.z) < GUARDS && m[1] < now.y + GUARDS_UP);
    }

    /** For how many ticks nothing at all has come from the server, before each tick. */
    public void silent(int ticks) { silent = ticks; }

    /** With fewer totems than this left after one went off, it logs out and stays out. */
    public void keepTotems(int limit) { care = new Care(limit); }

    /** The goal is behind a gap that is too narrow for cells, so it begins with those. */
    public void gaps() { gaps = true; }
    private boolean gaps;

    /** It is near the goal and circles there until someone else takes over. */
    public boolean arrived() { return arrived; }
    /**
     * Why it has to land here and now, or null. It says so while it still has enough to choose a place, and circles in the
     * open until someone takes over. That is no end: with more in the bag it flies on.
     */
    public String mustLand() { return mustLand; }
    /** Why it can't go on, or null. */
    public String over() { return over; }
    /** Where the nearest place is from which one can fly on, when it is {@link #TIGHT}, or null. */
    public double[] room() { return room; }
    public String doing() { return doing; }
    /** Blocks left as the crow flies. */
    public double left(double x, double z) { return Math.max(0, Math.hypot(x - goalX, z - goalZ) - tolerance); }
    /** Rockets in a row that never pushed. */
    int failed() { return failed; }
    boolean waiting() { return waiting; }
    boolean wayOut() { return steer.wayOut; }
    /** For the log: whether it hangs, how far it got along the way, and how much of the way is through gaps. */
    String hangs() { return (waiting ? "waits " : "") + "ahead " + (lastReady - at) * 4 + " of " + (way.length - at) * 4 + " " + (ticks - hangsSince > 20 ? "hangs " + (ticks - hangsSince) + (bending ? bent ? " bends" : " can't" : "") + " at " + at + " of " + way.length + ", narrow " + narrow : ""); }
    private boolean bent;
    double[][] way() { return way; }

    /** For a flight that begins right after a login. */
    public void justJoined() { joinedAt = 1; }

    /** Joined again after a break, somewhere in the air. What was seen before is still known. */
    public void rejoined() {
        land.leftAll();
        jumped = coming = waiting = false;
        lostStarts = glidesFor = 0;
        care.rejoined();
        joinedAt = hangsSince = ticks;
        bending = false;
        placeX = 1e9;
        landSince = 0;
        way = new double[0][];
        rest = null;
        waitedFor.clear();
        waitedInAll = held = closedSince = narrow = failedKinds = closedIn = tightFor = tightSince = roomKind = jumps = 0;
        tight = shutIn = false;
        room = null;
        backs.clear();
        boxedSince = nearerAt = newLandAt = ticks;
    }

    public void close() { router.close(); }

    public Order tick(Now now) {
        if (steer.theirPush && !coming && !now.rocket && ++theirOver > 1) {
            steer.theirPush = false;
            // It has been over there for a whole ping, so all of that went another way.
            int late = Math.min(now.pingTicks + theirOver, sent.size());
            var past = sent.toArray(new Sent[0]);
            for (int i = past.length - late; i < past.length; i++) {
                if (i == past.length - late) steer.theirs.set(past[i].theirs);
                steer.bumps(past[i].look, false, steer.theirs, past[i].x, past[i].y, past[i].z);
            }
        }
        if (!now.gliding || now.onGround || now.movedBack) {
            steer.theirs.set(now.x, now.y, now.z, now.vx, now.vy, now.vz);
            steer.theirPush &= now.gliding && !now.onGround;
        }
        theirBurn = steer.theirPush ? theirBurn + 1 : 0;
        steer.theirEnd = theirBurn >= SHORTEST_BURN;
        Order o = decide(now);
        boolean stands = o.kind == Kind.HOLD;
        if (!stands) said.at(o.yaw, o.pitch);
        if (o.rocket) {
            steer.theirPush = true;
            theirOver = theirBurn = 0;
        }
        if (now.gliding && !now.onGround) {
            here.set(now.x, now.y, now.z, now.vx, now.vy, now.vz);
            if (!stands) here.step(said);
            sent.add(new Sent(here.x, here.y, here.z, new Glide.Look().at(said.yaw, said.pitch), new Glide().set(steer.theirs)));
            if (sent.size() > SENT) sent.poll();
            steer.bumps(said, steer.theirPush, steer.theirs, here.x, here.y, here.z);
        } else sent.clear();
        return o;
    }
    /** What the server has heard last. */
    private final Glide.Look said = new Glide.Look();
    private final Glide here = new Glide();
    /** The last ticks of a glide: where we said we were, where we looked, and the speed the server had for us before that. */
    private record Sent(double x, double y, double z, Glide.Look look, Glide theirs) { }
    private static final int SENT = 24;
    private final ArrayDeque<Sent> sent = new ArrayDeque<>();
    private int theirOver, theirBurn;

    private Order decide(Now now) {
        if (over != null) return out(over, false);
        // The server hangs. Nothing we do comes to anything until it goes on, and then all of it at once: every rocket burns,
        // and all our steps in one go look too fast. It doesn't let us fall either, so we stop, and time with us.
        if (silent > SILENT) {
            doing = "Waiting for the server to answer";
            jumped = false;
            return new Order(Kind.HOLD, steer.yaw, steer.pitch, false, false, Use.NOTHING, false, false, null, false);
        }
        ticks++;
        sinceAsked++;
        land.heads(now.x, now.z, goalX, goalZ);
        steer.lookedAt = steer.yaw;
        if (now.onGround) floor = new double[]{now.x, now.y, now.z};
        glide.set(now.x, now.y, now.z, now.vx, now.vy, now.vz);
        care.look(now);
        if (care.hit() || care.hurt() && cover.inSight(now.x, now.y, now.z)) cover.hit(now, ticks);
        String wrong = care.out(now);
        if (wrong != null) return out(wrong, false);
        wrong = care.away(now);
        if (wrong != null) return (now.inLava || now.body.burning()) && !care.canStopFire(now) ? out(wrong + ADVICE_FIRE, false) : again(wrong, ADVICE_HURT);
        reserves(now);
        if (landSince > 0 && !now.inLava && ticks - landSince > LAND_WAIT) return out(mustLand + ", and nothing landed it" + (mustLand.startsWith("It ") ? ADVICE_STUCK : ADVICE_LOW), false);
        if (now.movedBack) movedBack();
        if (backs.size() >= BACKS_MANY && !now.inLava) return again("The server moved it back " + BACKS_MANY + " times in a minute", ADVICE_WAIT);
        if (!land.ready(now.x, now.z)) return hold(now);
        held = 0;
        land.we(now.x, now.y, now.z, (now.pingTicks + LAVA_LATE) / LAVA_FALLS + 1);
        if (ticks % TIDY_EVERY == 0) land.tidy(now.x, now.z);
        rockets(now);
        way(now);
        if (!arrived && Math.hypot(now.x - goalX, now.z - goalZ) <= tolerance && now.y >= lowest - RouteSearch.CELL && now.y <= highest + RouteSearch.CELL) {
            arrived = true;
            rest = null;
        }
        if (now.inLava) return leaveLava(now);
        starts(now);
        if (now.gliding && !backing) traps.came(land, now.x, now.y, now.z);
        if (tight && !arrived && !turnsBack(now)) return settle(now);
        if (backing) backs(now);
        wrong = progress(now);
        if (wrong != null) return out(wrong, false);
        if (glidesFor > now.pingTicks + GLIDE_SURE || now.onGround || now.inLava || fellFrom < now.y) fellFrom = now.y;
        if (sinks(now)) return again("The server doesn't let it glide", ADVICE_LAVA);
        if (deadlyFall(now)) return again("It fell and couldn't open the elytra again", ADVICE_FALL);
        if (waitedInAll > WAIT_MOST) return again("The land ahead doesn't load", ADVICE_WAIT);
        return fly(now);
    }

    /** Whether what it has left is only enough for landing. Near the goal it can just as well land there. */
    private void reserves(Now now) {
        boolean near = left(now.x, now.z) < LAND_NEAR && now.wearLeft > WEAR_CHANGE;
        String low = arrived ? null : stuck(now) && !quiet ? "It doesn't get away from here" : near && now.rockets > ROCKETS_NEAR ? null
            : now.rockets < ROCKETS_KEPT ? "Only " + now.rockets + " rockets left"
            : now.spares == 0 && now.wearLeft < WEAR_KEPT ? now.wearLeft <= WEAR_BROKEN ? "No elytra left" : "The last elytra is worn" : null;
        // While things are moved in the inventory the count is wrong for a moment.
        lowFor = low == null ? 0 : lowFor + 1;
        mustLand = lowFor > LAND_SURE ? low : null;
        landSince = mustLand == null ? 0 : landSince == 0 ? ticks : landSince;
    }

    /** Whether it stays in one place although it tried other ways, or uses up its rockets there, whatever it is waiting for. */
    private boolean stuck(Now now) {
        if (Math.hypot(now.x - placeX, now.z - placeZ) > PLACE) {
            placeX = now.x;
            placeZ = now.z;
            placeSince = ticks;
            placeRockets = 0;
        }
        return bending && ticks - hangsSince > HANGS_MOST || ticks - placeSince > PLACE_MOST && placeRockets >= PLACE_ROCKETS;
    }

    /** Whether hitting the ground in the next two ticks costs too much. The server only knows us to be where we last said we are. */
    private boolean deadlyFall(Now now) {
        double soon = now.y + 2 * now.vy - 0.3, costs = fellFrom - soon - 3, health = now.body.health() + now.body.extra() - costs;
        // Right after a login it has to get the chance to open them.
        if (now.gliding || now.vy >= 0 || costs <= 0 || health > (costs < FALL_SMALL ? 1 : FALL_LEAVES) || ticks - joinedAt <= JOINED || land.below(now.x, now.y, now.z, 6) >= now.y - soon) return false;
        // Without elytra leaving only puts it off. Then it is better to live through it, on solid ground.
        return now.wearLeft > WEAR_BROKEN || now.spares > 0 || health <= 0 && !now.bag.totemInHand() || lavaBelow(now);
    }

    /** After it moved us the server sometimes doesn't take the next starts. That looks like a glide until its answer comes. */
    private void starts(Now now) {
        if (!now.gliding) {
            if (glidesFor > 0 && glidesFor <= now.pingTicks + GLIDE_SURE) lostStarts++;
            glidesFor = 0;
        } else if (++glidesFor > now.pingTicks + GLIDE_SURE) lostStarts = 0;
    }

    /** Whether we are in lava before we know if one more start works. No rocket helps then, but we can leave. */
    private boolean sinks(Now now) {
        if (now.gliding || lostStarts < LOST) return false;
        double v = now.vy, falls = 0;
        for (int i = 0; i < now.pingTicks + ONE_MORE; i++) falls -= v = (v - 0.08) * 0.98;
        int most = (int) falls + 2;
        return land.overLava(now.x, now.y, now.z, most) < most;
    }

    private boolean lavaBelow(Now now) {
        for (int k = 0; k < 4; k++) for (int down = 0; down < 6; down++)
            if (land.lava((int) Math.floor(now.x + (k & 1) * 0.6 - 0.3), (int) Math.floor(now.y) - down, (int) Math.floor(now.z + (k >> 1) * 0.6 - 0.3))) return true;
        return false;
    }

    private Order out(String why, boolean comeBack) {
        if (!comeBack) over = why;
        doing = why;
        return new Order(Kind.LOG_OUT, 0, 0, false, false, Use.NOTHING, false, false, why, comeBack);
    }

    private Order again(String why, String advice) {
        cameBackAt = nearest;
        return ++comeBacks > COME_BACKS ? out(why + ", also after joining again " + COME_BACKS + " times" + advice, false) : out(why, true);
    }

    private Order hold(Now now) {
        doing = "Waiting for the world to load";
        jumped = false;
        if (++held > WAIT_MOST) return again("The land here doesn't load", ADVICE_WAIT);
        // Whoever stands still can't eat.
        care.stop();
        return new Order(Kind.HOLD, (float) glide.yaw(), 0, false, false, Use.NOTHING, care.totem(now), swap(now), null, false);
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
        // While nothing comes from the server, the answer doesn't either.
        if (coming && ++sinceFired > now.pingTicks + (burned > 0 ? ROCKET_UNSEEN : ROCKET_LATE) && silent < sinceFired - now.pingTicks) {
            coming = false;
            // Used while another one still burned, we can't see whether it came. Most do, and then the time begins again.
            // Without this it always looked as if it was about to end, and took one every half second.
            if (burned > 0) burned = Math.min(burned, ROCKET_UNSEEN);
            else failed++;
        }
    }

    // ---- the way ----

    private void way(Now now) {
        var found = router.take();
        // Nor is it too tight before all of it is there.
        if (now.onGround && patient(now)) closedSince = tightFor = 0;
        if (backing) {
            nearestPoint(now);
            lastReady = way.length - 1;
            waiting = false;
            return;
        }
        if (found != null && kind >= ON_FOOT) {
            if (found.points().length > 0) {
                room = found.points()[0];
                tight = true;
            } else noRoom();
            found = null;
        }
        if (found != null) {
            newRest = found.rest();
            closedIn = found.closed() ? closedIn + 1 : 0;
            searchTook = (int) (found.nanos() / 1_000_000 * SEARCH_SHARE / 50);
            // An old way is better than none, but not for long.
            if (found.points().length > 0) {
                failedKinds = tightFor = 0;
                workedKind = kind;
                way = found.points();
                narrow = 0;
                if (kind != CELLS) {
                    double[][] first = squeeze.to(way[0]), rest = way;
                    narrow = first.length;
                    way = Arrays.copyOf(first, narrow + rest.length);
                    System.arraycopy(rest, 0, way, narrow, rest.length);
                }
                wayArrives = found.arrives();
                at = 0;
                closedSince = 0;
            } else noWay(found.cut());
        }
        nearestPoint(now);
        if (at >= narrow) narrow = 0;
        int last = at;
        while (last + 1 < way.length && land.ready(way[last + 1][0], way[last + 1][2])) last++;
        lastReady = last;
        int ahead = way.length == 0 ? 0 : (last - at) * RouteSearch.CELL;
        boolean lost = way.length == 0 || distance(now, way[at]) > STRAYED;
        // Otherwise it keeps to the one it has. Going back and forth between two that are almost as good gets nowhere.
        // Where the old way ended there is land now.
        // Something is there now that wasn't. Mostly it isn't in the way.
        if (found != null || land.closed() != closedThen) {
            int count = closed(false);
            shut |= found == null && count > closedOnWay;
            closedOnWay = count;
        }
        closedThen = land.closed();
        boolean news = !lost && !wayArrives && land.count() != askedAt && land.ready(way[way.length - 1][0], way[way.length - 1][2]);
        if (!router.busy() && tightFor >= TIGHT_SURE) {
            if (!tight) lookForRoom(now);
        } else if (!router.busy() && sinceAsked >= Math.max(closedSince > 0 ? ROUTE_EVERY : lost || news || shut ? ROUTE_SOON : bending || ahead < LOOK_AHEAD_BELOW || ticks % ROUTE_EVERY == 0 && closed(true) > 0 ? ROUTE_EVERY : ROUTE_CALM, searchTook)) {
            // Hanging where we are, the way may begin on the other side of a wall.
            int first = gaps || narrow > 0 || bending || closedSince > 0 ? Math.max(GAPS, workedKind) : CELLS;
            kind = (first + failedKinds) % 3;
            double[] from = offWall(now);
            double[][] starts = kind == CELLS ? starts(now, from) : squeeze.starts(from[0], from[1], from[2], kind == GAPS_FAR, gaps || closedSince > 0);
            if (starts.length > 0) {
                sinceAsked = 0;
                shut = false;
                askedAt = land.count();
                shutIn |= kind != CELLS && shutIn(now);
                avoid.removeIf(p -> p[3] < ticks);
                var all = new ArrayList<>(avoid);
                all.addAll(traps.around(now.x, now.z, TRAPS_FAR));
                router.ask(new RouteSearch.Want(land, starts, goalX, goalZ, Math.max(6, tolerance - 3), all, lowest, highest,
                    // The land that isn't known yet has no end, so around a goal it can't get to it would stray ever farther.
                    Math.max(STRAYS + STRAYS_TIMES * nearest, Math.hypot(now.x - goalX, now.z - goalZ) + RouteSearch.CELL)));
            } else {
                sinceAsked = 0;
                shutIn |= kind != CELLS && shutIn(now);
                noWay(false);
            }
        }
        boolean open = way.length > 0 && wayArrives && last == way.length - 1;
        waiting = !open && ahead < (standing ? STOOD_AHEAD : waiting ? GO_AHEAD : WAIT_AHEAD);
        standing &= waiting;
        if (!waiting) {
            if (++going > GOING_WELL) waitedInAll = 0;
            return;
        }
        going = 0;
        if (closedSince > 0) return;
        // Land that comes slowly still comes. Only when it gets no further it gives up.
        if (Math.hypot(now.x - waitX, now.z - waitZ) > WAITS_ANEW) {
            waitX = now.x;
            waitZ = now.z;
            waitedInAll = 0;
        }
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

    /** The search found nothing from where this kind of start got to. Only when all of them fail there is no way. */
    private void noWay(boolean cut) {
        if (!cut && ++failedKinds < 3) {
            sinceAsked = ROUTE_CALM;
            return;
        }
        failedKinds = 0;
        tightFor = shutIn && !cut ? tightFor + 1 : 0;
        shutIn = false;
        way = new double[0][];
        // Everything it can get to is known. Unless one of the chunks that didn't come does now.
        if (closedSince == 0 && !cut) closedSince = ticks;
        lookAgain();
    }

    /** In a larger cave it goes down only where there is no lava below. Otherwise it circles there for a while, as it always did. */
    private boolean shutIn(Now now) {
        return squeeze.closed(now.onGround || land.overLava(now.x, now.y, now.z, FLOOR_WITHIN) == FLOOR_WITHIN ? Integer.MAX_VALUE : SMALL, now.onGround && land.readyAround(now.x, now.z, 3));
    }

    /** Nobody can fly out of here. Where one could is worth a last look, for whoever walks or digs. */
    private void lookForRoom(Now now) {
        kind = roomKind = Math.max(ON_FOOT, roomKind);
        double[][] starts = kind == ON_FOOT ? squeeze.onFoot(now.x, now.y, now.z) : squeeze.behindRock(now.x, now.y, now.z);
        if (starts.length == 0) noRoom();
        else router.ask(new RouteSearch.Want(land, starts, goalX, goalZ, Math.max(6, tolerance - 3), List.of()));
    }

    private void noRoom() { if (++roomKind > BEHIND_ROCK) tight = true; }

    private String tellTight(Now now) {
        if (room == null) return TIGHT + ". It knows no wider place near it";
        double dx = room[0] - now.x, dy = room[1] - now.y, dz = room[2] - now.z;
        String[] sides = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};
        int down = (int) Math.round(-dy);
        return TIGHT + ". The nearest wide place is " + Math.round(Math.hypot(dx, dz)) + " blocks to the " + sides[(int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45) & 7]
            + (Math.abs(down) < 3 ? "" : " and " + Math.abs(down) + (down > 0 ? " down" : " up")) + (roomKind == ON_FOOT ? ", through a gap that is too narrow to fly" : ", behind rock") + ". Walk or dig there, and start it again";
    }

    /** Between walls a way that ends in land nobody has seen may be none, and up in the air it is too late for that. But not where lava runs to. */
    private boolean impatient;
    private boolean patient(Now now) {
        impatient |= care.hurt() || guarded(now) || land.comesNear((int) Math.floor(now.x), (int) Math.floor(now.y), (int) Math.floor(now.z), 1, 2);
        return !impatient && ticks < PATIENCE && !wayArrives && !land.clear(now.x, now.y + 1, now.z, WIDE) && !land.readyAround(now.x, now.z, SURE);
    }

    /** Out of a tight place the way it came is open. That is known, and it is better than any floor. */
    private boolean turnsBack(Now now) {
        traps.add(now.x, now.y, now.z);
        double[][] back = now.onGround || turned ? null : traps.back(now.x, now.y, now.z);
        if (back == null) return false;
        turned = backing = wayArrives = true;
        backSince = ticks;
        way = back;
        narrow = back.length;
        at = tightFor = tightSince = closedSince = 0;
        tight = false;
        room = null;
        roomKind = 0;
        return true;
    }
    private boolean turned, backing;
    private int backSince;
    /** Ticks for that, and how near its end is there. */
    private static final int BACK_MOST = 300, BACK_THERE = 5;
    /** Tight places farther away than this don't matter for the way. */
    private static final int TRAPS_FAR = 300;
    /** Ticks it waits on the ground for the land around it, how far around, and how much room makes that needless. */
    private static final int PATIENCE = 300;
    private static final double SURE = 56, WIDE = 2.5;
    /** Ticks after a start from the ground in which it rather comes down again than hits a wall. */
    private static final int BEGINS = 100;
    private int stoodAt = -BEGINS;
    /** Ticks it only sinks after a login, and the blocks it needs below for that. */
    private static final int CALM = 200, CALM_ABOVE = 8;

    private void backs(Now now) {
        bending = true;
        boolean there = distance(now, way[way.length - 1]) < BACK_THERE;
        if (!there && ticks - backSince < BACK_MOST && !now.onGround) return;
        backing = bending = wayArrives = false;
        way = new double[0][];
        narrow = 0;
        sinceAsked = ROUTE_CALM;
        // It is no way on either when it leads through the same place again.
        if (!there) tight = true;
    }

    /** Down to the floor without a rocket: looking back against the way it goes takes the speed, so that no wall hurts. */
    private Order settle(Now now) {
        // Up here nothing on foot reaches it, and whoever goes on from here can put a block under it.
        if (!now.onGround && guarded(now)) return out(tellTight(now) + ". It stays in the air, because there are monsters on the floor", false);
        if (tightSince == 0) tightSince = ticks;
        boolean lava = lavaBelow(now);
        boolean back = lava && floor != null && Math.hypot(now.x - floor[0], now.z - floor[2]) < FLOOR_WITHIN;
        if (now.onGround || lava && !back || ticks - tightSince > SETTLES) return out(tellTight(now) + (lava && !now.onGround ? ADVICE_LAVA : ""), false);
        doing = TIGHT + ", going down to the floor";
        if (back) {
            // Not into the lava. It came from solid ground, and that isn't far.
            steer.choose(glide, floor[0], floor[1] + 1, floor[2], now.rocket, coming, mayFire(now), false, false, now.pingTicks, now.fireballs);
            return order(now, !now.gliding && !jumped, steer.fire, false, false);
        }
        if (now.gliding && !now.rocket && !coming) {
            if (Math.hypot(now.vx, now.vz) > 0.1) steer.yaw = (float) Math.toDegrees(Math.atan2(now.vx, -now.vz));
            steer.pitch = 0;
        } else steer.choose(glide, now.x, now.y, now.z, now.rocket, coming, false, false, true, now.pingTicks, now.fireballs);
        return order(now, false, false, false, false);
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

    /** How many cells of the way have something in them, without those where one can pass beside falling lava if that is what it is about. */
    private int closed(boolean drips) {
        int n = 0;
        for (int i = Math.max(at + 1, narrow); i < way.length; i++) if (!free(way[i], drips)) n++;
        return n;
    }

    private boolean free(double[] p, boolean drips) {
        int x = RouteSearch.cell(p[0]), y = RouteSearch.cell(p[1]), z = RouteSearch.cell(p[2]), i = (z & 3) * 4 + (x & 3);
        var c = land.seen(x >> 2, z >> 2);
        return c == null || ((drips ? c.free[i] | c.drips[i] : c.free[i]) >>> y & 1) != 0;
    }

    /** A point of the way, or where falling lava is in its cell a corner of it we can get to. Null when it can't be seen from here. */
    private double[] seen(Now now, double[] p) {
        if (land.sees(now.x, now.y, now.z, p[0], p[1], p[2], SEE_MARGIN)) return p;
        if (free(p, false)) return null;
        for (int k = 0; k < 4; k++) {
            double x = p[0] + (k & 1) * 2 - 1, z = p[2] + (k >> 1) * 2 - 1;
            if (land.sees(now.x, now.y, now.z, x, p[1], z, SEE_MARGIN)) return new double[]{x, p[1], z};
        }
        return null;
    }

    /** The free cells around that we get to in a straight line. One on the other side of the floor is no way out. */
    /** Pressed against a wall nothing can be seen from where we are, only from a little beside it. */
    private double[] offWall(Now now) {
        for (int i = 0; i < 27; i++) {
            // The middle first, then up to a corner.
            double x = now.x + OFF[i % 3], z = now.z + OFF[i / 3 % 3], y = now.y + OFF[i / 9];
            if (land.clear(x, y, z, 0.03)) return new double[]{x, y, z};
        }
        return new double[]{now.x, now.y, now.z};
    }

    private double[][] starts(Now now, double[] from) {
        int cx = RouteSearch.cell(now.x), cy = RouteSearch.cell(now.y), cz = RouteSearch.cell(now.z);
        List<double[]> seen = new ArrayList<>();
        for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++) {
            var c = land.seen(cx + dx >> 2, cz + dz >> 2);
            if (c == null) continue;
            int i = (cz + dz & 3) * 4 + (cx + dx & 3), free = c.free[i] | c.drips[i];
            for (int dy = -3; dy <= 3; dy++) {
                int y = cy + dy;
                if (y < 1 || y > 30 || (free >>> y & 1) == 0) continue;
                double[] p = {RouteSearch.middle(cx + dx), RouteSearch.level(y), RouteSearch.middle(cz + dz), 0};
                p[3] = distance(now, p);
                if (land.sees(from[0], from[1], from[2], p[0], p[1], p[2], 0.02)) seen.add(p);
            }
        }
        return seen.toArray(new double[0][]);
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
        if (waiting && waitedInAll > 0) {
            newLandAt++;
            nearerAt++;
        }
        if (!now.onGround && Math.hypot(now.x - boxX, now.z - boxZ) > BOXED_NEAR || boxedSince == 0) {
            boxX = now.x;
            boxZ = now.z;
            boxedSince = ticks;
        }
        // In front of a narrow bend it may turn back again and again. There getting on has to count for more.
        double off = Math.abs(now.x - hangX) + Math.abs(now.y - hangY) + Math.abs(now.z - hangZ);
        if (waiting || stays || now.onGround || off > (bending ? SQUEEZED : HANGS_NEAR)) {
            hangX = now.x;
            hangY = now.y;
            hangZ = now.z;
            hangsSince = ticks;
            bending = false;
        } else if (ticks - hangsSince > HANGS) {
            bending = true;
            if (ticks - hangsSince == HANGS_LONG && way.length > 0) {
                double[] ahead = way[Math.min(way.length - 1, at + 3)];
                avoid.add(new double[]{ahead[0], ahead[1], ahead[2], ticks + NO_PROGRESS});
                sinceAsked = ROUTE_CALM;
            }
        }
        String no = "Found no way to the goal" + (closedIn > 0 ? ", it is closed in" : "") + ". The nearest it came is " + (int) nearest + " blocks";
        if (closedIn >= CLOSED_IN || closedSince > 0 && ticks - closedSince > (nearest < STRAYS ? CLOSED_SOON : CLOSED)) return no;
        if (now.onGround && ticks - boxedSince > BOXED_IN) return "There is no room to take off";
        // The closer it was, the shorter the detour that is worth it. Then another place is easier to get to than this one.
        // Unless it knows the whole way there by now.
        double most = Math.min(NO_NEARER, Math.max(1, nearest / CLOSE) * NO_NEARER_CLOSE * (wayArrives && way.length > 0 ? 3 : 1));
        if (ticks - newLandAt <= NO_PROGRESS && ticks - nearerAt <= most) return null;
        if (++strikes > STRIKES || ticks - nearerAt > most) return no;
        newLandAt = ticks;
        avoid.add(new double[]{now.x, now.y, now.z, ticks + 2 * NO_PROGRESS});
        lookAgain();
        return null;
    }

    // ---- flying ----

    private void aim(Now now, boolean stay) {
        if (stay) {
            double[] safe = hides ? cover.place(now, ticks, arrived ? new double[]{goalX, goalZ, tolerance + GOAL_NEAR} : null) : null;
            if (safe != null) {
                tx = safe[0];
                ty = safe[1];
                tz = safe[2];
                return;
            }
            if (rest == null || !land.sees(now.x, now.y, now.z, rest[0], rest[1], rest[2], 0.1))
                rest = newRest != null && land.sees(now.x, now.y, now.z, newRest[0], newRest[1], newRest[2], 0.1) ? newRest : rest != null ? rest : new double[]{now.x, now.y, now.z};
            tx = rest[0];
            ty = rest[1] + Math.max(0, lift(now));
            tz = rest[2];
            return;
        }
        rest = null;
        double[] to = null;
        for (int i = Math.min(way.length - 1, at + LOOK_AHEAD); i > at && to == null; i--) to = seen(now, way[i]);
        if (to == null) to = way[Math.min(way.length - 1, at + 1)];
        tx = to[0];
        ty = to[1];
        tz = to[2];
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

    /** Up into a hole in the ceiling is no way to get to safety. */
    private boolean roomAbove(Now now) {
        int x = RouteSearch.cell(now.x), y = RouteSearch.cell(now.y), z = RouteSearch.cell(now.z);
        var c = land.seen(x >> 2, z >> 2);
        return c != null && y < 30 && (c.free[(z & 3) * 4 + (x & 3)] >>> y + 1 & 1) != 0;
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
        boolean climbs = ticks < climbUntil && now.y < climbTo && !now.onGround && roomAbove(now), well = care.leaving == null && (!care.recovering || care.flees()) && mustLand == null;
        // Going slowly means staying near one place, and where it is too narrow for that it only gets out along its way.
        boolean stay = arrived || waiting || way.length == 0 || ticks < slowUntil && !bending || !well;
        stays = arrived || !well;
        // Circling takes a rocket every few seconds and is where it gets hit. At the edge of the land it can stand still instead,
        // as in the overworld. So it flies on to there.
        // But not where something shoots at it. Then it circles where that doesn't see it, or as far off as it gets.
        boolean shot = stay && !climbs && cover.exposed(now.x, now.y, now.z, ticks);
        boolean low = stay && !climbs && !arrived && cover.low(now.x, now.y, now.z);
        if (low) {
            // In a low cave there may be nothing better.
            double[] higher = cover.place(now, ticks, null);
            low = higher != null && !cover.low(higher[0], higher[1], higher[2]);
        }
        hides = shot || stay && (hides || low);
        boolean stands = !shot && !low && standsStill && stay && waiting && closedSince == 0 && well && !arrived && ticks >= slowUntil && !climbs && care.done() && !care.wants(now) && now.fireballs.isEmpty();
        // Once there it stays until there is enough of it. Going on with every bit is what costs the rockets.
        boolean edge = stands && (standing || land.atEdge(now.x, now.z));
        standing = false;
        if (stands && !edge && at < lastReady) stay = false;
        doing = backing ? "Flying back out the way it came, it is too tight there" : climbs ? "Climbing away from lava" : care.leaving != null ? "Leaving: " + care.leaving : mustLand != null ? mustLand + ", it has to land" : care.recovering ? stay ? "Getting well again" : "Getting away from what hurt it" : arrived ? "Circling at the goal" : ticks < slowUntil && !bending ? "Going slowly, the server moved it back" : closedSince > 0 ? "Looking for a way" : stay ? "Waiting for land to load" : "Flying";
        if (climbs) {
            tx = now.x + now.vx;
            ty = climbTo + UNDER_CEILING;
            tz = now.z + now.vz;
        } else aim(now, stay);
        boolean swap = swap(now);
        // Jump has to be let go before it can be pressed again. Right after landing it is a tick in the air, and a glide
        // begun there ends at once.
        boolean landed = !now.onGround && now.vy > -0.2 && now.y - Math.floor(now.y) < 0.3 && land.below(now.x, now.y, now.z, 2) < 2;
        boolean jump = !now.gliding && !jumped && !landed && !(now.onGround && (mustLand != null || way.length == 0 && !arrived));
        if (now.gliding) jumps = 0;
        if (now.onGround) {
            if (patient(now)) {
                doing = "Waiting for the land around it before it takes off";
                jump = false;
            }
            // A tunnel may go on into land that isn't there yet, and under a low roof a jump comes to nothing.
            if (jump && ++jumps > JUMPS || way.length == 0 && closedSince > 0 && ticks - closedSince > TIGHT_SOON) tightFor = TIGHT_SURE;
            steer.launch(glide, tx, tz);
            return order(now, jump, false, swap, true);
        }
        if (now.onGround) stoodAt = ticks;
        steer.begins = ticks - stoodAt < BEGINS;
        // When it gets tight it doesn't wait to hear that one failed. Two at once push no faster than one.
        boolean mayFire = mayFire(now);
        boolean early = now.gliding && burned > SHORTEST_BURN - now.pingTicks && !coming && now.rockets > 0 && care.done();
        // Right after a login it knows little of the place, and has eaten nothing. So it sinks slowly first, which gives it the time for both.
        boolean calm = joinedAt > 0 && ticks - joinedAt < CALM && (care.recovering || !land.readyAround(now.x, now.z, SURE)) && !shot && land.below(now.x, now.y, now.z, CALM_ABOVE) == CALM_ABOVE;
        if ((quiet || calm) && now.gliding) steer.choose(glide, tx, ty, tz, now.rocket, coming, false, false, true, now.pingTicks, now.fireballs);
        if (!(quiet || calm) || !now.gliding || !steer.wayOut) steer.choose(glide, tx, ty, tz, now.rocket, coming, mayFire, early, stay && !climbs, now.pingTicks, now.fireballs);
        if (bending && !stay && !quiet && now.gliding && now.rockets > 0) {
            // The next rocket has to push before this one is over.
            boolean more = mayFire || early;
            int comesIn = coming ? Math.max(1, now.pingTicks + 2 - sinceFired) : more ? now.pingTicks + 2 : Math.max(SHORTEST_BURN - burned, 1);
            if (bent = bends.find(glide, way, at, now.rocket ? Math.max(1, SHORTEST_BURN - burned) : 0, comesIn) && steer.unhurt(glide, bends.yaw, bends.pitch, now.rocket, more)) {
                steer.yaw = bends.yaw;
                steer.pitch = bends.pitch;
                steer.fire = more;
                steer.wayOut = true;
            }
        } else bends.forget();
        // Right before hitting something it stops in the air until the rocket that is on its way pushes.
        boolean stop = mayStop && now.gliding && !steer.wayOut && steer.left <= STOP_BEFORE && (coming || steer.fire) && stopped < STOP_MOST;
        // But where the server's side pushes against that very wall, standing in front of it is what hurts.
        if (stop) {
            here.set(steer.theirs);
            stop = !steer.bumps(said, steer.theirPush || steer.fire, here, now.x, now.y, now.z);
        }
        stopped = stop ? stopped + 1 : steer.wayOut ? 0 : stopped;
        if (edge && now.gliding && steer.wayOut) {
            standing = true;
            doing = "Standing still until the land ahead loads";
            jumped = false;
            return new Order(Kind.HOLD, steer.yaw, steer.pitch, false, false, Use.NOTHING, care.totem(now), swap, null, false);
        }
        // A rocket that burns lasts longer than eating takes.
        boolean good = now.gliding && steer.wayOut && burned > 0 && burned <= FAST_ENOUGH + now.pingTicks;
        if (stop) {
            var order = order(now, false, steer.fire, swap, false);
            return new Order(Kind.HOLD, steer.yaw, steer.pitch, false, order.rocket, order.use, order.totem, swap, null, false);
        }
        glide.step(look.at(steer.yaw, steer.pitch));
        if (!land.readyAround(glide.x, glide.z, Land.HALF + 0.1)) {
            var order = order(now, jump, false, false, false);
            return new Order(Kind.HOLD, steer.yaw, steer.pitch, false, false, order.use, order.totem, false, null, false);
        }
        return order(now, jump, steer.fire, swap, good);
    }

    private boolean mayFire(Now now) { return now.gliding && !now.rocket && now.rockets > 0 && (!coming || !steer.wayOut && sinceFired >= FIRE_AGAIN && silent < sinceFired); }

    /**
     * Lava slows us so much that only a rocket gets us out. It pushes as long as the glide lasts, and the game lets one begin a
     * glide in lava too. So first the rocket, which is one click, and then what makes us fireproof.
     */
    private Order leaveLava(Now now) {
        doing = "Getting out of lava";
        if (ticks - inLavaSince > 1) {
            lavaFrom = ticks;
            up = null;
            upAt = -UP_EVERY;
        }
        inLavaSince = ticks;
        climbUntil = ticks + CLIMB_MOST;
        climbTo = now.y + CLIMB;
        waiting = false;
        if (Math.abs(now.x - stuckX) + Math.abs(now.y - stuckY) + Math.abs(now.z - stuckZ) > MOVES || stuckSince < lavaFrom) {
            stuckX = now.x;
            stuckY = now.y;
            stuckZ = now.z;
            stuckSince = ticks;
        }
        double[] to = towardsAir(now);
        if (to == null && ticks - upAt >= UP_EVERY) {
            upAt = ticks;
            up = wayUp.find(now.x, now.y, now.z);
            to = towardsAir(now);
        }
        steer.pitch = -88;
        if (to != null) {
            climbTo = Math.max(climbTo, up[up.length - 1][1] + CLIMB);
            double x = to[0] - now.x, y = to[1] - now.y, z = to[2] - now.z, flat = Math.hypot(x, z);
            // Out at the top it goes on up.
            if (to == up[up.length - 1]) y += 2;
            if (flat > 0.3) steer.yaw = (float) Math.toDegrees(Math.atan2(-x, z));
            steer.pitch = (float) Math.max(-88, Math.min(88, -Math.toDegrees(Math.atan2(y, flat))));
        }
        steer.wayOut = false;
        boolean eats = !care.done(), first = !eatFirst && !eats && !care.sinks() && ticks - lavaFrom < ROCKET_FIRST;
        boolean fire = now.gliding && !now.rocket && !coming && now.rockets > 0 && !eats;
        var use = first && (fire || !coming && !now.rocket) ? Use.NOTHING : care.eat(now, false);
        return order(now, now.gliding || !jumped, fire && care.done(), swap(now), use);
    }

    /** The last point of the way out of lava we can get to in a straight line, or null. */
    private double[] towardsAir(Now now) {
        if (up == null) return null;
        // Going straight for a far point it can hang on a corner. Then block by block, for a while.
        int stuck = ticks - stuckSince;
        if (stuck > STUCK && stuck / STUCK % 2 == 1) {
            int near = 0;
            for (int i = 1; i < up.length; i++) if (distance(now, up[i]) < distance(now, up[near])) near = i;
            return up[Math.min(near + 1, up.length - 1)];
        }
        // Along a wall it slides, so when there is no better one a line right beside it will do.
        for (double half : new double[]{Land.HALF + 0.05, Land.HALF - 0.001})
            for (int i = up.length - 1; i > 0; i--) if (land.swims(now.x, now.y, now.z, up[i][0], up[i][1], up[i][2], half)) return up[i];
        return null;
    }

    private Order order(Now now, boolean jump, boolean rocket, boolean swap, boolean good) {
        // In need of a rocket it eats later. In lava the apple comes first, see there.
        if (rocket && !care.done()) {
            if (care.urgent && (steer.wayOut || care.sinks())) rocket = false;
            else care.stop();
        }
        return order(now, jump, rocket, swap, rocket ? Use.NOTHING : care.eat(now, good));
    }

    private Order order(Now now, boolean jump, boolean rocket, boolean swap, Use use) {
        jumped = jump;
        if (rocket) {
            coming = true;
            sinceFired = 0;
            placeRockets++;
        }
        return new Order(Kind.FLY, steer.yaw, steer.pitch, jump, rocket, use, care.totem(now), swap, null, false);
    }
}
