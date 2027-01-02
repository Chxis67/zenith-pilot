package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.chunk.Chunk;
import com.zenith.cache.data.entity.Entity;
import com.zenith.cache.data.entity.EntityLiving;
import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.ground.Care;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Choice;
import dev.chxis.zenithpilot.nether.BlockKinds;
import dev.chxis.zenithpilot.nether.Land;
import dev.chxis.zenithpilot.nether.LandMemory;
import dev.chxis.zenithpilot.nether.NetherFlight;
import dev.chxis.zenithpilot.nether.Traps;
import dev.chxis.zenithpilot.trip.Trip.Work;
import dev.chxis.zenithpilot.trip.Wings;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;

/**
 * Lets a {@link NetherFlight} fly the account: tells it how things are, and does what it says. In the nether the elytra stays
 * on all the time. All of this runs on the client's own thread.
 */
final class NetherWings implements Wings {
    /** How the flight says that the goal was the problem, and nothing else. */
    private static final String NO_WAY = "Found no way";
    /** Blocks beside a place on the ground, and above it. */
    private static final double ABOVE = 10, ABOVE_FROM = 4, ABOVE_TO = 24;
    /** Blocks around a building place where no lava may begin to run, and above it. */
    private static final int LAVA = 4, LAVA_ABOVE = 10;
    /** Ticks on top of the ping until one shows up. */
    private static final int ROCKET_COMES = 10;
    private static final int BACK_IN = 2, DRESS_EVERY = 10;

    /** What shoots in the nether: how high its eyes are, and how far it shoots. Piglins and pillagers only do with a crossbow. */
    private record Archer(double eye, double range) { }
    private static final Map<EntityType, Archer> ARCHERS = Map.of(EntityType.SKELETON, new Archer(1.74, 15), EntityType.STRAY, new Archer(1.74, 15), EntityType.BOGGED, new Archer(1.74, 15),
        EntityType.PIGLIN, new Archer(1.79, 16), EntityType.PILLAGER, new Archer(1.62, 16), EntityType.BLAZE, new Archer(1.53, 48), EntityType.GHAST, new Archer(2.6, 64), EntityType.WITHER, new Archer(2.96, 30));
    private static final double SHOOTERS = 80;

    private final FlyModule fly;
    private final Balls balls = new Balls();
    private final Eat eat = new Eat();
    /** Takes a moment to make, and most sessions never see the nether. */
    private BlockKinds kinds;
    /** What it has seen of the nether, also in the flights before. */
    private Land land = new Land();
    private Traps traps = new Traps();
    private volatile LandMemory memory;
    /** Whether the land has everything Zenith has, and gets the news. */
    private boolean fed;
    private NetherFlight flight;
    private double goalX, goalZ, floor;
    private boolean movedBack;
    /** Whether it waits for the first sight of a rocket, with none burning before. */
    private boolean asked;
    /** When it logged in or came through a portal, and how many ms after that counts as right after it. */
    private long cameIn;
    private static final int JUST = 5000;
    private boolean quiet;
    /** Ticks since anything came from the server. */
    private volatile int silent;
    private int lastSlot = -1, sinceDressed, sinceFired = 1000;
    private String why = "";
    private boolean tight;

    NetherWings(FlyModule fly) { this.fly = fly; }

    void remember(LandMemory nether) { memory = nether; }

    // ---- what comes from the server ----

    void came(int x, int z) {
        if (!fed) return;
        Chunk c = CACHE.getChunkCache().get(x, z);
        if (c != null) kinds.came(land, x, z, c.getSections());
    }

    /** Something came from the server, whatever it is. */
    void heard() { silent = 0; }

    void left(int x, int z) { if (fed) land.left(x, z); }

    void changed(int x, int y, int z) {
        Chunk c = fed ? CACHE.getChunkCache().get(x >> 4, z >> 4) : null;
        if (c != null && y >= 0 && y < Land.HEIGHT) kinds.changed(land, x, y, z, c.getBlockStateId(x & 15, y, z & 15));
    }

    void movedBack() { movedBack = true; }

    private void feed() {
        if (kinds == null) kinds = BlockKinds.ofGame();
        fed = true;
        // Nothing of the overworld may get in there.
        land.memory(FlyModule.inNether() ? memory : null);
        for (Chunk c : List.copyOf(CACHE.getChunkCache().getCache().values())) kinds.came(land, c.getX(), c.getZ(), c.getSections());
    }

    // ---- flying ----

    @Override public Work tick(double x, double z, double near) { return tick(x, z, near, 0, Land.HEIGHT); }
    @Override public Work above(double x, double y, double z, boolean calm) {
        quiet = calm;
        Work work = tick(x, z, ABOVE, y + ABOVE_FROM, y + ABOVE_TO);
        quiet = false;
        return work;
    }

    @Override public Work slowly(double x, double z, double near) {
        quiet = spares = true;
        Work work = tick(x, z, near);
        quiet = spares = false;
        return work;
    }
    /** No rocket as long as there is so much air below. */
    private boolean spares;
    private static final int AIR = 4;
    private boolean high() {
        int x = (int) Math.floor(BOT.getX()), y = (int) Math.floor(BOT.getY()), z = (int) Math.floor(BOT.getZ());
        for (int down = 1; down <= AIR; down++) if (!LAND.at(x, y - down, z).free()) return false;
        return true;
    }
    private static final WorldBlocks LAND = new WorldBlocks();

    @Override public boolean knows(double x, double z) { return land.ready(x, z); }
    @Override public boolean roomy(Cell c) { return land.roomy(c.x() + 0.5, c.y(), c.z() + 0.5); }
    @Override public void gaps(boolean on) { gaps = on; }
    private boolean gaps;
    @Override public boolean lavaComes(int x, int y, int z) { return land.comesNear(x, y, z, LAVA, LAVA_ABOVE); }

    private Work tick(double x, double z, double near, double lowest, double highest) {
        if (!fed) feed();
        if (flight == null || x != goalX || z != goalZ || lowest != floor) {
            stop();
            flight = new NetherFlight(land, traps, goalX = x, goalZ = z, near);
            tight = false;
            if (gaps) flight.gaps();
            if (System.currentTimeMillis() - cameIn < JUST) flight.justJoined();
            flight.between(floor = lowest, highest);
            // Too few left means landing, and the trip looks after that. After every one means leaving at once.
            flight.keepTotems(fly.totemLimit() == Integer.MAX_VALUE ? Integer.MAX_VALUE : 0);
        }
        land.settle(fly::counts);
        sinceFired++;
        if (asked && rocketBurns()) {
            Glider.answered = sinceFired;
            asked = false;
        }
        if (!Bag.usable(Bag.worn()) && (BOT.isOnGround() || !Bag.elytra(Bag.worn()))) return dress();
        flight.quiet(quiet);
        flight.silent(silent++);
        flight.shooters(shooters());
        flight.monsters(onFoot());
        var order = flight.tick(now());
        movedBack = false;
        return carryOut(order);
    }

    /** All that are near, also behind a wall: the flight looks itself which of them can see a place. */
    private static List<NetherFlight.Shooter> shooters() {
        var all = new ArrayList<NetherFlight.Shooter>();
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            Archer a = ARCHERS.get(e.getEntityType());
            if (a == null || Math.abs(e.getX() - BOT.getX()) > SHOOTERS || Math.abs(e.getZ() - BOT.getZ()) > SHOOTERS) continue;
            if ((e.getEntityType() == EntityType.PIGLIN || e.getEntityType() == EntityType.PILLAGER) && !crossbow(e)) continue;
            all.add(new NetherFlight.Shooter(e.getX(), e.getY() + a.eye, e.getZ(), a.range));
        }
        return all;
    }

    static boolean shoots(double x, double z) { return shooters().stream().anyMatch(s -> s.x() == x && s.z() == z); }

    private static List<double[]> onFoot() {
        return GroundWork.dangers().stream().filter(m -> m.what() == Choice.Mob.OTHER || m.what() == Choice.Mob.ANGRY).map(m -> new double[]{m.x(), m.y(), m.z()}).toList();
    }

    private static boolean crossbow(Entity e) {
        return e instanceof EntityLiving l && l.getEquipment().values().stream().anyMatch(i -> i != null && i.getId() == ItemRegistry.CROSSBOW.id());
    }

    private NetherFlight.Now now() {
        var v = BOT.getVelocity();
        var me = CACHE.getPlayerCache().getThePlayer();
        Float extra = me.getMetadataValue(15, MetadataTypes.FLOAT, Float.class);
        Byte flags = me.getMetadataValue(0, MetadataTypes.BYTE, Byte.class);
        var body = new NetherFlight.Body(me.getHealth(), extra == null ? 0 : extra, me.getFood(), me.getSaturation(), fly.fireTicks(), flags != null && (flags & 1) != 0);
        var has = Eat.carried();
        var bag = new NetherFlight.Bag(has.food(), has.apples(), has.enchanted(), has.firePotions(), Bag.count(Bag::totem), Bag.totem(Bag.item(Bag.OFFHAND)) || Bag.totem(Bag.item(Bag.held())));
        return new NetherFlight.Now(BOT.getX(), BOT.getY(), BOT.getZ(), v.getX(), v.getY(), v.getZ(), BOT.isOnGround() && FlyModule.standing(), BOT.isTouchingLava(), Steady.gliding(),
            rocketBurns(), body, bag, Bag.count(Bag::rocket), Bag.elytra(Bag.worn()) ? Bag.left(Bag.worn()) : 0, Bag.count(fly::good),
            Glider.pingTicks() + 1, movedBack, fly.popped(), balls.tick());
    }

    @Override public void leave(String why) {
        if (fly.leaving()) return; // counted once, although some ticks still come
        // The flight counts too, but with each new goal and each login there may be a new one.
        if (fly.tripWork().leavesFlight()) fly.out(why, BACK_IN);
        else fly.out(why + ", also after joining again a few times", 0);
    }

    /** One place for everything it can ask for, so that more can be added. */
    private Work carryOut(NetherFlight.Order o) {
        if (o.kind() == NetherFlight.Kind.LOG_OUT) {
            why = o.why();
            // In lava it would come back in there, so whoever has it on the ground gets it out first.
            if (!o.comeBack() || BOT.isTouchingLava()) {
                tight = why.startsWith(NetherFlight.TIGHT);
                boolean elsewhere = tight || why.startsWith(NO_WAY);
                if (tight) fly.info("{}", why);
                stop();
                return elsewhere ? Work.FAILED : Work.NEVER;
            }
            leave(why);
            return Work.BUSY;
        }
        fly.doing(flight.doing() + ", " + Math.round(flight.left(BOT.getX(), BOT.getZ())) + " nether blocks to go");
        // Using a rocket has to say the same direction as the look in that tick, also how often it has turned around, and with
        // no look it is the last one.
        boolean hold = o.kind() == NetherFlight.Kind.HOLD;
        float from = BOT.getYaw(), yaw = hold ? from : Angles.yaw(from + FlyModule.wrap(o.yaw() - from), from), pitch = hold ? BOT.getPitch() : Angles.pitch(o.pitch());
        if (Math.abs(pitch - BOT.getPitch()) < 0.01f) pitch = BOT.getPitch();
        yaw = from + (yaw - from);
        // Would the glide end with it, the look of FlyModule.freeze would start the count for floating. It is soon over.
        if (o.swap() && !(hold && Steady.gliding() && fly.looksSoon())) swap();
        if (o.totem()) totem();
        boolean use = !o.rocket() && eats(o.use());
        // In lava the jump key is down all the time, so that has to go up for a moment when the rockets are deep in the bag.
        boolean fetch = BOT.isTouchingLava() && !use && !eat.eating() && !Bag.atHand(Bag::rocket) && Bag.count(Bag::rocket) > 0;
        if (fetch && fly.mayClick()) Bag.fetchHand(Bag::rocket);
        if (o.rocket() && spares && high()) flight.notUsed();
        else if (o.rocket()) {
            // Nobody can click in the inventory with a key down.
            int slot = fly.mayClick() && !o.jump() ? Bag.fetchHand(Bag::rocket) : Bag.atHand(Bag::rocket) ? Bag.fetchHand(Bag::rocket) : -1;
            if (slot >= 0) {
                Bag.use(slot, yaw, pitch);
                sinceFired = 0;
                asked = !rocketBurns();
            } else flight.notUsed();
        }
        boolean jump = o.jump();
        Cell vine = hold || Steady.gliding() || BOT.isTouchingLava() ? null : WorldBlocks.climbs();
        if (vine != null) {
            if (jump) flight.notJumped();
            fly.cut(vine);
        } else if (hold) fly.freeze();
        else fly.wing(yaw, pitch, jump && !fetch, use);
        return flight.arrived() ? Work.DONE : Work.BUSY;
    }

    /** With the chestplate on it can't take off. */
    private Work dress() {
        fly.doing("Putting on the elytra");
        fly.wing(BOT.getYaw(), BOT.getPitch(), false, false);
        if (--sinceDressed > 0 || !fly.mayClick()) return Work.BUSY;
        sinceDressed = DRESS_EVERY;
        int slot = best(-1);
        if (slot >= 0) {
            Bag.changeWorn(slot);
            return Work.BUSY;
        }
        why = "No elytra left";
        return Work.NEVER;
    }

    /** @return whether to hold the use key */
    private boolean eats(NetherFlight.Use what) {
        var want = switch (what) {
            case NOTHING -> Care.Do.NOTHING;
            case FOOD -> Care.Do.FOOD;
            case GOLDEN_APPLE -> Care.Do.APPLE;
            case ENCHANTED_APPLE -> Care.Do.ENCHANTED;
            case FIRE_POTION -> Care.Do.FIRE_POTION;
        };
        if (want == Care.Do.NOTHING) {
            eat.reset();
            return false;
        }
        // Nobody can click in the inventory with a key down.
        return (eat.eating() || Eat.atHand(want) || fly.mayClick()) && eat.tick(want);
    }

    private void totem() {
        if (!fly.mayClick()) return;
        for (int i = 9; i < Bag.OFFHAND; i++) if (Bag.totem(Bag.item(i))) {
            Bag.click(i, Bag.OFFHAND);
            Bag.closeWindow();
            return;
        }
    }

    private void swap() {
        int slot = best(lastSlot);
        if (slot < 0) slot = best(-1);
        if (slot < 0 || !fly.mayClick()) return;
        lastSlot = slot;
        Bag.changeWorn(slot);
    }

    /** The one that lasts longest, or -1. */
    private int best(int not) {
        int best = -1;
        for (int i = 9; i <= Bag.OFFHAND; i++)
            if (i != not && fly.good(Bag.item(i)) && (best < 0 || Bag.left(Bag.item(i)) > Bag.left(Bag.item(best)))) best = i;
        return best;
    }

    private static boolean rocketBurns() {
        int self = CACHE.getPlayerCache().getEntityId();
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (e.getEntityType() != EntityType.FIREWORK_ROCKET) continue;
            var owner = e.getMetadataValue(9, MetadataTypes.OPTIONAL_VARINT, OptionalInt.class);
            if (owner != null && owner.isPresent() && owner.getAsInt() == self) return true;
        }
        return false;
    }

    @Override public String why() { return why; }
    @Override public boolean tight() { return tight; }
    @Override public boolean bad(double x, double z) { return traps.near(x, z); }
    @Override public List<double[]> badPlaces() { return traps.all(); }
    @Override public void badPlaces(List<double[]> all) { traps.set(all); }
    @Override public String low() { return flight == null ? null : flight.mustLand(); }
    @Override public void waits() { sinceFired++; }
    @Override public boolean pushed() { return sinceFired < Glider.pingTicks() + ROCKET_COMES || rocketBurns(); }

    @Override public void stop() {
        if (flight != null) flight.close();
        flight = null;
        balls.forget();
        eat.reset();
        movedBack = false;
        sinceDressed = 0;
        lastSlot = -1;
    }

    @Override public void joined() {
        fed = false;
        cameIn = System.currentTimeMillis();
        balls.forget();
        // One that ended for good begins anew. Otherwise it remembers how often it had to join again.
        if (flight != null && flight.over() != null) stop();
        if (flight != null) flight.rejoined();
        else land.leftAll();
    }

    @Override public void begin() {
        stop();
        fed = false;
        land = new Land();
        traps = new Traps();
    }
}
