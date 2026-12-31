package dev.chxis.zenithpilot.fly;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.zenith.Proxy;
import com.zenith.feature.player.World;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.NetherTrip;
import dev.chxis.zenithpilot.core.Tasks.Answer;
import dev.chxis.zenithpilot.ground.Arrival;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Chute;
import dev.chxis.zenithpilot.ground.Glide;
import dev.chxis.zenithpilot.ground.Frame;
import dev.chxis.zenithpilot.ground.Kind;
import dev.chxis.zenithpilot.ground.NetherSites;
import dev.chxis.zenithpilot.ground.Stuff;
import dev.chxis.zenithpilot.ground.Walk;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.trip.Coast;
import dev.chxis.zenithpilot.trip.Trip;
import dev.chxis.zenithpilot.trip.Trip.Do;
import dev.chxis.zenithpilot.trip.Trip.What;
import dev.chxis.zenithpilot.trip.Trip.Work;
import dev.chxis.zenithpilot.trip.Wings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.zenith.Globals.*;

/** Carries out a {@link Trip}: the ground work walks and builds, the wings fly in the nether, and the usual flight does the rest. */
final class TripWork {
    /** Looking around costs something, and little changes in a few ticks. */
    private static final int LOOK_EVERY = 5;
    /** How near the wings have to get to the goal, and how near two places are the same. */
    private static final double GOAL = 36, SAME = 10;
    /** Ticks in all, to get to a place, above it, and at the goal without any. */
    private static final int LONGEST_SEARCH = 4800, GETS_THERE = 600, ABOVE = 160, NOTHING = 300;
    /** How far from the goal it may land, and how far it may go around to get to a place. */
    private static final int NEAR = 72, ASTRAY = 100;
    /** This high it doesn't wait for a better one. */
    private static final int AT_ONCE = 80;
    /** Places it gives up on before low ones will do as well. */
    private static final int CHOOSY = 6;
    /** A jump or a step down is shorter. */
    private static final int JUMP = 30;
    /** Blocks. Nothing it does on the ground in the nether goes down as far. */
    private static final double FALLEN = 3.2;
    /** Nobody may come nearer in the air, also when that is off for the usual flight. */
    private static final int STRANGER = 64;
    /** Blocks around where it wants to come out, and ticks between two looks. */
    private static final int CHART = 1100, CHART_EVERY = 200;
    /** By then it has gone from where the monster was. */
    private static final int BACK_TICKS = 400;
    private static final int REACH_BACK = 5;
    /** Rockets that are worth trying it with. */
    private static final int OUT_OF_LAVA = 4;
    private static final int TAKE_OFF = 1200, STARTS = 3;
    /** For two portals. */
    private static final int FILLER = 8;
    private static final Gson GSON = new Gson();

    private final FlyModule fly;
    private final GroundWork ground;
    private final Config.Fly config;
    private final Path file;
    private final Disk disk;
    private final NetherSites sites = new NetherSites();
    private final Chute chute = new Chute();

    private volatile Trip trip;
    private final Wings wings;
    /** Land and sea around a place in the overworld, from the disk. */
    interface Coasts { Coast around(double x, double z, int blocks); }
    private volatile Coasts coasts = (x, z, blocks) -> Coast.NOTHING;
    private volatile Coast coast = Coast.NOTHING;
    private final AtomicBoolean charting = new AtomicBoolean();
    private int sinceChart = CHART_EVERY;
    private Do now;
    private Work flown = Work.BUSY;
    private Arrival.Verdict verdict;
    /** The place it is flying to while it looks for a way down, or null for the goal. */
    private Cell over;
    /** Ticks it has looked for one at the goal itself. */
    private int there, sinceOver, above;
    /** Places it didn't get down to. */
    private final List<Cell> tried = new ArrayList<>();
    private double landX = Double.NaN, landZ;
    private int looked, searching, up, down, starts;
    private boolean out;
    /** Whether it stands, or null right after another connection. */
    private Boolean stands;
    private boolean back;
    /** The wings get it out of lava, or they couldn't. */
    private boolean rises, sinks;
    /** Where it stood last. */
    private double floorY = Double.NaN;

    TripWork(FlyModule fly, GroundWork ground, Wings wings, Config.Fly config, Path file, Disk disk) {
        this.wings = wings;
        this.fly = fly;
        this.ground = ground;
        this.config = config;
        this.file = file;
        this.disk = disk;
        try {
            Trip.Saved saved = Files.exists(file) ? GSON.fromJson(Files.readString(file), Trip.Saved.class) : null;
            if (saved != null && saved.valid()) trip = new Trip(saved, this::save);
        } catch (IOException | JsonParseException e) {
            fly.error("The trip through the nether can't be read, so there is none", e);
        }
    }

    private void save() {
        Trip t = trip;
        String text = t == null ? "null" : GSON.toJson(t.saved());
        disk.replace(file, () -> text);
    }

    void coasts(Coasts from) { coasts = from; }

    /** The disk is slow, so that happens elsewhere. */
    private void chart() {
        trip.coast(coast);
        if (++sinceChart < CHART_EVERY || !charting.compareAndSet(false, true)) return;
        sinceChart = 0;
        var exit = trip.exit();
        EXECUTOR.execute(() -> {
            try {
                coast = coasts.around(exit.x(), exit.z(), CHART);
            } catch (RuntimeException e) {
                fly.error("The map can't tell where land is", e);
            } finally {
                charting.set(false);
            }
        });
    }

    /** What speaks against this mark without making it impossible, or null. */
    String warn(double x, double z) {
        return switch (coasts.around(x, z, 100).at(x, z)) {
            case LAND -> null;
            case SEA -> "The map shows sea there. It aims for land close by if the map knows any, and otherwise it will probably come out in a cave under the sea. A mark on land is better.";
            case UNKNOWN -> "The map doesn't know the land there. If it is sea, it will probably come out in a cave under it.";
        };
    }

    // ---- orders ----

    boolean busy() { return trip != null; }

    /** On the other side, where nothing else can fly. */
    boolean deep() {
        Trip t = trip;
        return t != null && (t.saved().leg == Trip.Leg.IN || t.saved().leg == Trip.Leg.FLY || t.saved().leg == Trip.Leg.LAST);
    }

    /** Counted again right before it goes into the nether, because the way there took some of it. @return what is missing, or null */
    String missing() {
        Trip t = trip;
        if (t == null || t.saved().leg != Trip.Leg.GOING) return null;
        return NetherTrip.missingAtPortal(BOT.getX(), BOT.getZ(), t.saved().x, t.saved().z, Bag.all(), fly.totemsNeeded());
    }

    boolean canPause() {
        Trip t = trip;
        return t == null || t.saved().leg == Trip.Leg.GOING;
    }

    /** Which part it is on, or null without a trip. */
    String part() {
        Trip t = trip;
        return t == null ? null : switch (t.saved().leg) {
            case GOING -> "to the first portal";
            case IN -> "arriving in the nether";
            case FLY -> "in the nether";
            case LAST -> "to the second portal";
            case OUT -> "coming out";
        };
    }

    /** @return why it can't go there, or null */
    String refuse(double x, double z) {
        if (busy()) return "It is on a trip already. End that with: pilot nether stop";
        if (!config.ground) return "It has to land and build for this, and work on the ground is turned off. Turn it on with: pilot ground on";
        if (Proxy.getInstance().hasActivePlayer()) return "Someone is playing on the account.";
        if (!fly.canAct()) return "The account isn't in the world.";
        if (!World.getCurrentDimension().name().contains("overworld")) return "A trip has to start in the overworld.";
        NetherTrip needs = NetherTrip.of(BOT.getX(), BOT.getZ(), x, z, fly.items(), fly.totemsNeeded());
        if (needs.blocks() < config.netherFrom) return String.format(java.util.Locale.ROOT, "That is %,.0f blocks away, and below %,d the portals take longer than the way.", needs.blocks(), config.netherFrom);
        if (!needs.enough()) return "Something is missing: " + needs.missing() + ".";
        if (!Bag.totem(Bag.item(Bag.OFFHAND))) return "It needs a totem in the other hand.";
        return null;
    }

    void begin(double x, double z) {
        var s = new Trip.Saved();
        s.x = x;
        s.z = z;
        s.shortest = config.netherFrom / 3.0;
        s.started = System.currentTimeMillis();
        FlyModule.onBot(() -> {
            coast = Coast.NOTHING;
            sinceChart = CHART_EVERY;
            forget();
            ground.cancel();
            wings.begin();
            trip = new Trip(s, this::save);
            save();
        });
    }

    Answer stop() {
        if (!busy()) return new Answer(false, "It isn't on a trip through the nether.");
        if (fly.offline()) {
            boolean stood = trip.saved().stopped != null && trip.saved().stands;
            if (deep() && !stood && fly.inTheQueue()) {
                // No tick comes to carry it out, and the next login would go on with the trip.
                FlyModule.onBot(() -> {
                    if (trip != null) trip.halt("it was told to stop in the queue");
                    fly.out("it was told to stop in the queue", 0);
                });
                return new Answer(true, "It is in the queue. In the nether it may be in the air, where it can't wait, so it logs out. When you start it, it goes on with the trip.");
            }
            if (deep() && !stood) return new Answer(false, "It logged out in the air in the nether, and it would fall without the trip. Start it, and it goes on.");
            boolean inside = deep();
            end();
            if (inside) ground.stand("The trip is ended", false);
            return new Answer(true, "The trip is ended. " + (inside ? "When you start it, it stands where it is in the nether." : "When you start it, it flies on through the overworld."));
        }
        boolean inside = deep(), stands = fly.canAct() && BOT.isOnGround();
        if (inside && !stands) {
            FlyModule.onBot(() -> { if (trip != null) trip.halt("it was told to stop in the air, where it can't wait"); });
            return new Answer(true, "It can't wait in the air in the nether, so it logs out. When you start it, it goes on with the trip.");
        }
        FlyModule.onBot(() -> {
            end();
            if (stands) ground.stand("The trip is ended", false);
        });
        return new Answer(true, "The trip is ended. " + (stands ? "It stays where it stands." : "It flies on through the overworld."));
    }

    /** It died, and wakes up somewhere else with nothing. */
    void died() {
        if (!busy()) return;
        end();
        fly.out("it died on the trip through the nether", 0);
    }

    /** Someone plays or gives another order. In the nether it is kept, or it would fall down there afterwards. */
    void cancel() { if (busy() && !deep()) end(); }

    private void end() {
        trip = null;
        forget();
        wings.stop();
        ground.cancel();
        save();
    }

    /** A monster made it leave, so it does something else when it comes back. */
    void fled() {
        Trip t = trip;
        if (t != null) t.fled();
    }

    /** It has come back to where a monster was. */
    boolean back() { return back && ground.sinceJoin() < BACK_TICKS; }

    /** @return whether it comes back by itself */
    boolean leaves() {
        Trip t = trip;
        return t != null && t.leaves(BOT.getX(), BOT.getZ());
    }

    /** Someone wants it to go on, and that is also so when it connects again after it stopped: nobody else does that. */
    void again() {
        Trip t = trip;
        if (t != null) t.again();
    }

    /** Another connection, or the other side of a portal. */
    void forget() {
        if (trip != null) trip.forget();
        now = null;
        verdict = null;
        looked = searching = down = starts = 0;
        flown = Work.BUSY;
        out = false;
        stands = null;
        floorY = Double.NaN;
        back = rises = sinks = false;
        sites.restart();
        chute.stop();
        wings.joined();
    }

    // ---- each tick ----

    /** @return whether this tick is taken care of. If not, the usual flight does. */
    boolean tick(boolean airborne) {
        if (out || fly.leaving()) return true; // the connection is about to close
        ground.count();
        boolean air = inTheAir(airborne), nether = World.getCurrentDimension().name().contains("nether");
        if (World.getCurrentDimension().name().contains("end")) {
            // Only a queue is like that, and the trip goes on after it.
            fly.doing("Waiting, because this isn't a world for the trip");
            return true;
        }
        // The seas of lava are wide, so far from a shore only rockets help. Then it is flying, whatever it did before.
        if (!BOT.isTouchingLava()) {
            if (rises) {
                stands = false;
                air = true;
            }
            rises = sinks = false;
        } else if (nether && !flies() && !sinks && (rises || ground.ready() && Walk.out(ground) == null && fly.good(Bag.worn()) && Bag.count(Bag::rocket) >= OUT_OF_LAVA)) {
            if (!rises) {
                ground.cancel();
                chute.stop();
                trip.forget();
                now = null;
                rises = true;
            }
            var goal = trip.goal();
            Work how = wings.tick(goal.x(), goal.z(), GOAL);
            sinks = how == Work.FAILED || how == Work.NEVER;
            if (!sinks) return true;
            rises = false;
        }
        // Before anything is decided, and also before it logs out. In the flight the wings do that.
        if (BOT.isTouchingLava() && !flies()) {
            if (!ground.busy()) ground.linger("Getting out of lava");
            fly.doing("Getting out of lava");
            return ground.tick(airborne);
        }
        boolean paused = fly.paused() && canPause() && !nether;
        ground.hold(paused);
        if (paused && air) {
            if (now != null) {
                boolean landing = ground.landing();
                ground.cancel();
                if (landing) fly.climbAway();
                trip.forget();
                now = null;
            }
            return false;
        }
        Work work = now == null ? Work.BUSY : switch (now.what()) {
            case PORTAL, STEP_OUT, BACK, DIG_UP -> ground.work();
            case FLY, LAND -> flown;
            default -> Work.BUSY;
        };
        chart();
        boolean fled = trip.saved().fled;
        back |= fled;
        String why = now != null && (now.what() == What.FLY || now.what() == What.LAND) ? now.what() == What.FLY ? wings.why() : "no good place was found" : ground.why();
        Do next = trip.tick(new Trip.Seen(nether, ground.ready(), air, BOT.getX(), BOT.getZ(), work, why, air ? null : look(nether), obsidian(),
            ground.at(Cell.at(BOT.getX(), BOT.getY() + 0.01, BOT.getZ())) == Kind.PORTAL,
            fled && Frame.burning(ground, Cell.at(BOT.getX(), BOT.getY() + 0.01, BOT.getZ()), REACH_BACK) != null));
        String news = trip.news();
        if (news != null) fly.say(news);
        boolean fresh = !next.equals(now);
        if (fresh) begin(next, now);
        now = next;
        fly.doing(next.text());
        return switch (next.what()) {
            case WAIT, PORTAL, STEP_OUT, BACK, DIG_UP -> ground.tick(airborne);
            case ONWARD -> {
                if (air) down = starts = 0;
                else if (++down > TAKE_OFF) {
                    down = 0;
                    if (++starts >= STARTS) trip.halt("it can't take off");
                    else fly.order();
                }
                yield false;
            }
            case FLY -> {
                // The flight looks after its health itself, and knows when it is worth staying for.
                if (!BOT.isTouchingLava() && (fly.totemLeave() || stranger())) yield true;
                flown = wings.tick(next.x(), next.z(), GOAL);
                yield true;
            }
            case LAND -> {
                if (!unsafe()) land(next);
                yield true;
            }
            case FINISH -> {
                end();
                fly.say(next.text() + ".");
                fly.takeOffAfterTrip();
                yield false;
            }
            case STOP -> {
                out = true;
                fly.out(next.text(), 0);
                yield true;
            }
        };
    }

    private boolean flies() { return now != null && now.what() == What.FLY && flown != Work.NEVER; }

    /** A jump isn't flying yet, and touching the ground in the glide isn't standing. */
    private boolean inTheAir(boolean airborne) {
        boolean floor = BOT.isOnGround() && FlyModule.standing();
        up = floor ? 0 : up + 1;
        if (floor || Double.isNaN(floorY)) floorY = BOT.getY();
        // Off the edge of a platform. There the elytra is all that helps, and it has to open before it is too late.
        if (stands != null && stands && !floor && World.getCurrentDimension().name().contains("nether") && !BOT.isTouchingLava() && floorY - BOT.getY() > FALLEN) stands = false;
        if (stands == null) stands = floor || !airborne;
        // At the end of a landing at once, or it would try to get back into the glide.
        else if (!airborne || floor && chute.site() != null) stands = true;
        else if (!floor && (Steady.gliding() || up > JUMP)) stands = false;
        return !stands;
    }

    private void begin(Do next, Do before) {
        flown = Work.BUSY;
        searching = there = 0;
        over = null;
        // It may be the same goal again after it was carried off.
        if (next.what() == What.LAND && (next.x() != landX || next.z() != landZ)) {
            tried.clear();
            landX = next.x();
            landZ = next.z();
        }
        chute.stop();
        sites.restart();
        // From flying to landing it stays in the same hands until there is a place.
        boolean flies = next.what() == What.FLY || next.what() == What.LAND;
        if (!flies && before != null && (before.what() == What.FLY || before.what() == What.LAND)) {
            wings.stop();
            fly.landed();
        }
        switch (next.what()) {
            case WAIT -> ground.linger(next.text());
            case PORTAL -> ground.build(trip.saved().leg == Trip.Leg.GOING ? 1 : 0);
            case STEP_OUT -> ground.stepOut(next.at());
            case BACK -> ground.back(next.at());
            case DIG_UP -> ground.digUp(next.at());
            case ONWARD -> {
                ground.cancel();
                fly.order();
            }
            default -> ground.cancel();
        }
    }

    /** What is left for frames, when some of it has to stand in for other blocks. */
    private static int obsidian() { return Bag.count(GroundWork.stuff(Stuff.OBSIDIAN)) - Math.max(0, FILLER - Bag.count(GroundWork::filler)); }

    private boolean stranger() { return fly.strangerOut(Math.max(STRANGER, config.strangerBlocks)); }

    /** In lava leaving is the last thing, and whoever has it there decides about that. */
    private boolean unsafe() { return !BOT.isTouchingLava() && (fly.hurt() || stranger()); }

    private Arrival.Verdict look(boolean nether) {
        if (verdict == null || ++looked >= LOOK_EVERY) {
            looked = 0;
            Cell feet = Cell.at(BOT.getX(), BOT.getY() + 0.01, BOT.getZ());
            verdict = Arrival.judge(ground, feet, !nether, back() ? List.of() : ground.seen(), c -> WorldBlocks.built(c.x(), c.y(), c.z()), fly::runway);
        }
        return verdict;
    }

    /** Nothing in between, a bit above the place. */
    private boolean clear(double x, double y, double z, Cell to) {
        double dx = to.x() + 0.5 - x, dy = to.y() + 6 - y, dz = to.z() + 0.5 - z;
        int steps = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz));
        for (int i = 1; i <= steps; i++) if (!ground.at(Cell.at(x + dx * i / steps, y + dy * i / steps, z + dz * i / steps)).free()) return false;
        return true;
    }

    private void land(Do to) {
        double x = BOT.getX(), y = BOT.getY(), z = BOT.getZ();
        sites.look(ground, x, z, trip.saved().failed >= CHOOSY);
        var v = BOT.getVelocity();
        Glide g = new Glide();
        g.x = x;
        g.y = y;
        g.z = z;
        g.vx = v.getX();
        g.vy = v.getY();
        g.vz = v.getZ();
        g.yaw = BOT.getYaw();
        g.pitch = BOT.getPitch();
        boolean was = chute.site() != null;
        var places = sites.found().stream().filter(c -> trip.fits(c.x(), c.z()) && Math.hypot(c.x() - to.x(), c.z() - to.z()) < NEAR).toList();
        // With the choice, not where a ghast can shoot at it while it builds, or where other monsters are. They move, so it waits a while for that.
        var calm = places.stream().filter(c -> !ground.company(c)).toList();
        if (!was && (!calm.isEmpty() || searching < LONGEST_SEARCH / 2)) places = calm;
        // It works out the way down without rockets.
        var look = was || Steady.gliding() && !wings.pushed() ? chute.tick(ground, g, places) : null;
        if (look != null) {
            if (!was) {
                wings.stop();
                fly.info("Landing in the nether at Y {} after {} ticks, with {} places found", chute.site().y(), searching, places.size());
            }
            fly.glide(look);
            fly.doing("Landing in the nether, " + Math.round(Math.max(0, y - chute.site().y())) + " blocks above the ground");
            return;
        }
        if (++searching > LONGEST_SEARCH) flown = Work.FAILED;
        // Circling keeps to a few blocks, and from there it may not get down anywhere. So it goes from one good place to the next.
        if (over == null) {
            var left = places.stream().filter(c -> (sites.rounds() > 0 || c.y() >= AT_ONCE) && tried.stream().noneMatch(t -> t.distance(c) < SAME)).toList();
            // What it can see it gets to. The others may be in another cave, with a long way around or none.
            over = left.stream().filter(c -> clear(x, y, z, c)).findFirst().orElse(sites.rounds() > 0 && !left.isEmpty() ? left.getFirst() : null);
            sinceOver = above = 0;
        }
        Work way = over == null ? wings.tick(to.x(), to.z(), GOAL) : wings.above(over.x() + 0.5, over.y(), over.z() + 0.5);
        if (over == null) {
            if (way == Work.DONE && ++there > NOTHING || way == Work.FAILED) flown = Work.FAILED;
        } else if (way == Work.DONE && ++above > ABOVE || ++sinceOver > GETS_THERE || way == Work.FAILED || Math.hypot(x - to.x(), z - to.z()) > ASTRAY) {
            tried.add(over);
            over = null;
        }
        if (way == Work.NEVER) {
            // Not the place's fault.
            out = true;
            fly.out(wings.why(), 0);
        }
    }
}
