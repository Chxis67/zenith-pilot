package dev.chxis.zenithpilot.fly;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.zenith.Proxy;
import com.zenith.feature.player.World;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.EnderChests;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.NetherTrip;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.Tasks.Answer;
import dev.chxis.zenithpilot.ground.Arrival;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Choice;
import dev.chxis.zenithpilot.ground.Chute;
import dev.chxis.zenithpilot.ground.Frame;
import dev.chxis.zenithpilot.ground.Glide;
import dev.chxis.zenithpilot.ground.Hollow;
import dev.chxis.zenithpilot.ground.Kind;
import dev.chxis.zenithpilot.ground.NetherSites;
import dev.chxis.zenithpilot.ground.Nook;
import dev.chxis.zenithpilot.ground.Perch;
import dev.chxis.zenithpilot.ground.SkyBase;
import dev.chxis.zenithpilot.ground.SkyDown;
import dev.chxis.zenithpilot.ground.SkySites;
import dev.chxis.zenithpilot.ground.Stuff;
import dev.chxis.zenithpilot.ground.Walk;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.trip.Coast;
import dev.chxis.zenithpilot.trip.Roads;
import dev.chxis.zenithpilot.trip.Trip;
import dev.chxis.zenithpilot.trip.Trip.Do;
import dev.chxis.zenithpilot.trip.Trip.What;
import dev.chxis.zenithpilot.trip.Trip.Work;
import dev.chxis.zenithpilot.trip.Wings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.zenith.Globals.*;

/** Carries out a {@link Trip}: the ground work walks and builds, the wings fly in the nether, and the usual flight does the rest. */
final class TripWork {
    /** Looking around costs something, and little changes in a few ticks. */
    private static final int LOOK_EVERY = 5;
    /** Taking off it leans to one side, so from deep down it needs to know that far. */
    private static final int AROUND = 48;
    /** With less of the way on the map than this it tells. */
    private static final double SEEN = 0.8;
    /** How near the wings have to get to the goal, and how near two places are the same. */
    private static final double GOAL = 36, SAME = 10;
    /** Ticks in all, to get to a place, above it, and at the goal without any. */
    private static final int LONGEST_SEARCH = 4800, CIRCLES = 600, GETS_THERE = 600, ABOVE = 360, NOTHING = 100;
    /** The same at the goal, where the next place is better than waiting for a way down to this one. */
    private static final int GETS_THERE_SOON = 300, ABOVE_SOON = 100;
    /** How far from the goal it may land, and how far it may go around to get to a place. */
    private static final int NEAR = 72, ASTRAY = 100;
    /** The same for a portal in the air: open space is rarer than ground. Everything has to stay below what the trip takes for carried off. */
    private static final int SKY_NEAR = 185, SKY_ASTRAY = 210;
    /** It turns off to the last open place it knows this many blocks before it, rather than flying past. */
    private static final int PASSING = 20;
    /** When something runs out: ticks to find a place, and blocks to move on when there is none. */
    private static final int LONGEST_SETTLE = 1150, MOVES = 80;
    /** Blocks above the ground below which it doesn't turn back any more, and ticks between two looks at the place. */
    private static final int TOO_LATE = 6, LOOK_AGAIN = 5;
    /** Above a place it does without rockets most of the time, because the way down can't be worked out while one pushes. */
    private static final int CALM_EVERY = 120, CALM_FROM = 30, CALM_ABOVE = 3;
    /** This high it doesn't wait for a better one. */
    private static final int AT_ONCE = 80;
    /** Places it gives up on before low ones will do as well. */
    private static final int CHOOSY = 6;
    /** From so many blocks before the goal on it looks for places there, so that it can fly straight to one. */
    private static final int AHEAD = 220;
    /** Ticks without open space high up, so that a lower one will do. At once when it has seen all the land there. */
    private static final int LOW_AIR = 100;
    /** Lower ground than this only when there is nothing else, also not a bit further from the goal. */
    private static final int HIGHER = 64;
    /** A jump or a step down is shorter. */
    private static final int JUMP = 30;
    /** Blocks. Nothing it does on the ground in the nether goes down as far. */
    private static final double FALLEN = 3.2;
    /** Nobody may come nearer in the air, also when that is off for the usual flight. */
    private static final int STRANGER = 64;
    /** Blocks around where it wants to come out, and ticks between two looks. */
    private static final int CHART = 1100, CHART_EVERY = 200;
    /** After it came out under the sea it looks for land further off. */
    private static final int WIDE_CHART = 2900;
    /** Ticks between two looks at all the land further out, which is a lot to read. */
    private static final int FAR_EVERY = 1200;
    /** From there it walks to a portal that burns. */
    private static final int BESIDE = 7;
    /** By then it has gone from where the monster was. */
    private static final int BACK_TICKS = 400;
    private static final int REACH_BACK = 5;
    /** Rockets that are worth trying it with. */
    private static final int OUT_OF_LAVA = 4;
    /** Ticks in lava after which the block beside it doesn't help. */
    private static final int STUCK = 40;
    private static final int TAKE_OFF = 1200, STARTS = 3;
    /** What it takes to go on after it landed because of that, a bit more than when it does land. */
    private static final int ROCKETS = 30, WEAR = 120, HUNGRY = 14;
    /** For two portals, on the ground and in the air, and all it takes along for three in the air. */
    private static final int FILLER = 8, SKY_FILLER = 2 * SkyBase.FILLER, SKY_BLOCKS = 3 * (Frame.PIECES + SkyBase.FILLER);
    private static final Gson GSON = new Gson();

    private final FlyModule fly;
    private final GroundWork ground;
    private final Config.Fly config;
    private final Path file;
    private final Disk disk;
    private final NetherSites sites = new NetherSites(new NetherSites.Facts() {
        @Override public boolean built(Cell c) { return WorldBlocks.built(c.x(), c.y(), c.z()); }
        @Override public boolean forest(Cell c) { return WorldBlocks.forest(c.x(), c.y(), c.z()); }
    });
    private final Chute chute = new Chute();

    private volatile Trip trip;
    private final Wings wings;
    /** Land and sea around a place in the overworld, from the disk. */
    interface Coasts {
        Coast around(double x, double z, int blocks);
        /** How much of a way through the nether was ever seen, 0 to 1. */
        default double seen(double x, double z, double toX, double toZ) { return 0; }
    }
    private volatile Coasts coasts = (x, z, blocks) -> Coast.NOTHING;
    private volatile Coast coast = Coast.NOTHING;
    private final AtomicBoolean charting = new AtomicBoolean();
    private int sinceChart = CHART_EVERY, charted;
    private Do now;
    private Work flown = Work.BUSY;
    private Arrival.Verdict verdict;
    /** The place it is flying to while it looks for a way down, or null for the goal. */
    private Cell over;
    /** Ticks it has looked for one at the goal itself. */
    private int there, sinceOver, above, moved, lookedAt;
    /** Places it didn't get down to. */
    private final List<Cell> tried = new ArrayList<>();
    private double landX = Double.NaN, landZ;
    /** Ticks over the goal without a way down, at all places since the last time it went far off. */
    private int circled;
    private int looked, searching, up, down, starts;
    private boolean out;
    /** Whether it stands, or null right after another connection. */
    private Boolean stands;
    private boolean back;
    /** The wings get it out of lava, or they couldn't. */
    private boolean rises, sinks, touched;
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
        int around = trip.looksFar() ? Trip.FAR : trip.saved().seas.isEmpty() ? CHART : WIDE_CHART;
        if (around > charted) sinceChart = FAR_EVERY;
        if (++sinceChart < (around == Trip.FAR ? FAR_EVERY : CHART_EVERY) || !charting.compareAndSet(false, true)) return;
        sinceChart = 0;
        charted = around;
        var exit = trip.exit();
        EXECUTOR.execute(() -> {
            try {
                coast = coasts.around(exit.x(), exit.z(), around);
            } catch (RuntimeException e) {
                fly.error("The map can't tell where land is", e);
            } finally {
                charting.set(false);
            }
        });
    }

    /** What speaks against this mark without making it impossible, or null. */
    String warn(double x, double z) {
        String road = roads().warn(BOT.getX(), BOT.getZ(), x, z), sea = switch (coasts.around(x, z, 100).at(x, z)) {
            case LAND -> null;
            case SEA -> "The map shows sea there. It aims for land close by if the map knows any, and otherwise it will probably come out in a cave under the sea. A mark on land is better.";
            case UNKNOWN -> "The map doesn't know the land there. If it is sea, it will probably come out in a cave under it.";
        };
        String fresh = coasts.seen(BOT.getX() / Trip.SCALE, BOT.getZ() / Trip.SCALE, x / Trip.SCALE, z / Trip.SCALE) >= SEEN ? null
            : "The map doesn't know the way there through the nether. That land has probably never been loaded, so it takes longer and more rockets. The numbers count with that.";
        int again = Trip.again(Bag.count(GroundWork.stuff(Stuff.OBSIDIAN)), Bag.count(GroundWork::filler));
        String spare = !config.skyPortal ? null : "If it comes out at a bad place, it only goes back in with blocks for one more portal, " + Trip.ANOTHER + " with at least 10 obsidian among them. "
            + (again == 0 ? "It doesn't have that, so it would log out there." : "What it has is enough for that " + (again == 1 ? "once." : again + " times."));
        String all = Stream.of(sea, road, fresh, spare).filter(Objects::nonNull).collect(Collectors.joining(" "));
        return all.isEmpty() ? null : all;
    }

    private Roads roads() { return new Roads(config.highwayBlocks, config.spawnBlocks); }

    // ---- orders ----

    boolean busy() { return trip != null; }
    boolean portalInTheAirNext() { return trip != null && trip.saved().leg == Trip.Leg.GOING && ground.sky().wanted(); }

    /** On the other side, where nothing else can fly. */
    boolean deep() {
        Trip t = trip;
        return t != null && (t.saved().leg == Trip.Leg.IN || t.saved().leg == Trip.Leg.FLY || t.saved().leg == Trip.Leg.LAST);
    }

    /** What the rest of the trip through the nether still needs. */
    int rockets() {
        Trip t = trip;
        return t == null || t.saved().leg != Trip.Leg.GOING ? 0 : NetherTrip.rockets(Math.hypot(t.saved().x - BOT.getX(), t.saved().z - BOT.getZ()));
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
        return t == null ? null : t.saved().ends != null ? "at its end" : switch (t.saved().leg) {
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
        NetherTrip needs = NetherTrip.of(BOT.getX(), BOT.getZ(), x, z, fly.items(), fly.totemsNeeded(), fly.minesEnderChests());
        if (needs.blocks() < config.netherFrom) return String.format(java.util.Locale.ROOT, "That is %,.0f blocks away, and below %,d the portals take longer than the way.", needs.blocks(), config.netherFrom);
        if (!needs.enough()) return "Something is missing: " + needs.missing() + "." + chests(needs);
        if (!Bag.totem(Bag.item(Bag.OFFHAND))) return "It needs a totem in the other hand.";
        int obsidian = Bag.count(GroundWork.stuff(Stuff.OBSIDIAN)), filler = Bag.count(GroundWork::filler), blocks = obsidian + filler;
        // After mining it has at least the goal, and that has to be enough too. Or it would land for nothing.
        if (tooFewBlocks(mines() != null ? Math.max(obsidian, EnderChests.GOAL) + filler : blocks)) return "Portals in the air take " + SKY_BLOCKS + " blocks with a third one to spare, 30 of them obsidian, and it has " + blocks + ".";
        return null;
    }

    private boolean tooFewBlocks(int blocks) { return config.skyPortal && blocks < SKY_BLOCKS; }

    /** About the ender chests, when obsidian is missing and it has some, or nothing. */
    private String chests(NetherTrip needs) {
        if (needs.needs().stream().noneMatch(n -> n.name().equals("Obsidian") && !n.enough())) return "";
        var has = EnderChests.of(fly.items());
        if (has.carried() <= EnderChests.KEPT) return "";
        if (fly.minesEnderChests()) return " It doesn't mine its " + has.carried() + " ender chests for that: " + has.wrong() + ".";
        return has.wrong() != null ? "" : " It carries " + has.carried() + " ender chests that it could mine for obsidian, but that is turned off (fly.enderChests in the config file).";
    }

    /** What it mines before this trip, or null when it has enough or doesn't do that. */
    private EnderChests mines() {
        if (!fly.minesEnderChests()) return null;
        var has = EnderChests.of(fly.items());
        int obsidian = Bag.count(GroundWork.stuff(Stuff.OBSIDIAN)), filler = Bag.count(GroundWork::filler);
        boolean few = obsidian < NetherTrip.OBSIDIAN || tooFewBlocks(obsidian + filler) && !tooFewBlocks(EnderChests.GOAL + filler);
        return few && obsidian < EnderChests.GOAL && has.needed() > 0 && has.usable() > 0 ? has : null;
    }

    Answer mineFirst(double x, double z, Tasks.There there) {
        var has = mines();
        return has == null ? null : ground.chests(x, z, there, has);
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
            charted = 0;
            forget();
            // It takes off from where it has mined, and the portal comes after that.
            var made = ground.made();
            if (made != null && BOT.isOnGround() && made.away(BOT.getX(), BOT.getZ()) < SAME) s.spoiledHere.add(made);
            ground.sky().begin();
            been.clear();
            ground.cancel();
            wings.begin();
            trip = new Trip(s, this::save);
            save();
        });
    }

    Answer stop() {
        if (!busy() && ground.mines()) return ground.stopMining();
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
        ground.callOff();
        save();
    }

    /** A monster made it leave, so it does something else when it comes back. */
    void fled() {
        Trip t = trip;
        if (t != null) t.fled();
    }

    /** It has come back to where a monster was. */
    boolean back() { return back && ground.sinceJoin() < BACK_TICKS; }

    /** The same for as long as it is still there, also before the first tick. */
    boolean cameFled() {
        Trip t = trip;
        return back || t != null && t.saved().fled;
    }

    /** @return whether it comes back by itself */
    boolean leaves(boolean mob) {
        Trip t = trip;
        return returns = t != null && t.leaves(BOT.getX(), BOT.getZ(), mob);
    }

    /** Whether it left the flight a moment ago, and joined again by itself. */
    boolean cameBack() { return trip != null && trip.saved().flightOuts > 0; }

    /** Whether it is on its way back to the first portal, and builds no other. */
    boolean goesHome() { return trip != null && trip.goesHome(); }

    /** The same for the flight in the nether. */
    boolean leavesFlight() {
        Trip t = trip;
        return returns = t != null && t.leavesFlight(BOT.getX(), BOT.getZ());
    }

    /** On the other side of the second portal, before it has taken off. */
    boolean comesOut() {
        Trip t = trip;
        return t != null && t.saved().leg == Trip.Leg.OUT;
    }

    /** Leaving because of monsters didn't help here. */
    boolean cornered() {
        Trip t = trip;
        return t != null && t.cornered(BOT.getX(), BOT.getZ());
    }

    /** It left for a while and comes back by itself. */
    private volatile boolean returns;

    /** After it stopped, or waits for more of something, only someone who wants it to go on connects it again. Otherwise nothing is forgotten, or it would leave for the same thing for ever. */
    void login() {
        Trip t = trip;
        if (t != null && (t.saved().stopped != null || t.saved().low != null)) again();
        else if (t != null && !returns) fly.forgetTotems();
        returns = false;
    }

    /** Someone wants it to go on. */
    void again() {
        Trip t = trip;
        if (t == null) return;
        fly.forgetTotems();
        t.again();
    }

    /** Another connection, or the other side of a portal. */
    void forget() {
        if (trip != null) trip.joined();
        now = null;
        verdict = null;
        looked = searching = down = starts = circled = 0;
        flown = Work.BUSY;
        out = false;
        // Or it would leave at once after someone started it again.
        last = null;
        from = to = null;
        leaves = stays = 0;
        farthest = 0;
        stands = null;
        noHollow();
        floorY = Double.NaN;
        back = rises = sinks = tunnelled = false;
        sites.restart();
        chute.stop();
        wings.joined();
        if (trip != null) wings.badPlaces(trip.saved().narrow);
    }

    // ---- each tick ----

    /** @return whether this tick is taken care of. If not, the usual flight does. */
    boolean tick(boolean airborne) {
        if (out || fly.leaving()) return true; // the connection is about to close
        ground.count();
        if (last != null) return leaves();
        // Up and down at the surface it leaves the water for a moment.
        boolean air = inTheAir(airborne) && !ground.swims(), nether = World.getCurrentDimension().name().contains("nether");
        if (World.getCurrentDimension().name().contains("end")) {
            // Only a queue is like that, and the trip goes on after it.
            fly.doing("Waiting, because this isn't a world for the trip");
            return true;
        }
        // The seas of lava are wide, so far from a shore only rockets help. Then it is flying, whatever it did before.
        // It doesn't wait for the lava to reach it when it is about to and there is nowhere to step to.
        boolean in = BOT.isTouchingLava(), lava = in || nether && !flies() && Walk.inTrouble(ground) && Walk.out(ground) == null;
        if (in && !touched) sinks = false;
        touched = in;
        if (!lava) {
            if (rises) {
                stands = false;
                air = true;
            }
            rises = sinks = false;
        } else if (nether && !flies() && !sinks && (rises || ground.ready() && (Walk.out(ground) == null || ground.soaked() > STUCK) && fly.good(Bag.worn()) && Bag.count(Bag::rocket) >= OUT_OF_LAVA)) {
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
                ground.callOff();
                trip.forget();
                now = null;
            }
            return false;
        }
        Work work = now == null ? Work.BUSY : switch (now.what()) {
            case PORTAL, STEP_OUT, BACK, OPEN, DIG_UP, SEA_UP, TUNNEL, RETURN -> ground.work();
            case FLY, LAND, SETTLE, PERCH, GATE -> flown;
            case ONWARD -> fly.refused() != null ? fly.lacking() ? Work.NEVER : Work.FAILED : starts >= STARTS ? Work.FAILED : Work.BUSY;
            default -> Work.BUSY;
        };
        // It doesn't look the same after that.
        if (now != null && (now.what() == What.OPEN && work == Work.DONE || (now.what() == What.BACK || now.what() == What.STEP_OUT || now.what() == What.OPEN) && work == Work.FAILED)) verdict = null;
        // There may be another way from where it got to.
        if (now != null && (now.what() == What.TUNNEL || now.what() == What.STEP_OUT) && work == Work.FAILED) lookAgain();
        chart();
        trip.roads(roads());
        trip.tight(wings::bad);
        if (nether && air) trip.flown(Cell.at(BOT.getX(), BOT.getY(), BOT.getZ()));
        if (config.skyPortal) trip.blocks(Bag.count(GroundWork.stuff(Stuff.OBSIDIAN)), Bag.count(GroundWork::filler));
        if (wings.badPlaces().size() != trip.saved().narrow.size()) {
            trip.saved().narrow = List.copyOf(wings.badPlaces());
            save();
        }
        trip.seas(config.seaUp);
        trip.enough(far -> NetherTrip.back(far, Bag.all()));
        if (nether && ground.ready()) trip.carries(Bag.count(GroundWork.stuff(Stuff.OBSIDIAN)) + Bag.count(GroundWork::filler) + 10_000 * ground.digs());
        if (nether) hollow(air);
        boolean fled = trip.saved().fled;
        back |= fled;
        String why = now != null && flies(now) ? now.what() == What.FLY ? wings.why() : "no good place was found" : now == null || now.what() != What.ONWARD ? ground.why() : fly.refused() != null ? fly.refused() : "it always landed again";
        if (now != null && flies(now) && (work == Work.FAILED || work == Work.NEVER)) fly.witness().happened(Moment.Kind.FAILED, (now.what() == What.FLY ? "The flight through the nether ended: " : "It didn't land in the nether: ") + why);
        Cell feet = Walk.at(ground, BOT.getX(), BOT.getY(), BOT.getZ());
        Do next = trip.tick(new Trip.Seen(nether, ground.ready(), air, BOT.getX(), BOT.getZ(), work, why, air ? null : look(nether), obsidian(),
            ground.at(feet) == Kind.PORTAL, nether ? low(air) : null, (fled || trip.circles()) && Frame.burning(ground, feet, REACH_BACK) != null));
        String news = trip.news();
        if (news != null) fly.say(news);
        boolean fresh = !next.equals(now);
        if (fresh) begin(next, now);
        now = next;
        fly.doing(next.text());
        return switch (next.what()) {
            case WAIT, PORTAL, STEP_OUT, BACK, OPEN, DIG_UP, SEA_UP, TUNNEL, RETURN -> ground.tick(airborne);
            case ONWARD -> {
                if (air) down = starts = 0;
                else if (++down > TAKE_OFF) {
                    down = 0;
                    if (++starts < STARTS) fly.order();
                }
                yield false;
            }
            case FLY -> {
                // The flight looks after its health itself, and knows when it is worth staying for.
                if (!BOT.isTouchingLava() && (fly.totemLeave() || stranger())) yield true;
                // Straight past a wither, too: a detour takes longer than it needs to be out of its reach.
                flown = wings.tick(next.x(), next.z(), GOAL);
                if (flown == Work.FAILED && wings.tight() && trip.tooTight(air)) {
                    flown = Work.BUSY;
                    lookAgain();
                }
                if (flown == Work.BUSY && trip.saved().by == null && ahead(next)) flown = Work.DONE;
                yield true;
            }
            case LAND, SETTLE -> {
                if (unsafe()) yield true;
                if ((chute.site() != null || ground.sky().coming()) && ground.dying()) {
                    wings.leave("Only " + (int) Math.ceil(CACHE.getPlayerCache().getThePlayer().getHealth()) + " health left on the way down, and no totem");
                    yield true;
                }
                if (next.at() != null) {
                    landAgain(next);
                    yield true;
                }
                land(next);
                yield true;
            }
            case PERCH -> {
                if (unsafe()) yield true;
                var look = ground.sky().perch(!wings.pushed());
                if (look != null) {
                    if (fresh) wings.stop();
                    wings.waits();
                    fly.glide(look);
                } else if (ground.sky().perched() == Perch.State.FAILED) {
                    fly.info("No block to stand on in the narrow place: {}", ground.sky().noPerch());
                    flown = Work.FAILED;
                } else wings.slowly(next.x(), next.z(), GOAL);
                yield true;
            }
            case GATE -> {
                if (unsafe()) yield true;
                if (gating++ % LOOK_EVERY == 0) before = Perch.above(ground, next.at());
                Cell to = before == null ? next.at() : before;
                double off = Math.hypot(to.middleX() - BOT.getX(), to.middleZ() - BOT.getZ());
                // First to where its own way came into the open. The gap before that is too narrow to find from far away.
                Cell by = trail < 0 || trail >= trip.saved().trail.size() ? null : trip.saved().trail.get(trail);
                if (by != null && gating <= GATE_LONGEST) {
                    Work way = by.distance(Cell.at(BOT.getX(), BOT.getY(), BOT.getZ())) < AT_TRAIL ? Work.DONE : wings.above(by.middleX(), by.y() - AT_HEIGHT, by.middleZ(), false);
                    if (way == Work.DONE || way == Work.FAILED) trail = -1;
                    if (way == Work.NEVER) {
                        out = true;
                        fly.out(wings.why(), 0);
                    }
                    yield true;
                }
                if (!atGate && before != null && off < Math.min(AT_GATE, FROM_LOW + BOT.getY() - next.at().y()) && BOT.getY() > next.at().y() + OVER_GATE) {
                    atGate = true;
                    ground.sky().newGate(next.at(), trip.saved().gate);
                }
                var look = atGate ? ground.sky().perch(!wings.pushed()) : null;
                if (look != null) {
                    wings.stop();
                    wings.waits();
                    fly.glide(look);
                } else if (atGate && gateState() == Perch.State.FAILED || gating > GATE_LONGEST || !atGate && before == null && off < AT_GATE && gating > NOT_THERE) {
                    fly.info("Not down to the portal it came in through: {}", atGate ? ground.sky().noPerch() : "it couldn't get near it");
                    if (!atGate) trip.noGate();
                    flown = Work.FAILED;
                } else {
                    wings.gaps(gap);
                    Work way = before == null ? wings.tick(to.middleX(), to.middleZ(), GOAL) : wings.above(to.middleX(), Math.max(next.at().y(), Math.min(to.y() - UNDER_ROOF, next.at().y() + OVER_GATE)) - WINGS_ADD, to.middleZ(), off < NO_ROCKET && BOT.getY() > next.at().y() + OVER_GATE);
                    wings.gaps(false);
                    if (way == Work.DONE) way = Work.BUSY;
                    if (way == Work.NEVER) {
                        out = true;
                        fly.out(wings.why(), 0);
                    } else if (way == Work.FAILED) {
                        fly.info("No way through the air to the portal it came in through");
                        flown = Work.FAILED;
                    }
                }
                yield true;
            }
            case FINISH -> {
                end();
                fly.say(next.text() + ".");
                fly.takeOffAfterTrip();
                yield false;
            }
            case STOP -> {
                if (nether && air && wither() != null) {
                    last = next.text();
                    yield leaves();
                }
                out = true;
                boolean circles = next.text().equals(Trip.CIRCLES);
                boolean again = nether && (circles || next.text().equals(Trip.NO_WAY_OUT)) && CACHE.getPlayerCache().getThePlayer().getHealth() >= WELL && fly.fewTotems() == null && (circles ? leaves(false) : leavesFlight());
                if (again) trip.later();
                fly.out(next.text(), again ? AGAIN_IN : 0);
                yield true;
            }
        };
    }

    /** Why it stays out, while it still gets away from a wither. Whoever logs in there later comes back right beside it. */
    private String last;
    private Trip.Spot from, to;
    private int leaves, stays;
    private double farthest;
    /** Blocks between them, and ticks for that. A wither is slower than the wings, and no longer in sight there. */
    private static final int WITHER_FAR = 110, LEAVES = 600;
    /** Ticks without getting further from it, and then it chooses again. */
    private static final int STAYS = 60;
    /** Blocks that the flight wants to know around the place it goes to, or it stands still before that. */
    private static final int KNOWN = 24;

    /** Where it gets furthest from there over land that the flight knows. At the end of that the flight would only wait, in sight of it. */
    private Trip.Spot awayFrom(Trip.Spot from, double x, double z) {
        double straight = from.away(x, z) < 1 ? 0 : Math.atan2(z - from.z(), x - from.x());
        Trip.Spot best = new Trip.Spot(x + 2 * WITHER_FAR * Math.cos(straight), z + 2 * WITHER_FAR * Math.sin(straight));
        double most = from.away(x, z) + 16;
        // To the side and a bit back it still passes it with most of the distance it has.
        for (int side = 0; side <= 120; side += 15) for (int s = -1; s <= 1; s += 2) {
            double way = straight + Math.toRadians(side * s), dx = Math.cos(way), dz = Math.sin(way);
            int far = 0;
            while (far < 2 * WITHER_FAR && wings.knows(x + dx * (far + 8), z + dz * (far + 8))) far += 8;
            var to = new Trip.Spot(x + dx * (far - KNOWN), z + dz * (far - KNOWN));
            if (far <= KNOWN || from.away(to.x(), to.z()) <= most + 1) continue;
            most = from.away(to.x(), to.z());
            best = to;
        }
        return best;
    }

    private static Trip.Spot wither() {
        return GroundWork.dangers().stream().filter(m -> m.what() == Choice.Mob.WITHER).map(m -> new Trip.Spot(m.x(), m.z()))
            .filter(p -> p.away(BOT.getX(), BOT.getZ()) < WITHER_FAR).min(Comparator.comparingDouble(p -> p.away(BOT.getX(), BOT.getZ()))).orElse(null);
    }

    private boolean leaves() {
        if (unsafe()) return true;
        Trip.Spot seen = wither();
        if (seen != null) from = seen;
        double x = BOT.getX(), z = BOT.getZ(), away = from.away(x, z);
        if (away > farthest + 2) {
            farthest = away;
            stays = 0;
        } else if (++stays > STAYS) {
            stays = 0;
            farthest = away;
            to = null;
        }
        if (to == null) to = awayFrom(from, x, z);
        fly.doing("Getting away from a wither before it logs out");
        Work way = away >= WITHER_FAR || ++leaves > LEAVES ? Work.DONE : wings.tick(to.x(), to.z(), GOAL);
        // It is there, and the land goes on.
        if (way == Work.DONE && away < WITHER_FAR && leaves <= LEAVES) {
            to = null;
            return true;
        }
        if (way == Work.BUSY) return true;
        out = true;
        fly.out(last, 0);
        return true;
    }

    private boolean flies() { return now != null && now.what() == What.FLY && flown != Work.NEVER; }

    /** A jump isn't flying yet, and touching the ground in the glide isn't standing. */
    private boolean inTheAir(boolean airborne) {
        boolean floor = BOT.isOnGround() && FlyModule.standing();
        up = floor ? 0 : up + 1;
        if (floor || Double.isNaN(floorY)) floorY = BOT.getY();
        // Off the edge of a platform. There the elytra is all that helps, and it has to open before it is too late.
        boolean falls = ground.falls() || World.getCurrentDimension().name().contains("nether") && floorY - BOT.getY() > FALLEN;
        if (stands != null && stands && !floor && !BOT.isTouchingLava() && falls) stands = false;
        if (stands == null) stands = floor || !airborne;
        // At the end of a landing at once, or it would try to get back into the glide.
        else if (!airborne || floor && (chute.site() != null || ground.sky().coming())) stands = true;
        else if (!floor && (Steady.gliding() || up > JUMP)) stands = false;
        return !stands;
    }

    private void begin(Do next, Do before) {
        flown = Work.BUSY;
        searching = there = moved = 0;
        over = null;
        // It may be the same goal again after it was carried off.
        boolean lands = next.what() == What.LAND || next.what() == What.SETTLE;
        if (lands) search(next);
        chute.stop();
        // What it has found on the way there still counts.
        if (!lands) sites.restart();
        // From flying to landing it stays in the same hands until there is a place.
        if (!flies(next) && before != null && flies(before)) {
            wings.stop();
            fly.landed();
        }
        // Not down to the same block again.
        if (next.what() == What.FLY && BOT.isOnGround()) ground.sky().again();
        switch (next.what()) {
            case WAIT -> ground.linger(next.text());
            case PORTAL -> ground.build(trip.saved().leg == Trip.Leg.GOING ? 1 : 0);
            case STEP_OUT -> ground.stepOut(next.at());
            case BACK -> ground.back(next.at());
            case OPEN -> ground.open();
            case DIG_UP -> ground.digUp(next.at());
            case SEA_UP -> ground.seaUp(next.at());
            case TUNNEL -> {
                tunnelled = true;
                ground.tunnel(hollow.way());
            }
            case RETURN -> ground.comeBack(next.at());
            case GATE -> {
                ground.cancel();
                atGate = false;
                before = null;
                gating = 0;
                var way = trip.saved().trail;
                trail = 0;
                while (trail < way.size() && !wings.roomy(way.get(trail))) trail++;
                gap = trail > 0 && trail < way.size();
                if (trail == way.size()) trail = -1;
                fly.info("Back to the first portal, {}", trail < 0 ? "straight" : "by the place where it came into the open: " + trail + " of " + way.size());
            }
            case PERCH -> {
                ground.cancel();
                ground.sky().newPerch();
            }
            case ONWARD -> {
                ground.cancel();
                down = starts = 0;
                fly.order();
            }
            default -> ground.cancel();
        }
    }

    /** Whether it ends the flight on purpose. Only for the recordings. */
    boolean comesDown() {
        Do d = now;
        return d != null && (flies(d) ? d.what() != What.FLY : d.what() != What.ONWARD && d.what() != What.PORTAL && d.what() != What.WAIT && d.what() != What.FINISH);
    }
    private static boolean flies(Do d) { return d.what() == What.FLY || d.what() == What.LAND || d.what() == What.SETTLE || d.what() == What.PERCH || d.what() == What.GATE; }
    private Perch.State gateState() { return atGate ? ground.sky().perched() : Perch.State.FLYING; }
    /** Whether it is on its way down there, and how long it has tried. */
    private boolean atGate;
    private int gating;
    private Cell before;
    /** The place on its own way back that it flies to, or -1. */
    private int trail = -1;
    /** Whether there is a gap between that and the portal. */
    private boolean gap;
    /** From the middle of the heights the wings may use there. */
    private static final int AT_HEIGHT = 14, AT_TRAIL = 10;
    /** So much higher than what it is told the wings fly at least. */
    private static final int WINGS_ADD = 4;
    private static final int AT_GATE = 24, FROM_LOW = 12, OVER_GATE = 4, UNDER_ROOF = 8, GATE_LONGEST = 700, NOT_THERE = 200;

    /** What has nearly run out, or null. When it was landed for that, everything has to be there again. */
    private String low(boolean air) {
        boolean again = trip.saved().low != null;
        // On its way down to a portal it doesn't go up again for this. That is the way out.
        if (!again && now != null && now.what() == What.LAND && (chute.site() != null || ground.sky().coming())) return null;
        String few = fly.fewTotems();
        if (few != null && !again) {
            // What took it is still there when it comes back.
            if (!air) trip.fled();
            return few;
        }
        if (!again && !air) return null;
        int totems = Bag.count(Bag::totem), limit = fly.totemLimit();
        if (again && limit != Integer.MAX_VALUE && totems < limit) return "only " + totems + (totems == 1 ? " totem" : " totems") + " left";
        var has = Eat.carried();
        if (has.food() + has.apples() == 0 && (again || CACHE.getPlayerCache().getThePlayer().getFood() <= HUNGRY)) return "nothing to eat left";
        String flight = wings.low();
        if (flight != null) return flight.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + flight.substring(1);
        if (!again) return null;
        int rockets = Bag.count(Bag::rocket);
        if (rockets < ROCKETS) return "only " + rockets + " rockets left";
        int wear = fly.good(Bag.worn()) ? Bag.left(Bag.worn()) : 0;
        for (int i = 9; i <= Bag.OFFHAND; i++) if (fly.good(Bag.item(i))) wear += Bag.left(Bag.item(i));
        return wear < WEAR ? "no good elytra left" : null;
    }

    /** For an answer right away: what is still missing after it landed because of that, or null. */
    String stillLow() {
        Trip t = trip;
        return t == null || t.saved().low == null || fly.offline() || BOT.isTouchingLava() || !BOT.isOnGround() || !deep() ? null : low(false);
    }

    /** Whether the trip decides about leaving when only something has run out. */
    boolean landsFirst() {
        Trip t = trip;
        return t != null && deep() && t.saved().stopped == null;
    }

    /** What is left for frames, when some of it has to stand in for other blocks. */
    private int obsidian() { return Bag.count(GroundWork.stuff(Stuff.OBSIDIAN)) - Math.max(0, (config.skyPortal ? SKY_FILLER : FILLER) - Bag.count(GroundWork::filler)); }

    private boolean stranger() { return fly.strangerOut(Math.max(STRANGER, config.strangerBlocks)); }

    /** In lava leaving is the last thing, and whoever has it there decides about that. */
    private boolean unsafe() { return !BOT.isTouchingLava() && (fly.totemLeave() || stranger()); }

    private Arrival.Verdict look(boolean nether) {
        if (ground.shut()) return null; // it digs itself out first
        if (verdict == null || ++looked >= LOOK_EVERY) {
            looked = 0;
            Cell feet = Walk.at(ground, BOT.getX(), BOT.getY(), BOT.getZ());
            // On the edge of the block that got it out of the lava, too.
            if (ground.at(feet) != Kind.PORTAL) feet = Walk.feet(ground);
            // In a cave the rest of the rock arrives later than the block it stands on, and until then there seems to be nothing above.
            verdict = !nether && !loaded(feet) ? new Arrival.Verdict(Arrival.How.UNKNOWN, null, "the world isn't loaded") : Arrival.judge(ground, feet, !nether, back() && !arrives() ? List.of() : ground.seen(), c -> WorldBlocks.built(c.x(), c.y(), c.z()), fly::runway);
            if (arrives() && verdict.how() == Arrival.How.GOOD && hollow != null && (hollow.narrow() || ground.low()) && ground.sharesCave(feet)) {
                // It would fly round among them. A tunnel leads away from there, and otherwise only the portal does.
                if (hollow.way() != null && !tunnelled) trip.trapped();
                else verdict = new Arrival.Verdict(Arrival.How.COMPANY, Arrival.aside(ground, feet), "monsters are in the cave that it would fly through");
            }
        }
        return verdict;
    }

    /** It has closed itself in, and the gaps at its feet don't lead anywhere. So it digs or goes back. */
    void closedIn() {
        if (trip == null) return;
        trip.saved().digging = true; // so it looks from where it is, and not as beside the portal
        trip.trapped();
    }

    /** It goes back into the portal it came through, and that takes it along. There it doesn't come back to the same place. */
    void turnsBack() { if (trip != null) trip.saved().back = true; }

    /** On its way out of where it came out, through the rock or behind that. Also right after a login, when it couldn't take off, and while it looks round beside the portal. */
    boolean digs() {
        Trip t = trip;
        return t != null && (t.saved().leg == Trip.Leg.IN && t.saved().digging || (t.saved().leg == Trip.Leg.IN || t.saved().leg == Trip.Leg.FLY) && t.saved().beside != null);
    }

    boolean arrives() {
        Trip t = trip;
        // In the first tick it doesn't know yet that it is through.
        return t != null && (t.saved().leg == Trip.Leg.IN || t.saved().leg == Trip.Leg.GOING && World.getCurrentDimension().name().contains("nether"));
    }
    /** It has tried that already since it came out here. */
    private boolean tunnelled;

    // ---- narrow places ----

    private static final WorldBlocks LAND = new WorldBlocks();
    private Hollow.View hollow;
    private CompletableFuture<Hollow.View> looking;
    private Hollow.Watch watch;
    private String did;
    private long cameOut;
    /** Ticks that it waits for the land around, which can take 10 s and more, and between two looks. What is missing then counts as rock. */
    private int hollowFor;
    private static final int WAIT_FOR_LAND = 400, LOOK_NEW = 20;
    private final Hollow.Facts facts = new Hollow.Facts() {
        @Override public double seen(Cell from, Cell to) { return ground.closed() ? ground.walled(from, to) ? Double.POSITIVE_INFINITY : Nook.open(LAND, from, to) ? 20 : 0 : 0; }
        @Override public boolean built(Cell c) { return WorldBlocks.built(c.x(), c.y(), c.z()); }
        @Override public boolean slow(Cell c) { return WorldBlocks.slow(c.x(), c.y(), c.z()); }
    };

    /** Measures the place it came out at, once, and then how it gets away from there. */
    private void hollow(boolean air) {
        boolean in = trip.saved().leg == Trip.Leg.IN;
        if (!air) {
            Cell feet = Walk.at(ground, BOT.getX(), BOT.getY(), BOT.getZ());
            if (looking != null && looking.isDone()) {
                hollow = looking.join();
                looking = null;
                verdict = null;
                if (hollow != null) {
                    if (watch == null) {
                        watch = new Hollow.Watch(feet);
                        cameOut = System.currentTimeMillis();
                    }
                    did = hollow.next(trip.saved().trapped).name();
                    fly.info("Came out at Y {}: {}. So {}", feet.y(), hollow, did);
                }
            }
            if (in && hollow == null && looking == null && ground.ready() && !ground.closes() && hollowFor++ % LOOK_NEW == 0) {
                int digs = ground.digs();
                boolean late = hollowFor > WAIT_FOR_LAND, stuck = trip.saved().trapped || trip.saved().digging;
                // That takes longer than a tick.
                looking = CompletableFuture.supplyAsync(() -> Hollow.look(LAND, facts, feet, digs, late, stuck), EXECUTOR).exceptionally(e -> {
                    fly.error("It can't measure the place it came out at", e);
                    return null;
                });
            }
            trip.hollow(hollow);
            return;
        }
        if (watch == null) return;
        if (watch.away(BOT.getX(), BOT.getY(), BOT.getZ())) {
            fly.info("Got away from there after {} s, last with {}", (System.currentTimeMillis() - cameOut) / 1000, did);
            trip.saved().back = false; // it went out on another side after all
            if (trip.saved().tight || trip.saved().trapped) trip.away();
            noHollow();
            return;
        }
        if (!trip.saved().tight || trip.saved().trapped) return;
        watch.tick();
        if (!watch.stuck()) return;
        fly.info("It lands again, because {}", watch.why());
        lookAgain();
        trip.trapped();
    }

    /** It may stand somewhere else now. */
    private void lookAgain() {
        hollow = null;
        looking = null;
        hollowFor = 0;
    }

    private void noHollow() {
        lookAgain();
        watch = null;
    }

    /** It flew into something. */
    void wall() { if (watch != null) watch.hit(); }

    private List<Cell> floors = List.of();
    private static final int LONGEST_AGAIN = 600;

    /** Down to where it can walk back from to the portal it came out of. */
    private void landAgain(Do to) {
        if (searching % LOOK_NEW == 0) floors = Hollow.floors(ground, to.at());
        var v = BOT.getVelocity();
        Glide g = new Glide();
        g.x = BOT.getX();
        g.y = BOT.getY();
        g.z = BOT.getZ();
        g.vx = v.getX();
        g.vy = v.getY();
        g.vz = v.getZ();
        g.yaw = BOT.getYaw();
        g.pitch = BOT.getPitch();
        boolean was = chute.site() != null;
        var look = was || Steady.gliding() && !wings.pushed() ? chute.tick(ground, g, floors) : null;
        if (++searching > LONGEST_AGAIN) flown = Work.FAILED;
        if (look != null) {
            if (!was) wings.stop();
            fly.glide(look);
            return;
        }
        if (wings.above(to.at().x() + 0.5, to.at().y(), to.at().z() + 0.5, true) == Work.NEVER) flown = Work.FAILED;
    }

    private static boolean loaded(Cell c) {
        for (int dx = -AROUND; dx <= AROUND; dx += 16) for (int dz = -AROUND; dz <= AROUND; dz += 16)
            if (!World.isChunkLoadedBlockPos(c.x() + dx, c.z() + dz)) return false;
        return true;
    }

    /** Nothing in between, a bit above the place. */
    private boolean clear(double x, double y, double z, Cell to) {
        double dx = to.x() + 0.5 - x, dy = to.y() + 6 - y, dz = to.z() + 0.5 - z;
        int steps = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz));
        for (int i = 1; i <= steps; i++) if (!ground.at(Cell.at(x + dx * i / steps, y + dy * i / steps, z + dz * i / steps)).free()) return false;
        return true;
    }

    /** Whether it looked for open space in the last tick. */
    private boolean wasHigh;
    private boolean suits(Cell c, Do to) { return suits(c, to, NEAR); }
    private boolean suits(Cell c, Do to, int near) { return trip.fits(c.x(), c.z()) && Math.hypot(c.x() - to.x(), c.z() - to.z()) < near; }


    /** Begins to look for places, unless it does so already. */
    private void search(Do to) {
        if (to.x() == landX && to.z() == landZ) return;
        tried.clear();
        ground.sky().again();
        sites.restart();
        landX = to.x();
        landZ = to.z();
    }

    /** On the way to the goal: looks for a place there. @return whether it is near enough to fly to one now */
    private boolean ahead(Do to) {
        double left = Math.hypot(BOT.getX() - to.x(), BOT.getZ() - to.z());
        if (left < PASSES && Steady.gliding() && !trip.goesHome()) passes(to);
        if (left > AHEAD || trip.goesHome() || trip.saved().tight || !Steady.gliding()) return false;
        search(to);
        SkyWork sky = ground.sky();
        if (sky.wanted()) sky.ahead(to.x(), to.z());
        sites.look(ground, to.x(), to.z(), true, true);
        if (left > (sky.wanted() ? SKY_NEAR + PASSING : NEAR)) return false;
        var mobs = GroundWork.dangers();
        // Never past the last one that it knows: the land at the goal may be low and narrow, and in there it finds nothing.
        double last = !sky.wanted() ? -1 : sky.found().stream().filter(c -> hangs(c, to, SKY_NEAR, mobs)).mapToDouble(c -> Math.hypot(c.x() - to.x(), c.z() - to.z())).min().orElse(-1);
        if (last >= 0 && left <= Math.max(NEAR, last + PASSING)) return true;
        return (!sky.wanted() || sky.complete()) && left < NEAR && stands(to, mobs);
    }

    /** Open space on the last stretch, for when there is none at the goal. */
    private void passes(Do to) {
        if (!config.skyPortal) return;
        passed.look(ground, BOT.getX(), BOT.getZ());
        for (Cell c : passed.found()) if (c.y() >= SkySites.GOOD && behind.stream().noneMatch(b -> b.distance(c) < BEEN)) behind.add(c);
        behind.removeIf(c -> Math.hypot(c.x() - to.x(), c.z() - to.z()) > PASSES);
    }
    private final SkySites passed = SkySites.onTheWay(c -> WorldBlocks.built(c.x(), c.y(), c.z()));
    private final List<Cell> behind = new ArrayList<>();
    /** Blocks before the goal from which it remembers that, and how far back it goes. A bit far off is better than on the ground among monsters. */
    private static final int PASSES = 500, BACK = 250;

    /** Not further from the mark than it may be, or than it is going anyway. */
    private boolean inReach(Cell c, Do to) { return trip.saved().failed >= FAR_AFTER || offMark(c) < Math.max(SKY_NEAR, Math.hypot(to.x() - trip.saved().x / Trip.SCALE, to.z() - trip.saved().z / Trip.SCALE)); }
    private double offMark(Cell c) { return Math.hypot(c.x() - trip.saved().x / Trip.SCALE, c.z() - trip.saved().z / Trip.SCALE); }

    private boolean hangs(Cell c, Do to, int near, List<Choice.Near> mobs) {
        return c.y() >= SkySites.GOOD && inReach(c, to) && suits(c, to, near) && !tried.contains(c) && Choice.may(c, mobs, ground::sees, false) && !wings.lavaComes(c.x(), c.y(), c.z());
    }

    /** How far from the goal it takes one now. */
    private int nearest(SkyWork sky, Do to, List<Choice.Near> mobs) {
        double off = sky.found().stream().filter(c -> hangs(c, to, SKY_NEAR, mobs)).mapToDouble(c -> Math.hypot(c.x() - to.x(), c.z() - to.z())).min().orElse(SKY_NEAR);
        return (int) Math.min(SKY_NEAR, off + ROUND_IT);
    }
    /** Goals that have to fail before it goes back to what it passed or takes the ground, and before it goes further away than that. */
    private static final int ASIDE = 2, FAR_AFTER = 4;
    /** Blocks around the open place that is nearest to the goal in which it takes any. */
    private static final int ROUND_IT = 36;

    /** Whether it may look on for a place to land. What it has is counted in each tick, and after a totem went off it never does. */
    private boolean plenty() {
        int wear = fly.good(Bag.worn()) ? Bag.left(Bag.worn()) : 0, totems = Bag.count(Bag::totem);
        for (int i = 9; i <= Bag.OFFHAND; i++) if (fly.good(Bag.item(i))) wear += Bag.left(Bag.item(i));
        if (searching <= 1) {
            totemsThen = totems;
            popped = false;
        }
        popped |= fly.popped() || totems < totemsThen;
        return Trip.looksOn(!popped && fly.fewTotems() == null, CACHE.getPlayerCache().getThePlayer().getHealth(), config.logOutHealth, Bag.count(Bag::rocket), wear);
    }
    /** On a block of its own in the air, too high for what is on the floor there. */
    boolean perched() {
        Trip t = trip;
        return t != null && t.saved().perched;
    }

    /** Minutes until it tries again from where it left in the air, as often as the other log-outs of the flight. */
    private static final int AGAIN_IN = 5, WELL = 14;
    private boolean popped;
    private int totemsThen;

    /** Whether it knows a good place on the ground. */
    private boolean stands(Do to, List<Choice.Near> mobs) {
        return sites.found().stream().anyMatch(c -> c.y() >= HIGHER && suits(c, to) && !tried.contains(c) && Choice.may(c, mobs, ground::sees, false) && !wings.lavaComes(c.x(), c.y(), c.z()));
    }

    /** With nothing near the goal: to open space that it has seen a bit further away. */
    private boolean further(SkyWork sky, List<Choice.Near> mobs, int most) {
        if (!config.skyPortal || sky.refuses()) return false;
        double x = BOT.getX(), z = BOT.getZ();
        var best = java.util.stream.Stream.concat(sky.found().stream(), behind.stream()).filter(c -> c.y() >= SkySites.GOOD && trip.fits(c.x(), c.z()) && offMark(c) < most && been.stream().noneMatch(b -> b.distance(c) < BEEN) && Choice.may(c, mobs, ground::sees, false) && !wings.lavaComes(c.x(), c.y(), c.z()))
            .min(Comparator.comparingDouble(c -> Math.hypot(c.x() - x, c.z() - z))).orElse(null);
        if (best == null) return false;
        been.add(best);
        fly.info("Nothing near the goal, so it goes to open space {} blocks away from it", Math.round(Math.hypot(best.x() - landX, best.z() - landZ)));
        trip.instead(best.middleX(), best.middleZ());
        return true;
    }
    /** Whether it has to get out of sight of something. */
    private static boolean shoots(List<Choice.Near> mobs) {
        return mobs.stream().anyMatch(m -> m.what() != Choice.Mob.OTHER && m.what() != Choice.Mob.ANGRY && Math.hypot(Math.hypot(m.x() - BOT.getX(), m.z() - BOT.getZ()), m.y() - BOT.getY()) < SHOOTS);
    }
    /** Blocks. A ghast further away than this doesn't shoot. */
    private static final int SHOOTS = 80;
    /** Two seconds of flight. While a rocket pushes it can't stop. */
    private static final int NO_ROCKET = 50;
    /** Where it has been like that. */
    private final List<Cell> been = new ArrayList<>();
    private static final int BEEN = 48;

    private void land(Do to) {
        double x = BOT.getX(), y = BOT.getY(), z = BOT.getZ();
        boolean settles = to.what() == What.SETTLE, late = searching >= (settles ? Choice.SHORT : Choice.LONG);
        var mobs = GroundWork.dangers();
        SkyWork sky = ground.sky();
        // On its way to a place that it has found. That may take a while, and is no circling.
        boolean going = !settles && over != null && above == 0;
        // The portal it came in through is on the ground, and may still burn.
        boolean home = trip.goesHome(), air = !settles && !home && sky.wanted();
        // Rather a place further from the goal than none.
        int near = air && sky.wanted() ? nearest(sky, to, mobs) : NEAR;
        // And one further aside rather than a low one.
        int lowest = circled < LOW_AIR && (!sky.complete() || sky.found().stream().anyMatch(c -> hangs(c, to, near, mobs))) ? SkySites.GOOD : 0;
        if (air) {
            boolean came = sky.coming();
            var look = sky.nether(!wings.pushed(), going, to.x(), to.z(), stands(to, mobs), c -> c.y() >= lowest && inReach(c, to) && suits(c, to, near) && Choice.may(c, mobs, ground::sees, false) && !wings.lavaComes(c.x(), c.y(), c.z()));
            if (look != null) {
                if (!came) {
                    wings.stop();
                    if (sky.coming()) fly.info("Down to a portal in the air after circling for {} s", circled / 20);
                }
                wings.waits();
                fly.glide(look);
                fly.doing("Stopping in the air for the second portal, at Y " + Math.round(y));
                return;
            }
        }
        boolean high = air && sky.wanted();
        // What it was flying to hangs in the air. The ground near the goal comes before open space somewhere else.
        if (wasHigh && !high) {
            var fit = sky.found().stream().filter(c -> c.y() >= SkySites.GOOD).toList();
            fly.info("In the air around here: {} places at a good height, {} of them without monsters, {} at the wrong place, {} tried", fit.size(), fit.stream().filter(c -> Choice.may(c, mobs, ground::sees, false)).count(), fit.stream().filter(c -> !trip.fits(c.x(), c.z())).count(), fit.stream().filter(tried::contains).count());
            over = null;
            there = 0;
        }
        wasHigh = high;
        // Also while it looks for open space, so that the ground around here is known when there is none.
        // Then the lower one, too, before it goes far away from the mark.
        boolean low = !settles && !home && !high && sites.rounds() > 0 && !stands(to, mobs);
        // On the ground things walk up to it, so open space a bit further from the mark goes first.
        if (!settles && !home && !high && (further(sky, mobs, SKY_NEAR) || trip.saved().failed >= ASIDE && further(sky, mobs, BACK)) || low && trip.saved().failed >= FAR_AFTER && further(sky, mobs, Integer.MAX_VALUE)) {
            wings.tick(to.x(), to.z(), GOAL);
            return;
        }
        // Beside the mark there may be some. On the ground things walk up to it.
        if (!settles && !home && !high && config.skyPortal && !sky.refuses() && trip.saved().failed < ASIDE && chute.site() == null) {
            wings.tick(to.x(), to.z(), GOAL);
            if (shoots(mobs)) trip.farOff();
            flown = Work.FAILED;
            return;
        }
        // Around the goal, so that it knows the land there however it circles.
        boolean here = settles || home;
        sites.look(ground, here ? x : to.x(), here ? z : to.z(), settles || !home, !settles);
        int rounds = high ? sky.rounds() : sites.rounds();
        // It looked good from far off. Not in the last blocks, where turning back is worse.
        Cell site = chute.site();
        if (site != null && y - site.y() > TOO_LATE && ++lookedAt % LOOK_AGAIN == 0 && (!Choice.may(site, mobs, ground::sees, late) || !NetherSites.good(ground, site, !settles) || wings.lavaComes(site.x(), site.y(), site.z()))) {
            chute.stop();
            tried.add(site);
        }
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
        var places = Choice.of((high ? sky.found() : sites.found()).stream().filter(c -> (high ? c.y() >= lowest && inReach(c, to) : here || low || c.y() >= HIGHER || trip.saved().failed >= CHOOSY) && (settles || suits(c, to, near)) && !tried.contains(c) && !wings.lavaComes(c.x(), c.y(), c.z())).toList(), mobs, ground::sees, late);
        if (home) {
            var in = trip.saved().entered;
            var old = places.stream().filter(c -> in.away(c.x(), c.z()) < BESIDE).toList();
            if (!old.isEmpty() || rounds == 0) places = old;
        }
        // Running low it takes what there is, but rather not at a highway.
        if (settles) {
            var quiet = places.stream().filter(c -> !roads().near(c.x(), c.z())).toList();
            if (!quiet.isEmpty()) places = quiet;
        }
        // It works out the way down without rockets.
        var look = high ? null : was || Steady.gliding() && !wings.pushed() ? chute.tick(ground, g, places) : null;
        if (look != null) {
            if (!was) {
                wings.stop();
                fly.info("Landing in the nether at Y {} after {} ticks, with {} places found, after circling for {} s", chute.site().y(), searching, places.size(), circled / 20);
            }
            fly.glide(look);
            fly.doing("Landing in the nether, " + Math.round(Math.max(0, y - chute.site().y())) + " blocks above the ground");
            return;
        }
        boolean plenty = settles && plenty();
        if (++searching > (settles ? plenty ? LONGEST_SETTLE * 6 : LONGEST_SETTLE : LONGEST_SEARCH)) flown = Work.FAILED;
        // Whatever shoots around here gets better at it, so there is no staying for long.
        if (!settles && !going && ++circled > CIRCLES) {
            boolean shoots = shoots(mobs);
            fly.info("No way down around here in {} s, so it looks {}", circled / 20, shoots ? "far from here, because something shoots" : "at the next place");
            circled = 0;
            if (shoots) trip.farOff();
            flown = Work.FAILED;
        }
        // Now those with a monster will do that it turned back from before.
        if (searching == (settles ? Choice.SHORT : Choice.LONG)) tried.clear();
        double toX = to.x(), toZ = to.z();
        if (settles) {
            // With nothing here it moves on, toward where it was going.
            var onward = trip.onward(toX, toZ);
            double gx = onward.x() - toX, gz = onward.z() - toZ, far = Math.max(1, Math.hypot(gx, gz));
            if (places.isEmpty() && sites.rounds() >= 2) {
                moved++;
                sites.restart();
            }
            toX += gx / far * MOVES * moved;
            toZ += gz / far * MOVES * moved;
        }
        // Circling keeps to a few blocks, and from there it may not get down anywhere. So it goes from one good place to the next.
        if (over == null) {
            var left = places.stream().filter(c -> (rounds > 0 || c.y() >= AT_ONCE) && tried.stream().noneMatch(t -> t.distance(c) < SAME)).toList();
            // What it can see it gets to. The others may be in another cave, with a long way around or none.
            var first = left.stream().filter(c -> clear(x, y, z, c));
            // High up one is as good as the other, so the nearest.
            over = (high ? first.min(Comparator.comparingDouble(c -> Math.hypot(c.x() - x, c.z() - z) + SkySites.GOOD - c.y())) : first.findFirst()).orElse((rounds > 0 || high && sky.complete()) && !left.isEmpty() ? left.getFirst() : null);
            sinceOver = above = 0;
        }
        int from = over == null ? 0 : over.y() + (high ? SkyDown.OVER : 0);
        Work way = over == null ? wings.tick(toX, toZ, GOAL) : wings.above(over.x() + 0.5, from, over.z() + 0.5, y > from + CALM_ABOVE && above % CALM_EVERY > CALM_FROM
            || high && y >= from && Math.hypot(over.x() - x, over.z() - z) < NO_ROCKET);
        if (over == null) {
            if (!settles && (way == Work.DONE && !high && (++there > NOTHING || low && sites.found().isEmpty() && sites.rounds() > 1) || way == Work.FAILED)) flown = Work.FAILED;
        } else if (way == Work.DONE && ++above > (here ? ABOVE : ABOVE_SOON) || ++sinceOver > (here ? GETS_THERE : GETS_THERE_SOON) || way == Work.FAILED || !settles && Math.hypot(x - to.x(), z - to.z()) > (high ? SKY_ASTRAY : ASTRAY)) {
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
