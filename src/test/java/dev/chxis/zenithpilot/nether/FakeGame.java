package dev.chxis.zenithpilot.nether;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * The game around one flight: the player's movement as the game does it, a server some way off that sends land and rockets
 * late, moves the bot back and takes its glide, and everything that hurts. The flight itself is the plugin's own code.
 */
final class FakeGame {
    /** What goes wrong, and how often. Chances are per tick unless it says otherwise. */
    static final class Faults {
        /** Milliseconds there and back, chosen for each flight, and how much single packets are late on top. */
        int pingFrom = Integer.getInteger("pingFrom", 40), pingTo = Integer.getInteger("pingTo", 80), jitter = 1;
        /** Chunks around us the server sends, how many a second, and how often it stops for up to how many seconds. */
        int viewFrom = 8, viewTo = 8;
        double chunksFrom = 80, chunksTo = 120, drought;
        int droughtSeconds;
        /** Chance for each chunk to never come until we join again. */
        double never;
        double moveBack, loseGlide = 0.3, lateGlideOff = 0;
        /** Chance after losing the glide that the server doesn't take the next 5 starts either, and that joining again doesn't help. */
        double refuse, refuseStays;
        /** And how many of the first starts after joining it doesn't take, at least one, or 0 for none. */
        int joinRefuses;
        /** Chances for each rocket: nothing happens, or it bursts early. */
        double dud, burst = 0.02;
        double fireball, elytraBreaks, kick;
        /** Everything from the server stops for up to 5 seconds and then comes at once, or all rockets fail for up to 3. */
        double stall, dudsInARow;
        /** Ticks each stop lasts, or 0 for 20 to 100. */
        int stallFor;
        boolean longStalls, skull;
        /** Whether the bot knows how long nothing came. */
        boolean tellsSilence = !Boolean.getBoolean("noSilent");
        /** After such a stop the server gets all our steps at once, takes that for too fast and puts us back to 17 blocks after the first. */
        boolean farBack;
        /** Chance to be moved back for each time it stands still in the air away from missing land, and for each change of elytra to fail. */
        double stopRefused, swapFails;
        boolean startFalling;
        /** Monsters on every floor, that reach whoever comes within two blocks of it. */
        boolean crowd;
        /** Ticks after joining until the bot knows its whole ping. The player list says 0 at first and comes near it in steps of half a minute. */
        int pingKnown = Integer.getInteger("pingKnown", 0);
        /** Rows of chunks, by their z, that the server has only from a tick on, like land it has to make first. */
        java.util.function.IntPredicate notYet = z -> false;
        int notUntil;
        /** Real ghasts and withers: one in a square of so many blocks where there is room for it, or 0. And whether the bot is told of what they shoot. */
        int ghasts, withers;
        boolean seesBalls = true;
        /** The same for skeletons on the ground, and whether the bot is told where those that shoot are. */
        int archers;
        boolean seesShooters = !Boolean.getBoolean("noShooters");
        /** Whether lava runs, how many flights go through land where it ran long ago, and in bundles of how many ticks we hear of it. */
        boolean flow = Boolean.parseBoolean(System.getProperty("flow", "true"));
        double oldLand = 0.25;
        int bundle = 1;
        /** On a slow server eating takes up to so many ticks more, and now and then it comes to nothing. */
        int eatsLonger;
        double eatFails;
        /** Out of nowhere something takes 8 to 35 health, as other players do, and we begin hurt and hungry. */
        double blow;
        boolean poorly;
        int routeTicks = 4;
    }

    private record Event(int tick, long order, Runnable what) { }
    private static final class Ball { double x, y, z, vx, vy, vz, ax, ay, az; int from, age; boolean skull; }

    /** A ghast or a wither, with the ranges and pauses of the game, and simpler ways. */
    private static final class Hunter { boolean wither, after; double x, y, z, vx, vy, vz, toX, toY, toZ; int charge; final int[] next = new int[3]; }

    private static final class Archer { double x, y, z; int drawn; }
    private static final class Arrow { double x, y, z, vx, vy, vz; int age; }
    private final Map<Long, List<Archer>> archers = new HashMap<>();
    private final List<Arrow> arrows = new ArrayList<>();
    int arrowsShot, arrowHits;

    static final int CIRCLES = 300, FORGOTTEN = 24;

    final Terrain terrain;
    final Faults faults;
    final Random random;
    double goalX, goalZ;
    final Land land = new Land();
    NetherFlight flight;
    final Traps traps = new Traps();
    private final PriorityQueue<Event> events = new PriorityQueue<>((a, b) -> a.tick != b.tick ? Integer.compare(a.tick, b.tick) : Long.compare(a.order, b.order));
    private long eventOrder;
    /** Lava as it is on the server when that hears where we are now, and as far as we have been told. */
    final Flow flow;
    private final Map<Long, long[]> toldLava = new HashMap<>();
    private final int ticked;
    private final boolean oldLand;
    private int newsAt;
    private int session;

    int t;
    double x, y, z, vx, vy, vz, fallen;
    boolean onGround, gliding, jumpHeld, inLava, movedBack;
    int burningUntil, hurtAt = -99;
    private double lastHurt;
    boolean burning;
    int rockets = 640, wear = 432, spares = 4;
    /** Food, what is on top of the health, and until when the effects last. */
    double health = 20, extra, saturation = 14.4, exhaustion;
    int food = 20, healTimer, fireTicks, regenUntil, extraUntil, proofUntil, toughUntil;
    int steaks = 64, apples = 16, enchanted = 8, potions, totems = 5;
    boolean totemInHand = true;
    private NetherFlight.Use eats = NetherFlight.Use.NOTHING;
    private int eaten, eatsFor;
    private boolean popped;
    private final Random hunt;
    private final Map<Long, Hunter> hunters = new HashMap<>();
    int skullAt = -1, witherUntil, hunterShots, hunterHits, skullHits, met;
    /** Hits by what it was doing, and how long it did that. */
    final Map<String, Integer> hitWhile = new java.util.TreeMap<>(), did = new java.util.TreeMap<>(), usedWhile = new HashMap<>();
    private record Known(NetherFlight.Body body, NetherFlight.Bag bag) { }
    private final ArrayDeque<Known> known = new ArrayDeque<>();
    private Known heard;
    /** Netherite without the chestplate, and with plain or fire protection on it: how much of the damage of lava gets through. */
    double lavaHurts = 4 * (1 - (12 - 4 / 4.25) / 25);
    private final ArrayDeque<double[]> past = new ArrayDeque<>();
    private final List<Ball> balls = new ArrayList<>();
    int ping;
    private final int view;
    double chunksPerTick;
    private double budget;
    private int noChunksUntil, stalledUntil, dudsUntil;
    /** Our steps while the server stood still. */
    private final List<double[]> unheard = new ArrayList<>();
    int farBacks, stalls, mostAtOnce, swapsAtOnce, swaps;
    private int heardAt, burst, swapsThen;
    boolean atHand = true;
    private boolean synced;
    double farthest;
    private boolean stopping;
    /** Chunks the server has sent, and the tick from which it counts them as loaded, or MAX while they are on their way. */
    private final Map<Long, Integer> sent = new HashMap<>();
    private final Map<Long, Boolean> refused = new HashMap<>();

    // What came of it.
    String name = "", end, how = "";
    boolean dead;
    int touches, landings, lavaTicks, lavaTouches, ranTouches, usedRockets, wornOff, backs, ownBacks, holds, stops, waits, noWayOut, rejoins, shots, ballHits, softTouches, stoodStill;
    double flown, damage, least = 20;
    int pops, ateFood, ateApples, ateEnchanted, drank, firstPop, leftInLava;
    long nanos, worstNanos, searchNanos, worstSearch;
    int searches;
    private long asked;
    final List<Integer> searchMicros = new ArrayList<>(), tickMicros = new ArrayList<>();
    final double[] flownIn = new double[Terrain.BIOMES.length];
    final int[] touchesIn = new int[Terrain.BIOMES.length];
    final ArrayDeque<String> log = new ArrayDeque<>();
    boolean keepLog;
    private int touchedAt = -99, lavaAt = -999;
    /** Ticks with the lava sea at most 3, 6 and 10 blocks below, ticks it turned around in, and the most whole turns one way within a second. */
    final int[] lowOver = new int[3];
    /** Ticks it stood still in the air less than 10 blocks above the lava sea. */
    int stoodLow;
    int flips, mostTurns;
    private double lookedAt, turned;
    private final ArrayDeque<Double> turns = new ArrayDeque<>();
    /** The start was in the way of lava, which says nothing about how it flies. */
    boolean lavaAtStart;
    private double stillX, stillY, stillZ;
    private int stillSince;

    FakeGame(Terrain terrain, Faults faults, long seed, RouteSearch search, double x, double y, double z, double goalX, double goalZ, double tolerance) {
        this.terrain = terrain;
        this.goalX = goalX;
        this.goalZ = goalZ;
        this.faults = faults;
        // Seeds side by side give almost the same first number, and with that the same ping for all of them.
        random = new Random(new java.util.SplittableRandom(seed).nextLong());
        hunt = new Random(seed * 17 + 3);
        this.x = x;
        this.y = y;
        this.z = z;
        ping = (int) Math.round(between(faults.pingFrom, faults.pingTo) / 50.0);
        view = (int) Math.round(between(faults.viewFrom, faults.viewTo));
        chunksPerTick = between(faults.chunksFrom, faults.chunksTo) / 20;
        // Other dice, so that the same seed starts the same with and without it.
        Random r = new Random(seed * 31 + 7);
        ticked = 3 + r.nextInt(Math.max(1, view - 2));
        oldLand = r.nextDouble() < faults.oldLand;
        flow = !faults.flow ? null : new Flow(terrain, seed, (bx, by, bz, lava) -> {
            // As old as the whole way there and back: that much later the server judges where we are.
            newsAt = Math.max(newsAt, t + Math.max(1, ping + (faults.jitter == 0 ? 0 : r.nextInt(faults.jitter + 1))));
            newsAt = (newsAt + faults.bundle - 1) / faults.bundle * faults.bundle;
            events.add(new Event(newsAt, eventOrder++, () -> told(bx, by, bz, lava)));
        });
        this.search = search;
        crowdPhase = (int) Math.floorMod(seed * 7, 20);
        fly(goalX, goalZ, tolerance);
        if (faults.poorly) {
            health = 11 + r.nextInt(10);
            food = 6 + r.nextInt(15);
            saturation = r.nextInt(food);
            totems = 1 + r.nextInt(6);
        }
        if (oldLand) {
            runLava();
            while (!events.isEmpty()) events.poll().what.run();
        }
        if (faults.startFalling) join();
        else {
            // Everything in sight is there already, and it glides.
            gliding = true;
            for (int i = 0; i < 4; i++) serve(true);
        }
    }

    private final RouteSearch search;
    /** When in each second they hit, another moment in each flight. */
    private final int crowdPhase;

    /** Another flight from where it is, with the same land, like the plugin begins one for each goal. */
    void fly(double goalX, double goalZ, double tolerance) {
        this.goalX = goalX;
        this.goalZ = goalZ;
        flight = new NetherFlight(land, traps, goalX, goalZ, tolerance, new Router() {
            private RouteSearch.Route found;
            private int at;
            private boolean busy;
            @Override public void ask(RouteSearch.Want want) {
                if (busy) return;
                busy = true;
                found = search.find(want);
                asked += found.nanos();
                searchNanos += found.nanos();
                worstSearch = Math.max(worstSearch, found.nanos());
                searchMicros.add((int) (found.nanos() / 1000));
                // The flight leaves time between long searches. Told what a slow core takes, each seed gives the same flight every time.
                found = new RouteSearch.Route(found.points(), found.arrives(), found.cut(), found.rest(), found.closed(), found.looked(), found.looked() * 1000L);
                // A long one takes longer than that too, about 50 ms for so many cells.
                at = t + 1 + random.nextInt(FakeGame.this.faults.routeTicks) + found.looked() / 50_000;
                searches++;
            }
            @Override public RouteSearch.Route take() {
                if (!busy || t < at) return null;
                busy = false;
                return found;
            }
            @Override public boolean busy() { return busy; }
        });
        flight.mayStop(!Boolean.getBoolean("neverStop"));
        flight.standsStill = !Boolean.getBoolean("circles");
        flight.keepTotems(Integer.getInteger("keep", NetherFlight.TOTEMS_KEPT));
    }

    private void told(int bx, int by, int bz, boolean lava) {
        long[] bits = toldLava.computeIfAbsent(key(bx >> 4, bz >> 4), k -> new long[Land.LONGS]);
        int i = ((bz & 15) * 16 + (bx & 15)) * 2 + (by >> 6);
        bits[i] = lava ? bits[i] | 1L << by : bits[i] & ~(1L << by);
        if (sent.containsKey(key(bx >> 4, bz >> 4))) land.changed(bx, by, bz, lava, lava, false, false);
    }

    /** What is there. */
    private int block(int bx, int by, int bz) { return flow != null && flow.lava(bx, by, bz) ? Terrain.LAVA : terrain.block(bx, by, bz); }

    private boolean toldLava(int bx, int by, int bz) {
        if (terrain.block(bx, by, bz) == Terrain.LAVA) return true;
        if (by < 0 || by >= Land.HEIGHT) return false;
        long[] bits = toldLava.get(key(bx >> 4, bz >> 4));
        return bits != null && (bits[((bz & 15) * 16 + (bx & 15)) * 2 + (by >> 6)] >>> by & 1) != 0;
    }

    private void came(int px, int pz) {
        var p = terrain.at(px, pz);
        long[] ran = toldLava.get(key(px, pz));
        if (ran == null) {
            land.came(px, pz, p.blocks());
            return;
        }
        var b = p.blocks();
        long[] blocked = b.blocked().clone(), lava = b.lava().clone(), light = b.light().clone();
        for (int i = 0; i < ran.length; i++) {
            blocked[i] |= ran[i];
            lava[i] |= ran[i];
            light[i] &= ~ran[i];
        }
        land.came(px, pz, new Land.Blocks(blocked, lava, b.still(), light));
    }

    private void runLava() {
        if (flow == null) return;
        int cx = Land.chunk(x), cz = Land.chunk(z), far = view + 2;
        if (oldLand) for (int dz = -far; dz <= far; dz++) for (int dx = -far; dx <= far; dx++) flow.old(cx + dx, cz + dz);
        else {
            flow.around(cx, cz, ticked);
            flow.tick(t);
        }
        if (t % 200 != 0) return;
        flow.forget(cx, cz, FORGOTTEN);
        toldLava.keySet().removeIf(k -> Math.abs((int) (k >> 32) - cx) > FORGOTTEN || Math.abs((int) (long) k - cz) > FORGOTTEN);
    }

    private double between(double from, double to) { return from + random.nextDouble() * (to - from); }
    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    private void later(int ticks, Runnable what) {
        int s = session;
        events.add(new Event(t + Math.max(1, ticks), eventOrder++, () -> { if (s == session) what.run(); }));
    }
    private int late() { return faults.jitter == 0 ? 0 : random.nextInt(faults.jitter + 1); }
    private int oneWay() { return ping / 2; }
    private static final int TOLD_MORE = Integer.getInteger("pingMore", 0);
    private int told() { return TOLD_MORE + (t >= faults.pingKnown ? ping : Math.max(1, ping * t / faults.pingKnown)); }

    /** In the air after a login: nothing is loaded, it falls, and has no glide. */
    private void join() {
        session++;
        sent.clear();
        refused.clear();
        balls.clear();
        past.clear();
        noChunksUntil = stalledUntil = 0;
        // How far it fell is saved by the server.
        vx = vy = vz = 0;
        gliding = burning = jumpHeld = onGround = pretends = false;
        if (refuses > 0 && random.nextDouble() >= faults.refuseStays) refuses = 0;
        if (faults.joinRefuses > 0) refuses = Math.max(refuses, 1 + random.nextInt(faults.joinRefuses));
        synced = true;
        burningUntil = 0;
    }

    /** One tick. Returns whether it goes on. */
    boolean tick() {
        t++;
        runLava();
        // Even when nothing happens the server says what time it is every second.
        if (t >= stalledUntil && (t % 20 == 0 || !events.isEmpty() && events.peek().tick <= t)) heardAt = t;
        if (t == stalledUntil) {
            burst = usedRockets;
            swapsThen = swaps;
        }
        while (t >= stalledUntil && !events.isEmpty() && events.peek().tick <= t) events.poll().what.run();
        if (t == stalledUntil && t > 0) {
            mostAtOnce = Math.max(mostAtOnce, usedRockets - burst);
            swapsAtOnce = Math.max(swapsAtOnce, swaps - swapsThen);
        }
        serve(false);
        land.settle((cx, cz) -> sent.getOrDefault(key(cx, cz), Integer.MAX_VALUE) <= t);
        trouble();
        burning = t < burningUntil;
        // Our health and what we have we know as late as everything else.
        known.add(new Known(new NetherFlight.Body(health, extra, food, saturation, Math.max(0, proofUntil - t), fireTicks > 0), new NetherFlight.Bag(steaks, apples, enchanted, potions, totems, totemInHand)));
        while (known.size() > (t < stalledUntil ? 1000 : ping + 1)) known.poll();
        if (heard == null || t >= stalledUntil) heard = known.peek();
        List<NetherFlight.Fireball> seen = new ArrayList<>();
        if (faults.seesBalls) for (Ball b : balls) if (b.age > oneWay()) seen.add(new NetherFlight.Fireball(b.x, b.y, b.z, b.vx, b.vy, b.vz));
        asked = 0;
        long began = System.nanoTime();
        if (faults.tellsSilence) flight.silent(t - heardAt);
        if (faults.crowd) flight.monsters(List.of(new double[]{x, y - land.below(x, y, z, 40), z}));
        if (faults.seesShooters) flight.shooters(shooters());
        var order = flight.tick(new NetherFlight.Now(x, y, z, vx, vy, vz, onGround, inLava, gliding, burning, heard.body, heard.bag, rockets, wear, spares, told(), movedBack, popped, seen));
        long took = System.nanoTime() - began;
        nanos += took -= asked;
        worstNanos = Math.max(worstNanos, took);
        if ((t & 15) == 0) tickMicros.add((int) (took / 1000));
        movedBack = popped = false;
        // In the plugin someone else lands it then.
        if (flight.mustLand() != null) {
            end = "Asks to be landed: " + flight.mustLand();
            return false;
        }
        if (order.kind() != NetherFlight.Kind.LOG_OUT && !flight.wayOut() && !onGround) noWayOut++;
        if (flight.waiting()) waits++;
        if (keepLog) {
            log.add(String.format("t%d %.2f %.2f %.2f v %.2f %.2f %.2f %s%s%s%s hp %.0f wear %d of %d ping %d | %s %.0f %.0f%s%s%s %s way %d out %s", t, x, y, z, vx, vy, vz, gliding ? "G" : "-", burning ? "R" : "-", onGround ? "g" : "-", inLava ? "L" : "-", health + extra, wear, spares, ping,
                order.kind(), order.yaw(), order.pitch(), order.jump() ? " jump" : "", order.rocket() ? " rocket" : "", (order.swap() ? " swap" : "") + (order.totem() ? " totem" : "") + (order.use() != NetherFlight.Use.NOTHING ? " " + order.use() : ""), flight.doing(), flight.way().length, flight.wayOut() + " " + flight.hangs()));
            if (log.size() > 80) log.poll();
        }
        if (order.kind() == NetherFlight.Kind.LOG_OUT) {
            if (inLava) leftInLava++;
            if (!order.comeBack()) {
                end = order.why();
                return false;
            }
            rejoins++;
            how = order.why();
            left.merge(how.replaceAll("[0-9]+", "#"), 1, Integer::sum);
            double[] p = past.isEmpty() ? new double[]{x, y, z} : past.peekFirst();
            x = p[0];
            y = p[1];
            z = p[2];
            join();
            flight.rejoined();
            return true;
        }
        if (order.swap() && spares > 0 && random.nextDouble() >= faults.swapFails) later(1 + late(), () -> {
            swaps++;
            // A good one that was worn goes back to the others.
            if (wear < 300) spares--;
            wear = 432;
        });
        order = byHand(order);
        use(order.rocket() ? NetherFlight.Use.NOTHING : order.use());
        if (order.totem() && totems > 0) later(1 + late(), () -> totemInHand = totems > 0);
        if (order.kind() == NetherFlight.Kind.HOLD) {
            holds++;
            if (order.rocket() && gliding) fire(order.yaw());
            jumpHeld = false;
            // Next to missing land the server says nothing about it, as seen on 2b2t in the overworld.
            boolean stop = true;
            for (int i = 0; i < 9 && stop; i++) stop = land.ready(x + (i % 3 - 1) * 16, z + (i / 3 - 1) * 16);
            if (stop && !stopping) {
                stops++;
                if (random.nextDouble() < faults.stopRefused) later(ping + late(), () -> back(true));
            }
            stopping = stop;
            theirs();
        } else {
            stopping = false;
            move(order);
            theirYaw = order.yaw();
            theirPitch = order.pitch();
            theirs();
            if (dead) return false;
        }
        past.add(new double[]{x, y, z, vx, vy, vz});
        while (past.size() > ping + 4) past.poll();
        watch(order);
        if (order.kind() == NetherFlight.Kind.HOLD) around();
        hangs();
        // A server that hangs moves nothing else either.
        if (t >= stalledUntil) {
            fireballs();
            life();
        }
        if (dead) return false;
        if (Math.abs(x - stillX) + Math.abs(y - stillY) + Math.abs(z - stillZ) > 8) {
            stillX = x;
            stillY = y;
            stillZ = z;
            stillSince = t;
        } else if (t - stillSince > 3000) {
            stoodStill++;
            stillSince = t;
        }
        return true;
    }

    private void watch(NetherFlight.Order order) {
        if (gliding) for (int down = 1; down <= 10; down++) {
            int kind = terrain.block(floor(x), floor(y) - down, floor(z));
            if (kind == Terrain.AIR) continue;
            if (kind == Terrain.LAVA) for (int i = 0; i < 3; i++) if (down <= (i == 0 ? 3 : i == 1 ? 6 : 10)) lowOver[i]++;
            break;
        }
        if (order.kind() == NetherFlight.Kind.HOLD) {
            if (flight.doing().startsWith("Standing")) for (int down = 1; down < 10 && terrain.block(floor(x), floor(y) - down + 1, floor(z)) == Terrain.AIR; down++)
                if (terrain.block(floor(x), floor(y) - down, floor(z)) == Terrain.LAVA) stoodLow++;
            return;
        }
        double by = Math.IEEEremainder(order.yaw() - lookedAt, 360);
        lookedAt = order.yaw();
        if (t > 40 && Math.abs(by) > 120) flips++;
        turned += by;
        turns.add(turned);
        if (turns.size() > 20) mostTurns = Math.max(mostTurns, (int) Math.abs(turned - turns.poll()) / 360);
    }

    /** Counts the time it stays within 10 blocks for more than 5 seconds, and the rockets that takes: on its way, and while it waits for something. */
    private void hangs() {
        // The most rockets in any minute.
        if (t % 20 == 0) {
            lately.add(usedRockets);
            if (lately.size() > 61) lately.poll();
            mostAMinute = Math.max(mostAMinute, usedRockets - lately.peek());
        }
        if (flight.arrived()) return;
        if (Math.hypot(x - wideX, z - wideZ) > 40) {
            wideX = x;
            wideZ = z;
            wideSince = t;
            wideRockets = usedRockets;
        } else if (t - wideSince >= 600) {
            wideTicks += t - wideSince == 600 ? 600 : 1;
            wideUsed += usedRockets - wideRockets;
            wideRockets = usedRockets;
            longestWide = Math.max(longestWide, t - wideSince);
        }
        boolean waits = !flight.doing().equals("Flying");
        if (waits != hangWaits || Math.abs(x - hangX) + Math.abs(y - hangY) + Math.abs(z - hangZ) > 10) {
            hangX = x;
            hangY = y;
            hangZ = z;
            hangSince = t;
            hangRockets = usedRockets;
            hangWaits = waits;
        } else if (t - hangSince == 100) hung(waits, 100, usedRockets - hangRockets);
        else if (t - hangSince > 100) hung(waits, 1, usedRockets - hangRockets);
        if (t - hangSince >= 100) {
            hangRockets = usedRockets;
            if (!waits) longestHang = Math.max(longestHang, t - hangSince);
        }
    }

    private void hung(boolean waits, int ticks, int used) {
        if (waits) {
            waitTicks += ticks;
            waitRockets += used;
        } else {
            hungTicks += ticks;
            hungRockets += used;
        }
    }

    private final ArrayDeque<Integer> lately = new ArrayDeque<>();
    private double hangX, hangY, hangZ;
    private int hangSince, hangRockets;
    private boolean hangWaits;
    private double wideX = 1e9, wideZ;
    private int wideSince, wideRockets;
    int wideTicks, wideUsed, longestWide;
    int hungTicks, hungRockets, longestHang, waitTicks, waitRockets, mostAMinute;

    // ---- the server ----

    /** It has been standing there for so long already while the first land came. */
    void stood(int ticks) { for (int i = 0; i < ticks; i++) serve(false); }

    private void serve(boolean atOnce) {
        double[] at = past.isEmpty() || past.size() < ping ? new double[]{x, y, z} : past.toArray(new double[0][])[past.size() - 1 - Math.min(past.size() - 1, oneWay())];
        int cx = Land.chunk(at[0]), cz = Land.chunk(at[2]);
        if (t % 20 == 0) sent.keySet().removeIf(k -> {
            int kx = (int) (k >> 32), kz = (int) (long) k;
            if (Math.abs(kx - cx) <= view + 1 && Math.abs(kz - cz) <= view + 1) return false;
            later(oneWay(), () -> land.left(kx, kz));
            return true;
        });
        if (faults.drought > 0 && t > noChunksUntil && random.nextDouble() < faults.drought) noChunksUntil = t + 20 + random.nextInt(20 * faults.droughtSeconds);
        if (t < noChunksUntil && !atOnce) return;
        budget = atOnce ? 1000 : Math.min(8, budget + chunksPerTick);
        for (int r = 0; r <= view && budget >= 1; r++) for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r || budget < 1) continue;
            int px = cx + dx, pz = cz + dz;
            long k = key(px, pz);
            if (sent.containsKey(k) || t < faults.notUntil && faults.notYet.test(pz)) continue;
            boolean close = r <= 1;
            if (refused.computeIfAbsent(k, q -> !close && random.nextDouble() < faults.never)) continue;
            budget--;
            sent.put(k, Integer.MAX_VALUE);
            if (atOnce) {
                came(px, pz);
                sent.put(k, 0);
                continue;
            }
            later(oneWay() + late(), () -> {
                if (!sent.containsKey(k)) return;
                came(px, pz);
                sent.put(k, t + 1 + late());
            });
        }
        if (atOnce) do land.settle((a, b) -> true); while (!land.followed());
    }

    private void trouble() {
        if (t > stalledUntil && random.nextDouble() < faults.stall) {
            stalledUntil = t + (faults.stallFor > 0 ? faults.stallFor : faults.longStalls ? 40 + random.nextInt(360) : 20 + random.nextInt(80));
            stalls++;
            unheard.clear();
        }
        if (faults.farBack && t < stalledUntil) unheard.add(new double[]{x, y, z, vx, vy, vz});
        if (faults.farBack && t == stalledUntil && unheard.size() > 5) tooFast();
        if (t > dudsUntil && random.nextDouble() < faults.dudsInARow) dudsUntil = t + 20 + random.nextInt(40);
        if (random.nextDouble() < faults.moveBack) back(false);
        if (random.nextDouble() < faults.elytraBreaks) {
            wear = 1;
            later(oneWay(), () -> { if (wear <= 1) gliding = false; });
        }
        if (random.nextDouble() < faults.kick) {
            rejoins++;
            join();
            flight.rejoined();
            return;
        }
        if (random.nextDouble() < faults.fireball) ghast();
        if (t == skullAt) {
            hurt(8, "a skull");
            witherUntil = t + 800;
        }
        if (faults.ghasts > 0 && t >= stalledUntil) hunters(false, faults.ghasts);
        if (faults.withers > 0 && t >= stalledUntil) hunters(true, faults.withers);
        if (faults.archers > 0 && t >= stalledUntil) archers();
        did.merge(flight.doing(), 1, Integer::sum);
        if (faults.crowd && (t + crowdPhase) % 20 == 0 && land.below(x, y, z, 3) < 3) {
            crowdHits++;
            hurt(6, "a piglin");
        }
        if (faults.blow > 0 && random.nextDouble() < faults.blow) hurt(8 + random.nextInt(28), "a blow");
        if (gliding && t % 20 == 0 && random.nextDouble() < 0.3) {
            wornOff++;
            if (--wear <= 1) {
                wear = 1;
                gliding = false;
            }
        }
    }

    /** The server puts us where it saw us last, which was a while ago when we hear of it. */
    private void back(boolean ours) {
        if (past.isEmpty()) return;
        if (ours) ownBacks++;
        back(past.peekFirst());
    }

    private void tooFast() {
        double[] first = unheard.getFirst(), to = first;
        for (int i = 0; i < unheard.size(); i++) {
            double[] p = unheard.get(i);
            // It allows more for the first five.
            if (Math.hypot(Math.hypot(p[0] - first[0], p[2] - first[2]), p[1] - first[1]) > Math.sqrt(300 * (i < 5 ? i + 1 : 1))) break;
            to = p;
        }
        if (to == unheard.getLast()) return;
        double[] there = to;
        later(ping + late(), () -> {
            farBacks++;
            farthest = Math.max(farthest, Math.hypot(there[0] - x, there[2] - z));
            back(there);
            vx = vy = vz = 0;
        });
    }

    void back(double[] p) {
        backs++;
        x = p[0];
        y = p[1];
        z = p[2];
        double keep = random.nextInt(3) == 0 ? 1 : 0;
        vx = p[3] * keep;
        vy = p[4] * keep;
        vz = p[5] * keep;
        theirGlide = false;
        fallen = 0;
        movedBack = synced = true;
        onGround = false;
        if (random.nextDouble() >= faults.loseGlide) return;
        gliding = false;
        if (refuses == 0 && random.nextDouble() < faults.refuse) refuseStarts();
        // Sometimes the news about the old glide comes when the new one has begun.
        if (random.nextDouble() < faults.lateGlideOff) later(2 + random.nextInt(ping + 2), () -> gliding = false);
    }

    int refuses, refusedRows, refusedStarts;
    /** Why it logged out to join again, and how often. */
    final java.util.Map<String, Integer> left = new java.util.TreeMap<>();
    private boolean pretends, keepsFall;
    /** Where the server has us while we think we glide: x, y, z, how fast it falls and how far it fell. */
    private double[] there;

    void refuseStarts() {
        refuses = 5;
        refusedRows++;
        keepsFall = random.nextBoolean();
    }

    /** We begin to glide, but for the server we go on falling, and it tells us so with its answer. */
    private void pretend() {
        refuses--;
        refusedStarts++;
        pretends = true;
        there = new double[]{x, y, z, vy, fallen};
        later(ping + late(), () -> {
            pretends = gliding = false;
            back(new double[]{there[0], there[1], there[2], 0, 0, 0});
            gliding = false;
            vy = keepsFall ? there[3] : 0;
            fallen = there[4];
        });
    }

    private void fallThere() {
        there[3] = (there[3] - 0.08) * 0.98;
        for (double left = -there[3]; left > 0; left -= 0.25) {
            double step = Math.min(left, 0.25);
            if (block(floor(there[0]), floor(there[1]), floor(there[2])) == Terrain.LAVA || !fits(there[0], there[1] - step, there[2], 0.6)) return;
            there[1] -= step;
            there[4] += step;
        }
    }

    /** What NetherWings does with it: rockets have to be fetched from the bag first, and that only works with no key down. */
    private NetherFlight.Order byHand(NetherFlight.Order o) {
        boolean jump = o.jump(), rocket = o.rocket(), eats = !rocket && o.use() != NetherFlight.Use.NOTHING;
        if (!atHand) {
            boolean lets = inLava && !eats;
            if (rocket) flight.notUsed();
            rocket = false;
            if ((lets || !jump) && !eats && !jumpHeld) atHand = true;
            if (lets) jump = false;
        }
        // Zenith takes us to be on the ground for a tick then.
        if (jump && synced && !inLava) {
            jump = false;
            flight.notJumped();
        }
        if (o.kind() == NetherFlight.Kind.FLY) synced = false;
        return new NetherFlight.Order(o.kind(), o.yaw(), o.pitch(), jump, rocket, o.kind() == NetherFlight.Kind.HOLD ? NetherFlight.Use.NOTHING : o.use(), o.totem(), o.swap(), o.why(), o.comeBack());
    }

    private void fire(double yaw) {
        usedWhile.merge(flight.doing(), 1, Integer::sum);
        double past = ((yaw % 90) + 90) % 90;
        boolean lost = random.nextDouble() < faults.dud || t < dudsUntil || pretends;
        boolean early = random.nextDouble() < faults.burst || past > 64 && past < 84 && Math.sqrt(vx * vx + vy * vy + vz * vz) > 1 && random.nextInt(3) > 0;
        int burns = early ? 2 + random.nextInt(5) : 40 + random.nextInt(6) + random.nextInt(7);
        later(ping + late(), () -> {
            if (lost) return;
            rockets--;
            if (++usedRockets % 64 == 0) atHand = false;
            burningUntil = Math.max(burningUntil, t + burns);
        });
        if (!lost) theirRocket = Math.max(theirRocket, t + burns);
    }

    // ---- moving ----

    private void move(NetherFlight.Order order) {
        if (order.rocket() && gliding) fire(order.yaw());
        if (Math.abs(vx) < 0.003) vx = 0;
        if (Math.abs(vy) < 0.003) vy = 0;
        if (Math.abs(vz) < 0.003) vz = 0;
        boolean pressed = order.jump() && !jumpHeld;
        jumpHeld = order.jump();
        if (pressed && !onGround && !gliding && wear > 1) {
            gliding = true;
            if (refuses > 0) pretend();
        }
        if (pretends) fallThere();
        if (order.jump() && inLava) vy += 0.04;
        else if (pressed && onGround) vy = 0.42;
        float p = order.pitch() * (float) (Math.PI / 180), a = -order.yaw() * (float) (Math.PI / 180);
        double lx = sin(a) * cos(p), ly = -sin(p), lz = cos(a) * cos(p);
        double ox = x, oy = y, oz = z;
        boolean hit;
        if (inLava) {
            hit = shift(vx, vy, vz);
            boolean falls = vy <= 0;
            vx *= 0.5;
            if (lavaDepth() <= 0.4) {
                vy *= 0.8;
                vy = falls && Math.abs(vy - 0.005) >= 0.003 && Math.abs(vy - 0.005) < 0.003 ? -0.003 : vy - 0.005;
            } else vy *= 0.5;
            vy -= 0.02;
            vz *= 0.5;
            // At the edge of a pool it is lifted out.
            if (hit && (vx == 0 || vz == 0) && fits(x + vx, y + vy + 0.6, z + vz, tall())) vy = 0.3;
        } else if (gliding) {
            glide(lx, lz, p);
            hit = shift(vx, vy, vz);
        } else {
            hit = shift(vx, vy, vz);
            double drag = onGround ? 0.546 : 0.91;
            vx *= drag;
            vz *= drag;
            vy = (vy - 0.08) * 0.98;
        }
        double far = Math.sqrt((x - ox) * (x - ox) + (y - oy) * (y - oy) + (z - oz) * (z - oz));
        // Only standing on the floor is no touch.
        if (onGround && !gliding && far == 0) hit = false;
        int biome = terrain.at(Land.chunk(x), Land.chunk(z)).biome();
        // Going round in circles while it waits is no distance.
        if (!flight.waiting() && !flight.arrived()) {
            flown += far;
            flownIn[biome] += far;
        }
        if (gliding && vy > -0.5) fallen = Math.min(fallen, 1);
        if (y < oy) fallen += oy - y;
        if (onGround) {
            if (fallen > 3) hurt(fallen - 3, "falling");
            fallen = 0;
            if (gliding) landings++;
            gliding = false;
        }
        if (hit) {
            if (t - touchedAt > 20) {
                touches++;
                touchesIn[biome]++;
            }
            touchedAt = t;
        }
        around();
        if (burning && gliding) {
            vx += lx * 0.1 + (lx * 1.5 - vx) * 0.5;
            vy += ly * 0.1 + (ly * 1.5 - vy) * 0.5;
            vz += lz * 0.1 + (lz * 1.5 - vz) * 0.5;
        }
        // Into land the server doesn't count as loaded: moved back.
        if (sent.getOrDefault(key(Land.chunk(x), Land.chunk(z)), Integer.MAX_VALUE) > t) {
            x = ox;
            y = oy;
            z = oz;
            later(ping, () -> back(true));
        }
    }

    // The server flies along with its own speed, each tick from where we said we are, and only that hurts at a wall. It pushes from
    // the tick we use a rocket in, and we see that rocket a whole ping later. Times are ours, since all we say is late by the same.
    private double theirX, theirY, theirZ;
    private float theirYaw, theirPitch;
    private int theirRocket;
    private boolean theirGlide;
    private final Random between = new Random(5);
    /** Hits at a wall that hurt, those of more than 3, and the worst. */
    int walls, hardWalls, crowdHits;
    double worstWall;

    private void theirs() {
        if (!gliding || pretends || inLava || onGround) {
            theirGlide = false;
            return;
        }
        if (!theirGlide) {
            theirX = vx;
            theirY = vy;
            theirZ = vz;
        }
        theirGlide = true;
        if (t < stalledUntil) return;
        // What we say comes a little early or late, and then it goes on from the same place twice.
        for (int i = faults.jitter > 0 && between.nextInt(10) == 0 ? 2 : 1; i > 0; i--) theirTick();
    }

    private void theirTick() {
        double[] ours = {x, y, z, vx, vy, vz};
        float p = theirPitch * (float) (Math.PI / 180), a = -theirYaw * (float) (Math.PI / 180);
        double lx = sin(a) * cos(p), ly = -sin(p), lz = cos(a) * cos(p);
        vx = theirX;
        vy = theirY;
        vz = theirZ;
        if (t < theirRocket) {
            vx += lx * 0.1 + (lx * 1.5 - vx) * 0.5;
            vy += ly * 0.1 + (ly * 1.5 - vy) * 0.5;
            vz += lz * 0.1 + (lz * 1.5 - vz) * 0.5;
        }
        double before = Math.hypot(vx, vz);
        glide(lx, lz, p);
        double d = shift(vx, vy, vz) ? (before - Math.hypot(vx, vz)) * 10 - 3 : 0;
        theirX = vx;
        theirY = vy;
        theirZ = vz;
        x = ours[0];
        y = ours[1];
        z = ours[2];
        vx = ours[3];
        vy = ours[4];
        vz = ours[5];
        onGround = false;
        if (d <= 0) return;
        walls++;
        if (d > 3) hardWalls++;
        worstWall = Math.max(worstWall, d);
        if (keepLog) log.add(String.format("t%d THE SERVER HITS A WALL: %.1f, look %.0f %.0f, its speed %.2f %.2f %.2f, rocket %s", t, d, theirYaw, theirPitch, theirX, theirY, theirZ, t < theirRocket));
        hurt(d, "a wall");
    }

    private static final float[] SINES = new float[65536];
    static { for (int i = 0; i < SINES.length; i++) SINES[i] = (float) Math.sin(i * Math.PI * 2 / 65536); }
    private static float sin(float v) { return SINES[(int) (v * 10430.378f) & 65535]; }
    private static float cos(float v) { return SINES[(int) (v * 10430.378f + 16384f) & 65535]; }

    /** The game's own order and rounding, written apart from {@link Glide} so that a mistake there shows. */
    private void glide(double lx, double lz, float pitch) {
        double flat = Math.sqrt(lx * lx + lz * lz), fast = Math.sqrt(vx * vx + vz * vz), c = Math.cos(pitch);
        c *= c;
        vy += 0.08 * (-1 + c * 0.75);
        if (vy < 0 && flat > 0) {
            double i = vy * -0.1 * c;
            vx += lx * i / flat;
            vy += i;
            vz += lz * i / flat;
        }
        if (pitch < 0 && flat > 0) {
            double i = fast * -sin(pitch) * 0.04;
            vx += -lx * i / flat;
            vy += i * 3.2;
            vz += -lz * i / flat;
        }
        if (flat > 0) {
            vx += (lx / flat * fast - vx) * 0.1;
            vz += (lz / flat * fast - vz) * 0.1;
        }
        vx *= 0.99f;
        vy *= 0.98f;
        vz *= 0.99f;
    }

    private double tall() { return gliding || !fits(x, y, z, 1.8) ? 0.6 : 1.8; }

    private static final double EDGE = 1e-7;

    private boolean fits(double x, double y, double z, double tall) {
        for (int bx = floor(x - 0.3 + EDGE); bx <= floor(x + 0.3 - EDGE); bx++) for (int bz = floor(z - 0.3 + EDGE); bz <= floor(z + 0.3 - EDGE); bz++)
            for (int by = floor(y + EDGE); by <= floor(y + tall - EDGE); by++) if (terrain.block(bx, by, bz) == Terrain.SOLID) return false;
        return true;
    }

    private static int floor(double v) { return (int) Math.floor(v); }

    /** Up and down first, then the shorter way and the longer one. Whatever is hit stops that part. */
    private boolean shift(double dx, double dy, double dz) {
        double tall = tall();
        double ny = slide(1, dy, tall);
        y += ny;
        boolean hitY = Math.abs(ny - dy) > EDGE, hitX, hitZ;
        if (Math.abs(dx) < Math.abs(dz)) {
            hitZ = z(dz, tall);
            hitX = x(dx, tall);
        } else {
            hitX = x(dx, tall);
            hitZ = z(dz, tall);
        }
        onGround = hitY && dy < 0;
        if (hitY) vy = 0;
        if (hitX) vx = 0;
        if (hitZ) vz = 0;
        return hitX || hitZ || hitY;
    }

    private boolean x(double d, double tall) {
        double n = slide(0, d, tall);
        x += n;
        return Math.abs(n - d) > EDGE;
    }

    private boolean z(double d, double tall) {
        double n = slide(2, d, tall);
        z += n;
        return Math.abs(n - d) > EDGE;
    }

    /** How far the player gets along one axis. */
    private double slide(int axis, double d, double tall) {
        if (d == 0) return 0;
        double[] low = {x - 0.3, y, z - 0.3}, high = {x + 0.3, y + tall, z + 0.3};
        double front = d > 0 ? high[axis] : low[axis];
        int first = d > 0 ? (int) Math.ceil(front - EDGE) : floor(front + EDGE) - 1, last = d > 0 ? floor(front + d - EDGE) : floor(front + d + EDGE);
        int p = (axis + 1) % 3, q = (axis + 2) % 3;
        int p0 = floor(low[p] + EDGE), p1 = floor(high[p] - EDGE), q0 = floor(low[q] + EDGE), q1 = floor(high[q] - EDGE);
        int[] b = new int[3];
        for (int i = first; d > 0 ? i <= last : i >= last; i += d > 0 ? 1 : -1) for (int j = p0; j <= p1; j++) for (int k = q0; k <= q1; k++) {
            b[axis] = i;
            b[p] = j;
            b[q] = k;
            if (terrain.block(b[0], b[1], b[2]) != Terrain.SOLID) continue;
            return d > 0 ? Math.max(0, i - front) : Math.min(0, i + 1 - front);
        }
        return d;
    }

    /** What the player is in. */
    private void around() {
        boolean lava = false, soft = false, told = false;
        double tall = tall();
        for (int bx = floor(x - 0.3); bx <= floor(x + 0.3); bx++) for (int bz = floor(z - 0.3); bz <= floor(z + 0.3); bz++) for (int by = floor(y); by <= floor(y + tall); by++) {
            int kind = block(bx, by, bz);
            lava |= kind == Terrain.LAVA;
            told |= toldLava(bx, by, bz);
            soft |= kind == Terrain.SOFT;
        }
        // Vines are climbed, and that ends a glide.
        if (soft && terrain.block(floor(x), floor(y), floor(z)) == Terrain.SOFT) gliding = false;
        if (soft && t - touchedAt > 20) softTouches++;
        if (soft) touchedAt = t;
        // We move as in the lava we know of, and are hurt by what is there.
        inLava = told;
        if (!lava) return;
        if (t <= 40) lavaAtStart = true;
        if (t - lavaAt > 200) {
            lavaTouches++;
            if (!stillLava(tall)) ranTouches++;
        }
        lavaAt = t;
        lavaTicks++;
        fallen *= 0.5;
        fireTicks = 300;
        if (t >= proofUntil) hurt(lavaHurts, "lava");
    }

    /** How far the lava we know of stands above our feet. */
    private double lavaDepth() {
        double top = 0;
        for (int bx = floor(x - 0.299); bx <= floor(x + 0.299); bx++) for (int bz = floor(z - 0.299); bz <= floor(z + 0.299); bz++) for (int by = floor(y); by <= floor(y + tall()); by++)
            if (toldLava(bx, by, bz)) top = Math.max(top, by + (toldLava(bx, by + 1, bz) ? 1 : 8 / 9.0) - y);
        return top;
    }

    private boolean stillLava(double tall) {
        for (int bx = floor(x - 0.3); bx <= floor(x + 0.3); bx++) for (int bz = floor(z - 0.3); bz <= floor(z + 0.3); bz++) for (int by = floor(y); by <= floor(y + tall); by++)
            if (terrain.block(bx, by, bz) == Terrain.LAVA) return true;
        return false;
    }

    // ---- what hurts ----

    void hurt(double d, String by) {
        if (t < toughUntil) d *= 0.8;
        // For half a second only what hurts more than the last does, and only by that much.
        double full = d;
        if (t - hurtAt < 10) {
            if (d <= lastHurt) return;
            d -= lastHurt;
        } else hurtAt = t;
        lastHurt = full;
        damage += d;
        double taken = Math.min(extra, d);
        extra -= taken;
        health -= d - taken;
        least = Math.min(least, health);
        if (health > 0) return;
        if (totemInHand) {
            pops++;
            if (firstPop == 0) firstPop = t;
            totems--;
            totemInHand = false;
            health = 1;
            toughUntil = witherUntil = 0;
            regenUntil = t + 900;
            extra = 8;
            extraUntil = t + 100;
            proofUntil = t + 800;
            later(ping + late(), () -> popped = true);
            return;
        }
        dead = true;
        end = "died of " + by;
    }

    private void heal(double h) { health = Math.min(20, health + h); }

    private void life() {
        if (fireTicks > 0 && t != lavaAt && fireTicks-- % 20 == 0 && t >= proofUntil) hurt(1, "fire");
        if (t < witherUntil && (witherUntil - t) % 20 == 0) hurt(1, "the wither effect");
        if (t >= extraUntil) extra = 0;
        if (t < regenUntil && (regenUntil - t) % 25 == 0) heal(1);
        // As the game does it: a full stomach heals quickly for as long as it is sated, and then slowly.
        if (exhaustion > 4) {
            exhaustion -= 4;
            if (saturation > 0) saturation = Math.max(0, saturation - 1);
            else food = Math.max(0, food - 1);
        }
        boolean quick = saturation > 0 && food >= 20;
        if (health < 20 && food >= 18) {
            if (++healTimer >= (quick ? 10 : 80)) {
                double h = quick ? Math.min(saturation, 6) : 6;
                heal(h / 6);
                exhaustion += h;
                healTimer = 0;
            }
        } else healTimer = 0;
    }

    /** The key held on something to eat. It counts when it was held long enough without a break. */
    private void use(NetherFlight.Use what) {
        if (what != eats) {
            eats = what;
            eaten = 0;
            eatsFor = 32 + (faults.eatsLonger == 0 ? 0 : random.nextInt(faults.eatsLonger + 1));
        }
        if (what == NetherFlight.Use.NOTHING || ++eaten != eatsFor || random.nextDouble() < faults.eatFails) return;
        switch (what) {
            case FOOD -> {
                if (steaks == 0 || food >= 20) return;
                steaks--;
                ateFood++;
                sate(8, 12.8);
            }
            case GOLDEN_APPLE -> {
                if (apples == 0) return;
                apples--;
                ateApples++;
                sate(4, 9.6);
                regenUntil = Math.max(regenUntil, t + 100);
                extra = Math.max(extra, 4);
                extraUntil = t + 2400;
            }
            case ENCHANTED_APPLE -> {
                if (enchanted == 0) return;
                enchanted--;
                ateEnchanted++;
                sate(4, 9.6);
                regenUntil = Math.max(regenUntil, t + 400);
                extra = 16;
                extraUntil = t + 2400;
                proofUntil = toughUntil = t + 6000;
            }
            case FIRE_POTION -> {
                if (potions == 0) return;
                potions--;
                drank++;
                proofUntil = Math.max(proofUntil, t + 3600);
            }
        }
    }

    private void sate(int more, double sated) {
        food = Math.min(20, food + more);
        saturation = Math.min(food, saturation + sated);
    }

    /** Somewhere in sight a ghast shoots at where we are now. */
    private void ghast() {
        for (int i = 0; i < 20; i++) {
            double yaw = random.nextDouble() * Math.PI * 2, far = 15 + random.nextInt(35);
            Ball b = new Ball();
            b.x = x + Math.sin(yaw) * far;
            b.z = z + Math.cos(yaw) * far;
            b.y = y + random.nextInt(30) - 15;
            if (b.y < 5 || b.y > 120 || !free(b.x, b.y, b.z, x, y, z)) continue;
            double dx = x - b.x, dy = y - b.y, dz = z - b.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            b.ax = dx / d * 0.1;
            b.ay = dy / d * 0.1;
            b.az = dz / d * 0.1;
            b.vx = b.ax;
            b.vy = b.ay;
            b.vz = b.az;
            balls.add(b);
            shots++;
            return;
        }
    }

    private boolean room(double x, double y, double z) {
        for (int i = 0; i < 125; i++) if (block(floor(x) + i % 5 - 2, floor(y) + i / 5 % 5, floor(z) + i / 25 - 2) != Terrain.AIR) return false;
        return true;
    }

    /** Where the server knows us to be. */
    private double[] known() { return past.isEmpty() ? new double[]{x, y, z} : past.toArray(new double[0][])[Math.max(0, past.size() - 1 - oneWay())]; }

    private void hunters(boolean wither, int every) {
        int cx = Math.floorDiv(floor(x), every), cz = Math.floorDiv(floor(z), every), far = 100 / every + 1;
        if (t % 20 == 1) for (int i = cx - far; i <= cx + far; i++) for (int j = cz - far; j <= cz + far; j++) {
            long k = key(i, j) * 2 + (wither ? 1 : 0);
            if (hunters.containsKey(k)) continue;
            Hunter h = new Hunter();
            h.wither = wither;
            h.y = -1000;
            for (int n = 0; n < 60 && h.y < 0; n++) {
                double a = i * every + hunt.nextDouble(every), b = 33 + hunt.nextDouble(80), c = j * every + hunt.nextDouble(every);
                if (!room(a, b, c)) continue;
                h.x = h.toX = a;
                h.y = h.toY = b;
                h.z = h.toZ = c;
            }
            hunters.put(k, h);
        }
        double[] p = known();
        for (Hunter h : hunters.values()) if (h.wither == wither && h.y > 0) hunts(h, p[0] - h.x, p[1] - h.y, p[2] - h.z);
    }

    private void hunts(Hunter h, double dx, double dy, double dz) {
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.max(0.01, Math.hypot(dx, dz));
        if (d > 128) return;
        boolean sees = d < 64 && free(h.x, h.y + 2.5, h.z, h.x + dx, h.y + dy + 0.4, h.z + dz);
        if (h.wither) {
            // It forgets whoever is further away than this.
            boolean was = h.after;
            h.after = d < 40;
            if (h.after && !was) met++;
            h.vy *= 0.6 * 0.91;
            h.vx *= 0.91;
            h.vz *= 0.91;
            if (!h.after) return;
            if (dy > -5) h.vy = Math.max(0, h.vy) * 0.4 + 0.3;
            else h.vy -= 0.05;
            if (flat > 3) {
                h.vx = h.vx * 0.4 + dx / flat * 0.3;
                h.vz = h.vz * 0.4 + dz / flat * 0.3;
            }
            if (room(h.x + h.vx, h.y, h.z)) h.x += h.vx;
            if (room(h.x, h.y + h.vy, h.z)) h.y += h.vy;
            if (room(h.x, h.y, h.z + h.vz)) h.z += h.vz;
            for (int i = 0; i < 3; i++) if (--h.next[i] <= 0 && sees && d < (i == 0 ? 20 : 30)) {
                h.next[i] = i == 0 ? 40 : 40 + hunt.nextInt(20);
                shoot(h, dx, dy, dz, h.x, h.y + (i == 0 ? 3 : 2.2), h.z);
            }
            return;
        }
        if (Math.abs(h.x - h.toX) + Math.abs(h.y - h.toY) + Math.abs(h.z - h.toZ) < 2 || hunt.nextInt(200) == 0) {
            h.toX = h.x + hunt.nextDouble(-16, 16);
            h.toY = Math.clamp(h.y + hunt.nextDouble(-16, 16), 33, 118);
            h.toZ = h.z + hunt.nextDouble(-16, 16);
        }
        double tx = h.toX - h.x, ty = h.toY - h.y, tz = h.toZ - h.z, far = Math.max(0.1, Math.sqrt(tx * tx + ty * ty + tz * tz)) / 0.12;
        if (room(h.x + tx / far, h.y + ty / far, h.z + tz / far)) {
            h.x += tx / far;
            h.y += ty / far;
            h.z += tz / far;
        }
        if (d > 100) h.after = false;
        else if (!h.after && Math.abs(dy) <= 4 && hunt.nextInt(10) == 0) {
            h.after = true;
            met++;
        }
        if (h.after && sees) {
            if (++h.charge < 20) return;
            h.charge = -40;
            shoot(h, dx, dy, dz, h.x + dx / flat * 4, h.y + 2.5, h.z + dz / flat * 4);
        } else if (h.charge > 0) h.charge--;
    }

    private void shoot(Hunter h, double dx, double dy, double dz, double x, double y, double z) {
        Ball b = new Ball();
        double ax = h.x + dx - x, ay = h.y + dy + 0.3 - y, az = h.z + dz - z, d = Math.max(0.1, Math.sqrt(ax * ax + ay * ay + az * az));
        b.x = x;
        b.y = y;
        b.z = z;
        b.ax = b.vx = ax / d * 0.1;
        b.ay = b.vy = ay / d * 0.1;
        b.az = b.vz = az / d * 0.1;
        b.from = 1;
        b.skull = h.wither;
        balls.add(b);
        hunterShots++;
    }

    /** Skeletons as on hard: they shoot when they see us within 15 blocks, every other second. */
    private void archers() {
        int every = faults.archers, cx = Math.floorDiv(floor(x), every), cz = Math.floorDiv(floor(z), every), far = 48 / every + 1;
        if (t % 20 == 1) for (int i = cx - far; i <= cx + far; i++) for (int j = cz - far; j <= cz + far; j++) {
            if (archers.containsKey(key(i, j))) continue;
            // The nether has several floors, and on each there can be one.
            List<Archer> here = new ArrayList<>();
            for (int n = 0; n < 2; n++) {
                int a = i * every + hunt.nextInt(every), c = j * every + hunt.nextInt(every), b = 40 + hunt.nextInt(70);
                while (b > 33 && !(terrain.block(a, b - 1, c) == Terrain.SOLID && terrain.block(a, b, c) == Terrain.AIR && terrain.block(a, b + 1, c) == Terrain.AIR)) b--;
                if (b <= 33) continue;
                Archer h = new Archer();
                h.x = a + 0.5;
                h.y = b + 1.7;
                h.z = c + 0.5;
                here.add(h);
            }
            archers.put(key(i, j), here);
        }
        double[] p = known();
        for (int i = cx - 1 - 16 / every; i <= cx + 1 + 16 / every; i++) for (int j = cz - 1 - 16 / every; j <= cz + 1 + 16 / every; j++) for (Archer h : archers.getOrDefault(key(i, j), List.of())) {
            double dx = p[0] - h.x, dy = p[1] - h.y, dz = p[2] - h.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > 15 || !free(h.x, h.y, h.z, p[0], p[1] + 0.3, p[2])) {
                h.drawn = 0;
                continue;
            }
            if (++h.drawn < 40) continue;
            h.drawn = 0;
            dy += 0.2 + Math.hypot(dx, dz) * 0.2;
            d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            Arrow w = new Arrow();
            w.x = h.x;
            w.y = h.y;
            w.z = h.z;
            w.vx = (dx / d + off()) * 1.6;
            w.vy = (dy / d + off()) * 1.6;
            w.vz = (dz / d + off()) * 1.6;
            arrows.add(w);
            arrowsShot++;
        }
        arrows.removeIf(w -> {
            for (int i = 0; i < 4; i++) {
                w.x += w.vx / 4;
                w.y += w.vy / 4;
                w.z += w.vz / 4;
                if (block(floor(w.x), floor(w.y), floor(w.z)) == Terrain.SOLID) return true;
                if (Math.abs(w.x - x) > 0.6 || Math.abs(w.z - z) > 0.6 || w.y < y - 0.3 || w.y > y + 0.9) continue;
                arrowHits++;
                hitWhile.merge(flight.doing(), 1, Integer::sum);
                hurt(1.55, "an arrow");
                double flat = Math.max(0.1, Math.hypot(w.vx, w.vz));
                vx = vx / 2 + w.vx / flat * 0.24;
                vz = vz / 2 + w.vz / flat * 0.24;
                return true;
            }
            w.vx *= 0.99;
            w.vy = w.vy * 0.99 - 0.05;
            w.vz *= 0.99;
            return ++w.age > 100;
        });
    }

    /** As the server tells us of them: what is within 80 blocks. */
    private List<NetherFlight.Shooter> shooters() {
        if (archers.isEmpty() && hunters.isEmpty()) return List.of();
        List<NetherFlight.Shooter> all = new ArrayList<>();
        for (var here : archers.values()) for (Archer h : here) if (Math.abs(h.x - x) < 80 && Math.abs(h.z - z) < 80) all.add(new NetherFlight.Shooter(h.x, h.y, h.z, 15));
        for (Hunter h : hunters.values()) if (h.y > 0 && Math.abs(h.x - x) < 80 && Math.abs(h.z - z) < 80) all.add(new NetherFlight.Shooter(h.x, h.y + 2.5, h.z, h.wither ? 30 : 64));
        return all;
    }

    private double off() { return 0.0345 * (hunt.nextDouble() - hunt.nextDouble()); }

    private boolean free(double ax, double ay, double az, double bx, double by, double bz) {
        for (double i = 0; i <= 1; i += 0.01) if (block(floor(ax + (bx - ax) * i), floor(ay + (by - ay) * i), floor(az + (bz - az) * i)) != Terrain.AIR) return false;
        return true;
    }

    private void fireballs() {
        balls.removeIf(b -> {
            b.x += b.vx;
            b.y += b.vy;
            b.z += b.vz;
            b.vx = (b.vx + b.ax) * 0.95;
            b.vy = (b.vy + b.ay) * 0.95;
            b.vz = (b.vz + b.az) * 0.95;
            double dx = x - b.x, dy = y + 0.3 - b.y, dz = z - b.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            boolean direct = d < 1.3;
            if (!direct && block(floor(b.x), floor(b.y), floor(b.z)) == Terrain.AIR) return ++b.age > 200;
            if (d < 3) {
                ballHits++;
                if (b.from > 0) hunterHits++;
                if (b.from > 0) hitWhile.merge(flight.doing(), 1, Integer::sum);
                if (b.skull) skullHits++;
                hurt(direct ? b.skull ? 8 : 9 : 4, b.skull ? "a skull" : "a fireball");
                // Only a real hit does that, and a totem ends it.
                if (b.skull && direct && health > 1) witherUntil = t + 800;
                double push = (3 - d) / 3 / Math.max(0.3, d);
                vx += dx * push;
                vy += dy * push;
                vz += dz * push;
            }
            return true;
        });
    }
}
