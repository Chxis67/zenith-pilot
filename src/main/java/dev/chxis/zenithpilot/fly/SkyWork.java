package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.Entity;
import com.zenith.feature.player.World;
import com.zenith.mc.biome.BiomeRegistry;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.ground.Act;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Frame;
import dev.chxis.zenithpilot.ground.Lander;
import dev.chxis.zenithpilot.ground.Perch;
import dev.chxis.zenithpilot.ground.SkyBase;
import dev.chxis.zenithpilot.ground.SkyDown;
import dev.chxis.zenithpilot.ground.Stuff;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;

/**
 * Carries out the portal in the air: {@link SkyDown} and {@link SkyBase} decide. Used by the ground work in the overworld and by
 * the trip in the nether. When it has failed at enough places, both go on with their usual landing.
 */
final class SkyWork {
    /** Ticks to stay level for between two places, and to look for open space in the nether. */
    private static final int BETWEEN = 100, SEARCH = 300, LONGEST = 600, SHORT = 100, ABOVE_ONE = 200;
    /** How often it climbs back up for it in the overworld, how long that may take, and with how many rockets left. */
    private static final int CLIMBS = 2, CLIMBING = 1200, TO_CLIMB = 64;
    /** A ghast shoots from this far away when it sees someone, and ticks between two looks. */
    private static final double GHAST = 64;
    private static final int LOOK_EVERY = 5;
    private static final int BUILDS = 3, FALLS = 3;
    /** The two without ghasts of their own. */
    private static final Set<String> FORESTS = Set.of("crimson_forest", "warped_forest");

    private final FlyModule fly;
    private final GroundWork ground;
    private final Config.Fly config;

    private SkyDown down;
    private SkyBase base;
    private int climbs, climbing, looking;
    private int places, held, searched, builds, looked, falls;
    private boolean low, quiet = true, falling;
    /** The server takes no blocks in the air. Then it stays with the ground for the rest of the trip. */
    private boolean refuses;
    /** The way of clicking that has worked last, see {@link SkyDown#begin}. */
    private boolean side;
    private String dimension = "";

    SkyWork(FlyModule fly, GroundWork ground, Config.Fly config) {
        this.fly = fly;
        this.ground = ground;
        this.config = config;
    }

    /** Whether to try it in the air. */
    boolean wanted() { return config.skyPortal && places < SkyDown.PLACES; }
    /** Not in the air this time. */
    boolean gaveUp() { return config.skyPortal && places >= SkyDown.PLACES; }
    /** Whether the server takes no blocks in the air at all. */
    boolean refuses() { return refuses || grounded; }
    /** Whether it is on the way down to a place, or just above it. */
    boolean coming() { return down != null && down.state() == SkyDown.State.COMING; }

    /** It stands on something. When it had clicked, that was the block, and the next one is clicked the same way. */
    void stood() {
        if (down == null || !down.trying() && down.state() != SkyDown.State.STANDS) return;
        if (down.side() != side) {
            side = !side;
            fly.info("Blocks in the air: this server takes clicks at {}", side ? "a side" : "the top");
        }
        places = 0;
        refuses = false;
        down = null;
    }

    /** When it broke off without a block, and whether that was so often that something about it doesn't work here. */
    private final java.util.ArrayDeque<Integer> broken = new java.util.ArrayDeque<>();
    private boolean grounded, floor;
    private int ticks;
    private static final int MOST_BROKEN = 5, BROKEN_WITHIN = 1200;

    /** A new trip, which finds out for itself. */
    void begin() { refuses = grounded = false; }

    /** Another portal, with every try again. */
    void again() {
        if (BOT.isOnGround()) stood();
        String now = World.getCurrentDimension().name();
        if (!now.equals(dimension)) falls = 0;
        dimension = now;
        places = falls < FALLS && !refuses ? 0 : SkyDown.PLACES;
        grounded = false;
        fresh();
    }

    /** Another connection. Being thrown out right after a click counts as a place that failed. */
    void forget() {
        if (down != null && down.trying()) places++;
        fresh();
    }

    private void fresh() {
        down = null;
        base = null;
        low = falling = slow = false;
        quick = 0;
        push = shot = noWay = 0;
        held = searched = builds = looked = climbs = climbing = looking = 0;
    }

    // ---- down ----

    /** Whether nothing is in sight that shoots from afar. */
    boolean quiet() {
        if (looked++ % LOOK_EVERY == 0) quiet = CACHE.getEntityCache().getEntities().values().stream().noneMatch(this::shoots);
        return quiet;
    }

    boolean wither() { return CACHE.getEntityCache().getEntities().values().stream().anyMatch(e -> e.getEntityType() == EntityType.WITHER && shoots(e)); }

    /** Whether a fireball is in the air near it. */
    boolean fireball() {
        return CACHE.getEntityCache().getEntities().values().stream().anyMatch(e -> e.getEntityType() == EntityType.FIREBALL
            && Math.hypot(Math.hypot(e.getX() - ground.x(), e.getZ() - ground.z()), e.getY() - ground.y()) < GHAST);
    }

    /** A ghast that is near enough, and any wither at all. */
    private boolean shoots(Entity e) {
        boolean wither = e.getEntityType() == EntityType.WITHER;
        if (!wither && e.getEntityType() != EntityType.GHAST) return false;
        double away = Math.hypot(Math.hypot(e.getX() - ground.x(), e.getZ() - ground.z()), e.getY() - ground.y());
        return (wither || away < GHAST) && ground.visible(e.getX(), e.getY() + 2, e.getZ());
    }

    private static boolean forest(Cell c) {
        var chunk = CACHE.getChunkCache().get(c.x() >> 4, c.z() >> 4);
        var section = chunk == null ? null : chunk.getChunkSection(c.y());
        var biome = section == null ? null : BiomeRegistry.REGISTRY.get(section.getBiomeData().get(c.x() >> 2 & 3, c.y() >> 2 & 3, c.z() >> 2 & 3));
        return biome != null && FORESTS.contains(biome.name());
    }

    private void start(boolean nether) {
        if (down != null) return;
        down = new SkyDown(nether, places, config.skyPace);
        down.begin(side);
        if (nether) down.prefer(SkyWork::forest, c -> WorldBlocks.built(c.x(), c.y(), c.z()));
    }

    /** In the nether, while something else flies there: looks for places around x and z. */
    void ahead(double x, double z) {
        start(true);
        down.around(x, z);
        down.lookAhead(ground);
    }

    private Lander.Look tick(boolean nether, boolean may, Predicate<Cell> allowed) {
        start(nether);
        ground.letGo();
        boolean quiet = quiet();
        boolean came = coming();
        if (!quiet) down.leave();
        boolean left = came && !coming();
        Lander.Look look = down.tick(ground, may && Steady.gliding() && (coming() || quiet), allowed);
        if (came && !coming() && !BOT.isOnGround()) {
            fly.info("Not down there at Y {}: {}", Math.round(ground.y()), left ? "something that shoots came into sight" : down.places() > places ? down.why() : "it lost the way down, " + down.lost(ground));
            if (nether && !left) {
                broken.addLast(ticks);
                while (broken.size() > MOST_BROKEN) broken.removeFirst();
                if (broken.size() == MOST_BROKEN && broken.getLast() - broken.getFirst() < BROKEN_WITHIN) {
                    broken.clear();
                    // On the ground when there is a good place, and otherwise at the next goal.
                    grounded = floor;
                    places = SkyDown.PLACES;
                    fly.info("It broke off {} times in a minute, so it goes {}", MOST_BROKEN, floor ? "to the ground here" : "to another place");
                    return null;
                }
            }
        }
        places = down.places();
        if (down.state() != SkyDown.State.FAILED) return look;
        places = SkyDown.PLACES;
        refuses = down.refuses();
        fly.witness().happened(Moment.Kind.FAILED, "It can't build the portal in the air, because " + down.why());
        fly.say("It can't build the portal in the air, because " + down.why() + ". It builds " + (refuses ? "on the ground for the rest of the trip, and tries again on the next one. To never try it, turn it off after this on the website or with: pilot airplace off" : "this one on the ground."));
        return null;
    }

    /**
     * One tick in the air over the overworld.
     * @param may whether it is a good time to begin
     * @return whether it is taken care of. If not, the usual flight goes on.
     */
    boolean overworld(boolean may) {
        if (ground.y() >= SkyDown.LOW || coming()) climbing = 0;
        else if (climbing > 0 && --climbing > 0) return false;
        else if (!low && climbs < CLIMBS && Bag.count(Bag::rocket) > TO_CLIMB) {
            // There is height to be had, and nothing else speaks against it up there.
            climbs++;
            climbing = CLIMBING;
            fly.info("Too low for a portal in the air, so it climbs first");
            fly.climbAway();
            return false;
        }
        Lander.Look look = tick(false, may && !fly.pushed(), c -> true);
        if (look != null) {
            low = true;
            held = 0;
            fly.glide(look);
            fly.doing("Stopping in the air for the portal, at Y " + Math.round(ground.y()));
            return true;
        }
        if (!low) return false;
        // The usual flight would log out this far down.
        if (wanted() && ++held < BETWEEN) {
            fly.glide(new Lander.Look(ground.yaw(), 0));
            return true;
        }
        low = false;
        fly.climbAway();
        return false;
    }

    /** Why it didn't go down, in ticks. */
    private int push, shot, noWay;
    /** While something shoots there it doesn't begin, so it goes on sooner. */
    private static final int IN_SIGHT = 3;

    /**
     * One tick in the air in the nether.
     * @param going whether it is on its way to one of the places
     * @param x     where it looks for them, and z
     * @param onGround whether a good place on the ground is known
     * @return how to look, or null when the wings go on
     */
    Lander.Look nether(boolean may, boolean going, double x, double z, boolean onGround, Predicate<Cell> allowed) {
        ticks++;
        floor = onGround;
        start(true);
        down.around(x, z);
        down.pushed(!may && Steady.gliding() && (coming() || quiet()));
        Lander.Look look = tick(true, may, allowed);
        if (look == null) {
            if (!may) push++;
            else if (!quiet) shot++;
            else noWay++;
        }
        boolean none = look == null && down.found().stream().noneMatch(allowed);
        if (none) searched++;
        // Nothing more comes from waiting when it has seen all of it, or when the ground will do as well.
        if (look == null && wanted() && (none && complete() || searched > (onGround ? SHORT : SEARCH) || !going && (looking += quiet ? 1 : IN_SIGHT) > (onGround ? ABOVE_ONE : LONGEST))) {
            places = SkyDown.PLACES;
            fly.info("No place for a portal in the air here, so it looks for one on the ground. Ticks with a rocket {}, in sight of something that shoots {}, without a way down {}", push, shot, noWay);
        }
        return look;
    }

    // ---- too narrow to fly ----

    private Perch perch;
    /** One tick of getting onto a block of its own in the air. @return how to look, or null when the wings go on or it didn't work */
    Lander.Look perch(boolean may) {
        if (perch == null) perch = new Perch(config.skyPace, side);
        ground.letGo();
        return perch.tick(ground, may && Steady.gliding());
    }
    /** The next time is another place. */
    void newPerch() { perch = null; }
    /** Right before the end of a tunnel, see {@link Perch}. */
    void newGate(Cell door, Cell gate) { perch = new Perch(config.skyPace, side, door, gate); }
    Perch.State perched() { return perch == null ? Perch.State.FLYING : perch.state(); }
    String noPerch() { return perch == null ? "" : perch.why(); }

    /** Places in the nether, best first, and how often it has looked all around. */
    List<Cell> found() { return down == null ? List.of() : down.found(); }
    int rounds() { return down == null ? 0 : down.rounds(); }
    boolean complete() { return down != null && down.complete(); }

    // ---- on it ----

    /** The portal that someone standing there has begun in the air, or null. */
    Frame frame(Cell feet) { return config.skyPortal ? SkyBase.at(ground, feet) : null; }

    boolean hangs(Frame f) { return config.skyPortal && f != null && SkyBase.hangs(ground, f); }

    /** Whether it falls: off the platform, or because that is gone after a login. Then only the elytra helps. After too many of them it lands on the ground. */
    boolean falls(Frame f) {
        boolean now = config.skyPortal && SkyBase.falls(ground, hangs(f) ? SkyBase.OFF : SkyBase.DEEP);
        if (now && !falling && ++falls >= FALLS) places = SkyDown.PLACES;
        return falling = now;
    }

    /** Whether the portals that are still to come can be built, too. Blocks get lost up here. */
    boolean enough(int later) {
        int obsidian = Bag.count(GroundWork.stuff(Stuff.OBSIDIAN));
        return obsidian >= later * Frame.PIECES && obsidian + Bag.count(GroundWork::filler) >= later * (Frame.PIECES + SkyBase.FILLER);
    }

    /** Ticks from one block of the frame to the next when it is built from one place, or 0. */
    int pace() { return corners() ? 0 : SkyBase.pace(config.portalPace, quick); }
    private boolean corners() { return slow || config.portalPace <= 0; }
    /** The frame didn't work that way. After some more tries it goes with corners and steps. */
    void slow(Frame f) { slow = SkyBase.slowly(ground, f, ++quick); }
    private boolean slow;
    private int quick;

    /** One tick of work on the bottom, or null when that is there. */
    Act base(Frame f, boolean alive) {
        if (base == null && (!hangs(f) || SkyBase.ready(ground, f, corners()))) return null;
        if (base == null) base = new SkyBase(f, config.groundPace, corners(), pace(), side);
        Act act = base.tick(ground, alive);
        if (base.state() == SkyBase.State.DONE) base = null;
        return act;
    }

    /** Why the bottom can't be built, or null. */
    String wrong() { return base != null && base.state() == SkyBase.State.FAILED ? base.why() : null; }

    /** Up there it is worth trying the rest again: another place costs a lot more. */
    boolean retry(Frame f) { return hangs(f) && ++builds < BUILDS; }
}
