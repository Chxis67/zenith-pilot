package dev.chxis.zenithpilot.fly;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.zenith.cache.data.entity.Entity;
import com.zenith.mc.damage_type.DamageTypeRegistry;
import com.zenith.mc.enchantment.EnchantmentRegistry;
import com.zenith.Proxy;
import com.zenith.cache.data.entity.EntityStandard;
import com.zenith.cache.data.entity.EntityLiving;
import com.zenith.cache.data.entity.PotionEffect;
import com.zenith.feature.player.ClickTarget;
import com.zenith.feature.player.Input;
import com.zenith.feature.player.InputRequest;
import com.zenith.feature.player.World;
import com.zenith.mc.block.Block;
import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.item.ItemRegistry;
import com.zenith.module.api.Module;
import com.zenith.network.codec.PacketHandlerCodec;
import com.zenith.network.codec.PacketHandlerStateCodec;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.EnderChests;
import dev.chxis.zenithpilot.core.Filler;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.Tasks.Answer;
import dev.chxis.zenithpilot.ground.Act;
import dev.chxis.zenithpilot.ground.Arrival;
import dev.chxis.zenithpilot.ground.Ascent;
import dev.chxis.zenithpilot.ground.Builder;
import dev.chxis.zenithpilot.ground.Care;
import dev.chxis.zenithpilot.ground.Blocks;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.ChestMine;
import dev.chxis.zenithpilot.ground.Choice;
import dev.chxis.zenithpilot.ground.Cover;
import dev.chxis.zenithpilot.ground.Danger;
import dev.chxis.zenithpilot.ground.Descent;
import dev.chxis.zenithpilot.ground.DigUp;
import dev.chxis.zenithpilot.ground.Fight;
import dev.chxis.zenithpilot.ground.Fire;
import dev.chxis.zenithpilot.ground.Foot;
import dev.chxis.zenithpilot.ground.Frame;
import dev.chxis.zenithpilot.ground.Hollow;
import dev.chxis.zenithpilot.ground.Kind;
import dev.chxis.zenithpilot.ground.Mauled;
import dev.chxis.zenithpilot.ground.Nook;
import dev.chxis.zenithpilot.ground.Reach;
import dev.chxis.zenithpilot.ground.Room;
import dev.chxis.zenithpilot.ground.Site;
import dev.chxis.zenithpilot.ground.SiteSearch;
import dev.chxis.zenithpilot.ground.Sky;
import dev.chxis.zenithpilot.ground.SeaUp;
import dev.chxis.zenithpilot.ground.SkyBase;
import dev.chxis.zenithpilot.ground.StepOut;
import dev.chxis.zenithpilot.ground.Stuff;
import dev.chxis.zenithpilot.ground.Swim;
import dev.chxis.zenithpilot.ground.Tunnel;
import dev.chxis.zenithpilot.ground.Walk;
import dev.chxis.zenithpilot.trip.Trip;
import dev.chxis.zenithpilot.ground.WayOut;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.trip.Trip.Work;
import org.geysermc.mcprotocollib.protocol.data.ProtocolState;
import org.geysermc.mcprotocollib.protocol.data.game.entity.Effect;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.object.Direction;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.InteractAction;
import org.geysermc.mcprotocollib.protocol.data.game.entity.EquipmentSlot;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundDamageEventPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundRespawnPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundBlockChangedAckPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundSetHealthPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSetTimePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClosePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundInteractPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSwingPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemOnPacket;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static com.zenith.Globals.*;

/**
 * Landing, and everything on foot: standing, eating, building a portal. Does nothing at all without an order, and takes
 * none while config.ground is off. What to do is decided in the ground package; this only carries it out.
 */
public final class GroundWork extends Module implements Sky {
    private static final int INPUT_PRIORITY = 100_000;
    private static final int JOIN_WAIT = 40, HEALTH_WAIT = 100, HURT_TICKS = 60, ALIVE = 60;
    private static final int GET_OUT = 200;
    private static final int STAND_STILL = 10, DRESS_TRIES = 3, WINGS_EVERY = 10;
    /** Blocks. No step or jump goes down as far. */
    private static final double OFF_THE_EDGE = 3.2;
    private static final int NEAR = 16, SEES = 24, FOE_NEAR = 4, CLOSE = 5;
    /** Degrees. Nobody has eyes down there. */
    private static final float DOWN = 40;
    /** Health with which it doesn't come back to a monster by itself. */
    private static final int WEAK = 10;
    private static final double ENDERMAN_EYES = 2.55, STARES = 64;
    private static final int SPOILED_MAX = 3, OUTS_MAX = 3, FALLEN = 8, PORTAL_WAIT = 600;
    /** Whoever comes out of a portal, or logs in inside one, may have to leave it before it carries them. */
    private static final int CARRIED = 140;
    private static final float FULL = 19.5f;
    private static final int FULL_WAIT = 600;
    private static final int REACH_BACK = 5, REACH_THERE = 9;
    /** Health with which one that shoots is no reason to leave, and how far above its feet something still isn't a roof. */
    private static final int WELL = 14, ROOF = 5;
    private static final int STRANGER = 64;
    private static final int FAR_WITHOUT = 10_000;
    /** Turns a little now and then, so that the server doesn't kick it for doing nothing. */
    private static final int STIR = 900;
    private static final float FIT = 16;
    private static final double SLOWEST_TPS = 8;
    private static final int SOMETHING_LEFT = 20, FOR_PORTALS = 200;
    /** Blocks. With a monster nearer than that it doesn't go on digging. */
    private static final int COMPANY = 16;
    /** From a block in the air: what stands this far below can't reach it. */
    private static final double BELOW = 3.5;

    private static final Set<EntityType> ARCHERS = EnumSet.of(EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED, EntityType.PILLAGER, EntityType.WITCH, EntityType.BLAZE, EntityType.GHAST,
        EntityType.BREEZE, EntityType.SHULKER, EntityType.PHANTOM, EntityType.WITHER, EntityType.DROWNED, EntityType.WARDEN, EntityType.ILLUSIONER, EntityType.EVOKER);
    /** They hit only what is beside them, and don't climb. */
    private static final Set<EntityType> STAY_BELOW = EnumSet.of(EntityType.CREEPER, EntityType.ZOMBIE, EntityType.HUSK, EntityType.ZOMBIE_VILLAGER, EntityType.WITHER_SKELETON, EntityType.HOGLIN, EntityType.ZOGLIN, EntityType.PIGLIN_BRUTE);
    /** So far above them they can't reach it, and a creeper doesn't go off. */
    private static final double TOO_HIGH = 2.95;
    private static final Set<EntityType> BOWS = EnumSet.of(EntityType.SKELETON, EntityType.STRAY, EntityType.BOGGED);
    /** Zombified piglins and endermen leave whoever leaves them alone. See {@link #monster}. */
    private static final Set<EntityType> MONSTERS = EnumSet.of(EntityType.CAVE_SPIDER, EntityType.SPIDER, EntityType.ENDERMITE, EntityType.HOGLIN, EntityType.HUSK, EntityType.MAGMA_CUBE,
        EntityType.PIGLIN, EntityType.PIGLIN_BRUTE, EntityType.RAVAGER, EntityType.SILVERFISH, EntityType.SLIME, EntityType.VEX, EntityType.VINDICATOR, EntityType.WITHER_SKELETON,
        EntityType.ZOGLIN, EntityType.ZOMBIE, EntityType.ZOMBIE_VILLAGER, EntityType.CREAKING);

    /** They do nothing to whoever leaves them alone, but a hit makes them angry, some of them all at once. */
    private static final Set<EntityType> CALM = EnumSet.of(EntityType.PLAYER, EntityType.ZOMBIFIED_PIGLIN, EntityType.ENDERMAN, EntityType.PIGLIN, EntityType.HOGLIN, EntityType.IRON_GOLEM, EntityType.WOLF,
        EntityType.BEE, EntityType.POLAR_BEAR, EntityType.PANDA, EntityType.LLAMA, EntityType.TRADER_LLAMA);

    /** The last six before CHESTS are only for a trip, and that is before one. */
    enum What { STAND, PORTAL, OUT, BACK, OPEN, UP, SEA, TUNNEL, CHESTS }

    /** Kept in a file, so that it goes on after a disconnect or a restart. What has been done is seen from the world. */
    private static final class Order {
        What what = What.STAND;
        boolean landed, through;
        /** Takes off once it isn't in a portal. */
        boolean fly;
        String dimension;
        Frame frame;
        int spoiled, outs;
        /** A monster made it leave the portal it was building, without a trip, and how often. */
        boolean fled;
        int mobs;
        /** Part of a trip through the nether, which hears how it went instead of the user. */
        boolean trip;
        Cell at;
        String text;
        /** Only while it makes obsidian for a trip: the order for that, what it has done, and ticks since the order. */
        Next next;
        ChestMine.Kept chests;
        long ticks;
        /** What had nearly run out in the overworld, so that it lands and logs out there, and whether it has told. */
        String low;
        boolean told, landedLow;
    }

    /** The trip that begins once there is enough obsidian. @param yaw null for the usual one */
    private record Next(double x, double z, Tasks.After after, int gap, int length, Float yaw) {
        Tasks.There there() { return new Tasks.There(after, gap, length, yaw == null ? Float.NaN : yaw); }
    }

    /** Begins the trip like someone who orders it, with everything that is checked then. */
    public interface Starts { Answer go(double x, double z, Tasks.There there); }
    private volatile Starts starts = (x, z, there) -> new Answer(false, "Nobody can begin it.");
    public void onObsidian(Starts trip) { starts = trip; }

    private final FlyModule fly;
    private final Config.Fly config;
    private final Path file;
    private final Disk disk = new Disk(this::error);
    private final Gson gson = new Gson();
    private final WorldBlocks blocks = new WorldBlocks();
    private final Eat eat = new Eat();
    private final Fire burns = new Fire();
    private int staring, aside;
    private final Fight fight = new Fight();
    private final SiteSearch search = new SiteSearch();
    private final SkyWork sky;

    private volatile Order order;
    private volatile boolean takesOff;
    private boolean hold;
    /** Portals that are still to come after this one. */
    private int later;
    private Descent descent;
    private Builder builder;
    private Cover cover;
    /** Whether a ghast was in sight since it began here. */
    private boolean watched;
    private StepOut stepOut;
    private WayOut wayOut;
    private Tunnel tunnel;
    private SeaUp sea;
    /** Ticks since it was in the water on its way up through the sea. */
    private int sinceSea = 1000;
    private static final int BOBS = 40;
    /** The height it began to dig at. */
    private double from;
    /** Ticks. Whatever is right beside it doesn't take longer. */
    private static final int DASH = 60;
    private Swim swim = new Swim();
    /** Zenith keeps how long an effect lasted when it came, not how much is left. */
    private PotionEffect fire, gold;
    private long fireEnds, goldEnds;
    private Work work = Work.BUSY;
    private String why = "";
    /** The last input the server got has a movement key down, and then nobody can click in the inventory. */
    private boolean moving;
    private int still, dressed, waitFull;
    /** It has the elytra on for the other side, so the chestplate stays off. */
    private boolean winged;
    /** Ticks beside a portal that burns, while it should stand inside. */
    private int beside;
    private static final int BESIDE = 20;
    private int sinceJoin, sinceHurt = 1000, sinceApple = 1000, working, waitInPortal, stir, getting, soaked;
    private float lastHealth = -1, lastExtra;
    private int sinceTotem = 1000;
    /** Where it stood last. */
    private double floorY = Double.NaN;
    private double searched, lastX, lastZ;
    private volatile boolean healthKnown;
    private volatile int healthWait, silent, answered;

    GroundWork(FlyModule fly, Config.Fly config, Path file) {
        this.fly = fly;
        this.config = config;
        this.file = file;
        sky = new SkyWork(fly, this, config);
        try {
            if (Files.exists(file)) order = gson.fromJson(Files.readString(file), Order.class);
        } catch (IOException | JsonParseException e) {
            error("The order for the ground can't be read, so there is none", e);
        }
    }

    @Override public boolean enabledSetting() { return config.ground; }

    // ---- orders ----

    /** Lands, or stays where it is if it stands already. */
    Answer land() { return begin(What.STAND, false); }

    /** @param through whether it goes to the other side, or only leaves the portal burning */
    Answer portal(boolean through) { return begin(What.PORTAL, through); }

    private Answer begin(What what, boolean through) {
        if (fly.tripWork().busy()) return new Answer(false, "It is on a trip through the nether. End that with: pilot nether stop");
        if (!config.ground) return new Answer(false, "Work on the ground is turned off. Turn it on with: pilot ground on");
        if (Proxy.getInstance().hasActivePlayer()) return new Answer(false, "Someone is playing on the account.");
        if (!fly.canAct()) return new Answer(false, "The account isn't in the world.");
        String dimension = World.getCurrentDimension().name();
        boolean up = !BOT.isOnGround();
        if (up && !dimension.contains("overworld")) return new Answer(false, "It only lands in the Overworld so far.");
        if (what == What.PORTAL && dimension.contains("end")) return new Answer(false, "Portals don't work in the End.");
        String missing = what == What.PORTAL ? needs() : null;
        if (missing != null) return new Answer(false, missing + ".");
        var next = new Order();
        next.what = what;
        next.through = through;
        next.dimension = dimension;
        begin(next);
        String then = what == What.PORTAL ? through ? "builds a portal and goes through" : "builds a portal and lights it" : up ? "waits there" : "stays where it is";
        return new Answer(true, (up ? "It lands at the next good place, and then " : "It ") + then + ". Any order to fly, such as resume, ends that.");
    }

    private void begin(Order next) {
        FlyModule.onBot(() -> {
            forget();
            sky.begin();
            sky.again();
            order = next;
            save();
        });
    }

    // ---- obsidian for a trip ----

    private ChestMine mine;
    /** Ticks with enough in the bag, and whether it has asked for the trip. */
    private int enough;
    private boolean asked;
    /** Where it made the obsidian for the trip that begins next, or null. */
    private Trip.Spot made;
    /** An hour in the air, and blocks without a place. */
    private static final int LOOKS_LONGEST = 72_000, LOOKS_FAR = 2;
    private int farWithout;
    /** Ticks until everything that counts the bag has seen the last of it. */
    private static final int COUNTED = 40;

    /** Lands, makes obsidian out of ender chests, and then begins this trip. Only after {@link TripWork#refuse}. */
    Answer chests(double x, double z, Tasks.There there, EnderChests has) {
        if (TPS.getTPSValue() < SLOWEST_TPS) return new Answer(false, "It would have to mine obsidian for this first, and the server is too slow for that right now, " + TPS.getTPS() + " ticks a second.");
        var next = new Order();
        next.what = What.CHESTS;
        next.dimension = World.getCurrentDimension().name();
        next.next = new Next(x, z, there.after(), there.gap(), there.length(), Float.isFinite(there.yaw()) ? there.yaw() : null);
        next.chests = new ChestMine.Kept();
        begin(next);
        return new Answer(true, "The trip takes more obsidian than the " + has.obsidian() + " it has. So first it " + (BOT.isOnGround() ? "stays on the ground" : "lands at the next good place by day") + " and mines about "
            + has.needed() + " of its " + has.carried() + " ender chests, and then it begins the trip by itself. Until then it keeps the task it has. Any order to fly, such as resume, ends that, and so does: pilot nether stop");
    }

    /** Whether it makes obsidian for a trip that hasn't begun. */
    boolean mines() {
        var o = order;
        return config.ground && o != null && o.what == What.CHESTS;
    }

    /** Where it has just made obsidian, asked once. */
    Trip.Spot made() {
        var at = made;
        made = null;
        return at;
    }

    /** Someone plays. The order ends with that, like every other one. */
    void guest() {
        if (mines()) fly.say("Someone plays on the account, so it makes no obsidian, and the trip through the nether doesn't begin. Order it again afterwards.");
        cancel();
    }

    /** Someone doesn't want the trip any more. */
    Answer stopMining() {
        FlyModule.onBot(() -> {
            if (!mines()) return;
            boolean stands = order.landed;
            callOff();
            if (stands && !fly.offline()) fly.takeOffAfterTrip();
        });
        return new Answer(true, "It makes no obsidian, and the trip doesn't begin. It goes on with its task.");
    }

    private boolean mine() {
        working++;
        if (order.chests == null || order.next == null) return gaveUp("it doesn't know any more what it was for");
        if (!config.enderChests) return gaveUp("mining ender chests was turned off");
        if (mine == null) mine = new ChestMine(order.chests, EnderChests.GOAL, config.groundPace, this::save);
        if (mine.state() == ChestMine.State.DONE) return trip();
        fly.doing("Mining its ender chests for the trip, " + has(Stuff.OBSIDIAN) + " of " + EnderChests.GOAL + " obsidian");
        input(mine.tick(this, silent < ALIVE), false);
        return mine.state() != ChestMine.State.FAILED || gaveUp(mine.why());
    }

    /** It has enough. Whoever gives the order reads the map from the disk, so that isn't done here. */
    private boolean trip() {
        if (has(Stuff.OBSIDIAN) < EnderChests.GOAL) { // the server went back in time
            mine = null;
            enough = 0;
            return still("Mining its ender chests for the trip");
        }
        if (!asked && ++enough > COUNTED) {
            asked = true;
            made = new Trip.Spot(x(), z());
            var now = order;
            var to = order.next;
            fly.say("It has " + has(Stuff.OBSIDIAN) + " obsidian now, after " + order.chests.put + (order.chests.put == 1 ? " ender chest" : " ender chests") + ". Now the trip through the nether.");
            EXECUTOR.execute(() -> {
                Answer a;
                try {
                    a = starts.go(to.x, to.z, to.there());
                } catch (RuntimeException e) {
                    error("The trip couldn't begin", e);
                    a = new Answer(false, "Something went wrong.");
                }
                if (a.ok()) return;
                String text = a.text();
                FlyModule.onBot(() -> {
                    if (order != now) return;
                    made = null;
                    if (fly.offline()) asked = false; // once more when it is back
                    else gaveUp(text);
                });
            });
        }
        return still("It has enough obsidian, and the trip begins");
    }

    /** Back to what it did before. Its task has never changed. */
    private boolean gaveUp(String reason) {
        boolean leaves = order.chests != null && order.chests.chest != null && enderChest(order.chests.chest);
        fly.say(noTrip(reason) + (leaves ? " One of its ender chests still stands there." : ""));
        cancel();
        fly.takeOffAfterTrip();
        return still("Getting ready to take off");
    }
    private static String noTrip(String reason) { return "The trip through the nether doesn't begin, because it has too little prepared: " + reason.strip() + (reason.strip().endsWith(".") ? "" : ".") + " It goes on with what it did before."; }

    /** In the air, before it has found a place. @return whether it stops looking */
    private boolean looksNoMore() {
        if (order.what != What.CHESTS) return false;
        if (++order.ticks % STIR == 0) save();
        if (order.ticks < LOOKS_LONGEST && farWithout < LOOKS_FAR) return false;
        order = null;
        farWithout = 0;
        save();
        fly.say(noTrip("it found no good place to land"));
        return true;
    }

    /** It runs low in the overworld: down at the next good place, and out. On the bot's thread. */
    void landLow(String low) {
        if (!config.ground || order != null) return;
        var next = new Order();
        next.dimension = World.getCurrentDimension().name();
        next.low = low;
        forget();
        sky.begin();
        sky.again();
        order = next;
        save();
    }
    void playedOn() {
        var o = order;
        if (o != null && o.low != null) cancel();
    }
    boolean ranLow() {
        var o = order;
        return o != null && o.low != null;
    }
    /** On its way down because of that, or looking for a place. */
    boolean landsLow() {
        var o = order;
        return o != null && o.low != null && !o.landed;
    }

    // ---- for a trip, on the bot's thread ----

    Work work() { return work; }
    String why() { return why; }
    SkyWork sky() { return sky; }
    /** Off a platform in the air, or it is gone. That goes before every wait. Digging up it may fall into a cave, but not far. */
    boolean falls() { return onFoot() && order.what != What.UP && order.what != What.SEA && sky.falls(order.frame); }
    /** Whether the server has told it since the last portal or login. */
    boolean knowsHealth() { return healthKnown; }
    /** On the way down in the nether, where the flight doesn't look after it: something hits it, and the next time could be the last. */
    boolean dying() {
        if (!healthKnown || Bag.count(Bag::totem) > 0) return false;
        var body = body();
        return body.hurting() && !body.burning() && !BOT.isTouchingLava() && body.health() <= DYING;
    }
    private static final int DYING = 10;
    /** Ticks in which it gets healthy again after such a login, before it does anything else. */
    private static final int MENDS = 1200;
    private static final float MENDED = 19.5f;
    boolean ready() { return sinceJoin >= JOIN_WAIT && (healthKnown || healthWait >= HEALTH_WAIT); }

    int sinceJoin() { return sinceJoin; }

    /** Doesn't go through the portal for now. */
    void hold(boolean on) { hold = on; }

    void linger(String text) { job(What.STAND, null, text); }
    void stepOut(Cell to) { job(What.OUT, to, "Stepping out of the portal"); }
    /** Out of the portal for a moment, and back through it. */
    void back(Cell aside) {
        job(What.BACK, aside, "Going back through the portal");
        if (!burrow || !closed()) return;
        // Its own walls stand in between.
        var way = Hollow.out(this, Walk.feet(this), aside, has(Stuff.FILLER), shut);
        nook = cell = null;
        walls = null;
        if (way != null) tunnel = new Tunnel(way, config.groundPace);
    }

    /** A place to step out to, beside the portal it stands in. */
    void open() { job(What.OPEN, null, "Making a way out of the portal"); }

    /** Up through the rock, from a place beside the portal. */
    void digUp(Cell aside) { job(What.UP, aside, "Stepping out of the portal"); }

    /** Up to the surface of the sea, from a cave below it. */
    void seaUp(Cell aside) { job(What.SEA, aside, "Stepping out of the portal"); }
    /** Whether it is in the water because it wants to be there. */
    boolean swims() { return order != null && order.what == What.SEA && sinceSea < BOBS; }

    /** Through the rock to where there is room to fly, from a place beside the portal. */
    void tunnel(Hollow.Way way) {
        job(What.TUNNEL, way.start(), "Stepping out of the portal");
        tunnel = new Tunnel(way, config.groundPace);
        wayThere = way.way();
        lined = false;
    }

    private Cell homeward;

    /** On foot back to the portal, from somewhere in the tunnel. */
    void comeBack(Cell beside) {
        homeward = beside;
        Cell feet = Walk.feet(this);
        var way = Hollow.over(this, feet, beside, has(Stuff.FILLER), true);
        // It has closed itself in there. The walls go again on the way, and only those on that side.
        if (way == null) way = Hollow.out(this, feet, beside, has(Stuff.FILLER), shut);
        nook = cell = null;
        walls = null;
        job(What.TUNNEL, feet, "Going back to the portal");
        tunnel = way == null ? null : new Tunnel(way, config.groundPace);
        jumps = !BOT.isOnGround() && !BOT.isTouchingWater();
    }
    /** It looked for the way in the middle of a jump, so it looks again once it has landed. */
    private boolean jumps;

    /** How many blocks of a tunnel it can dig: with all pickaxes, but not what they need for the portals after that, and only with room for what it digs. */
    int digs() {
        int left = 0;
        for (int slot = 9; slot <= Bag.OFFHAND; slot++) if (stuff(Stuff.PICKAXE).test(Bag.item(slot))) left += Bag.left(Bag.item(slot)) - SOMETHING_LEFT;
        return pickaxe() && Bag.room(GroundWork::filler) ? left - FOR_PORTALS + SOMETHING_LEFT : 0;
    }
    private static boolean pickaxe() { return Bag.count(s -> stuff(Stuff.PICKAXE).test(s) && Bag.left(s) > FOR_PORTALS) > 0; }

    void build(int later) {
        this.later = later;
        var o = order;
        // After a disconnect it goes on with the frame it began.
        boolean same = o != null && o.trip && o.what == What.PORTAL && World.getCurrentDimension().name().equals(o.dimension);
        if (!same) job(What.PORTAL, null, null);
        else {
            work = Work.BUSY;
            why = "";
        }
    }

    private void job(What what, Cell at, String text) {
        cover = null;
        watched = false;
        if (what != What.PORTAL) later = 0;
        jumps = false;
        var next = new Order();
        next.what = what;
        next.through = next.trip = true;
        next.at = at;
        next.text = text;
        next.dimension = World.getCurrentDimension().name();
        // The trip knows that it stands, also in the middle of a jump out of lava. When it does fall, that is seen each tick.
        next.landed = true;
        builder = null;
        stepOut = null;
        descent = null;
        sky.again();
        working = waitInPortal = waitFull = dressed = 0;
        winged = false;
        work = Work.BUSY;
        why = "";
        wayOut = null;
        tunnel = null;
        sea = null;
        flees = false;
        order = next;
        save();
    }

    /** It stays where it stands, without a trip. */
    void stand(String text, boolean thenFly) {
        job(What.STAND, null, text);
        order.trip = false;
        order.landed = fly.offline() || BOT.isOnGround() && FlyModule.standing(); // after a teleport Zenith says so in the air too
        order.fly = thenFly;
        // It may have to get out of a portal in time.
        if (fly.settled()) sinceJoin = JOIN_WAIT;
        save();
    }

    boolean inPortal() { return at(Walk.at(this, BOT.getX(), BOT.getY(), BOT.getZ())) == Kind.PORTAL; }

    /** What a portal needs and isn't there. The same as {@link Builder#missing}, with everything new. */
    private String needs() {
        if (has(Stuff.OBSIDIAN) < 10) return "Needs 10 obsidian, has " + has(Stuff.OBSIDIAN);
        int filler = config.skyPortal ? SkyBase.FILLER : 4;
        if (has(Stuff.FILLER) < filler) return "Needs " + filler + " " + Stuff.FILLER.name + ", has " + has(Stuff.FILLER);
        if (has(Stuff.LIGHTER) == 0) return "Needs " + Stuff.LIGHTER.name;
        if (has(Stuff.PICKAXE) == 0) return "Needs a " + Stuff.PICKAXE.name;
        if (TPS.getTPSValue() < SLOWEST_TPS) return "The server is too slow right now, " + TPS.getTPS() + " ticks a second";
        return null;
    }

    /**
     * Zenith's AntiAFK walks some blocks when nobody gives an order for a while. Up in the air and in the nether that can be
     * the end, and there is always a tick without one: after a login, a pause or a trip that has ended. So this comes
     * first in every tick, and whatever else the pilot wants goes before it.
     */
    void stay() {
        if (!config.ground || !BOT.isOnGround() || !FlyModule.standing()) return;
        boolean high = SkyBase.high(this, x(), y(), z());
        if (!high && !nether()) return;
        var in = InputRequest.builder().owner(this).priority(INPUT_PRIORITY - 1).input(Input.builder().sneaking(high).build());
        if (++stayed % STIR == 0) in.yaw(BOT.getYaw() + (stayed / STIR % 2 == 0 ? 15 : -15)).pitch(BOT.getPitch());
        INPUTS.submit(in.build());
    }
    private int stayed;

    boolean busy() { return config.ground && order != null; }
    boolean onFoot() { return busy() && order.landed; }
    /** Whether it lands now, or has. Only for the recordings. */
    boolean comesDown() {
        var o = order;
        return config.ground && o != null && (o.landed || descent != null || sky.coming());
    }

    /** Someone wants it to fly, or plays. */
    void cancel() {
        if (order == null) return;
        order = null;
        forget();
        save();
    }

    /** In the middle of a landing it has to climb first. Otherwise it is only too low for the flight, and logs out for that. */
    void callOff() {
        boolean low = descent != null && !fly.offline() && Steady.gliding() && !nether();
        cancel();
        if (low) fly.climbAway();
    }

    private void save() { disk.replace(file, () -> gson.toJson(order != null || !takesOff ? order : takeOff())); }

    /** While it gets ready after a trip. When the proxy restarts meanwhile, it stands there and is looked after, and then tries again. */
    void takesOff(boolean on) {
        if (takesOff == on) return;
        takesOff = on;
        if (order == null) save();
    }

    private static Order takeOff() {
        var next = new Order();
        next.landed = next.fly = true;
        next.text = "Getting ready to take off";
        return next;
    }

    /** Another connection, or something new to do. Only the order stays. */
    void forget() {
        descent = null;
        builder = null;
        mine = null;
        sea = null;
        enough = 0;
        asked = false;
        stepOut = null;
        still = dressed = 0;
        winged = false;
        search.restart();
        sky.forget();
        cover = null;
        blocks.forget();
        eat.reset();
        fight.reset();
        sinceJoin = working = waitInPortal = waitFull = rested = resting = 0;
        sinceHurt = 1000;
        lastHealth = -1;
        lastExtra = 0;
        sinceTotem = 1000;
        // The walls stay where they are, whatever it does next there.
        if (nook == null || Math.hypot(nook.front().middleX() - x(), nook.front().middleZ() - z()) > NOOK_LEFT || !nether()) {
            nook = cell = null;
            walls = null;
            rose = false;
            sinceNook = 0;
        }
        lowers = null;
        soon = cannot = false;
        floorY = Double.NaN;
        searched = 0;
        lastX = Double.NaN;
        silent = 0;
    }

    // ---- each tick ----

    /** @return whether this tick is taken care of */
    boolean tick(boolean airborne) {
        if (!busy()) return false;
        if (!order.trip) count();
        boolean left = false;
        sinceSea = order.what == What.SEA && SeaUp.swims(this, Walk.at(this, x(), y(), z())) ? 0 : sinceSea + 1;
        if (order.landed && airborne && !BOT.isOnGround() && !swims() && room() > FALLEN && !close()) {
            order.landed = false; // the server went back in time
            left = sky.hangs(order.frame); // or it was pushed off, and the elytra has opened before that looked like a fall
        }
        if (left || falls() && !nether()) {
            order.landed = false;
            order.frame = null;
            builder = null;
            stepOut = null;
            sky.forget();
        }
        if (order.landed) {
            upThere();
            return foot(airborne);
        }
        // At once, or it would try to get back into the glide.
        if (airborne && !(BOT.isOnGround() && FlyModule.standing())) return down();
        fly.landed();
        sky.stood();
        order.landed = true;
        descent = null;
        upThere(); // before anything looks for level ground
        save();
        if (order.what == What.CHESTS) fly.say("On the ground. Now it makes obsidian out of its ender chests.");
        else if (!order.trip && order.low == null) fly.say(order.what == What.STAND ? "On the ground. It stays there until an order to fly, such as resume." : "On the ground. Now the portal.");
        return foot(true);
    }

    /** On a block in the air, the frame is the one that belongs to it, and the elytra stays on. */
    private void upThere() {
        if (order.what == What.PORTAL && order.frame == null && BOT.isOnGround()) order.frame = sky.frame(Walk.feet(this));
        if (sky.hangs(order.frame)) winged = true;
    }

    /** Once per tick while there is something to do. */
    void count() {
        sinceJoin++;
        silent++;
        burns.tick(BOT.isTouchingLava(), at(Walk.at(this, x(), y(), z())) == Kind.FIRE, body().burning());
        health();
        fireTicks();
        goldTicks();
    }

    /** Ticks for which its golden hearts last. */
    private int goldTicks() {
        var now = CACHE.getPlayerCache().getThePlayer().getPotionEffectMap().get(Effect.ABSORPTION);
        if (now != gold) {
            gold = now;
            goldEnds = now == null ? 0 : System.currentTimeMillis() + now.getDuration() * 50L;
        }
        return now == null ? 0 : (int) Math.clamp((goldEnds - System.currentTimeMillis()) / 50, 0, Integer.MAX_VALUE);
    }

    /** Ticks of fire resistance left. */
    int fireTicks() {
        var now = CACHE.getPlayerCache().getThePlayer().getPotionEffectMap().get(Effect.FIRE_RESISTANCE);
        if (now != fire) {
            fire = now;
            fireEnds = now == null ? 0 : now.getDuration() < 0 ? Long.MAX_VALUE : System.currentTimeMillis() + now.getDuration() * 50L;
        }
        return now == null ? 0 : (int) Math.clamp((fireEnds - System.currentTimeMillis()) / 50, 0, Integer.MAX_VALUE);
    }

    /** For the flight up, in which nothing else looks at the ground. */
    boolean tooLow() {
        var v = BOT.getVelocity();
        return World.getCurrentDimension().name().contains("overworld") && Ascent.tooLow(blocks, BOT.getX(), BOT.getY(), BOT.getZ(), v.getX(), v.getZ());
    }

    private double room() {
        Cell c = Site.surface(blocks, (int) Math.floor(BOT.getX()), (int) Math.floor(BOT.getZ()));
        return c == null ? 0 : BOT.getY() - c.y();
    }

    /** Whether something is right below, also when it only stands on the edge of that. The surface is only looked up now and then, and a new block in the air isn't in there yet. */
    private boolean close() {
        for (int i = 0; i < 4; i++) for (int down = 0; down <= FALLEN; down++) if (at(Cell.at(x() + (i < 2 ? -0.3 : 0.3), y() - 0.01 - down, z() + (i % 2 == 0 ? -0.3 : 0.3))).floor()) return true;
        return false;
    }

    private void health() {
        healthWait++;
        sinceTotem = fly.popped() ? 0 : sinceTotem + 1;
        if (BOT.isOnGround()) floorY = y();
        if (!healthKnown && healthWait < HEALTH_WAIT) return;
        float now = CACHE.getPlayerCache().getThePlayer().getHealth();
        // Golden hearts all go at once when their time is over. Otherwise something hit it.
        float extra = body().extra();
        sinceHurt = lastHealth > 0 && now < lastHealth || extra > 0 && extra < lastExtra ? 0 : sinceHurt + 1;
        lastHealth = now;
        lastExtra = extra;
        sinceApple++;
    }

    // ---- down ----

    private boolean down() {
        double x = BOT.getX(), y = BOT.getY(), z = BOT.getZ();
        if (descent == null && order.what == What.PORTAL && sky.wanted())
            return sky.coming() && (fly.hurt() || stranger()) || sky.overworld(sky.coming() || sinceJoin >= JOIN_WAIT && fit(config.skyByDay));
        if (descent == null && looksNoMore()) return false;
        if (descent == null) {
            if (Descent.isLow(blocks, x, y, z)) descent = Descent.low(blocks, x, y, z);
            else if (!look(x, y, z)) return false;
            if (descent == null) return false;
        }
        if (fly.hurt() || stranger()) return true;
        var step = descent.tick(blocks, x, y, z, false, mobs(), null);
        if (step == Descent.Step.UP) {
            String why = descent.why();
            fly.witness().happened(Moment.Kind.FAILED, "It didn't land, because " + why);
            descent = null;
            search.restart();
            boolean chests = order.what == What.CHESTS;
            boolean enough = ++order.spoiled >= SPOILED_MAX;
            String low = order.low;
            if (enough) order = null;
            if (enough && low != null) fly.keepsFlying();
            if (enough) fail(Work.FAILED, "there was no good place to land");
            save();
            fly.climbAway();
            if (low != null && !enough) fly.info("It didn't land, because {}", why);
            else fly.say((low == null ? "" : "It is running low, " + low + ". ") + "It didn't land, because " + why + (enough ? ". That was the third time, so it flies on." + (chests ? " " + noTrip("it couldn't land") : "") : ". It looks for another place."));
            return false;
        }
        var v = BOT.getVelocity();
        fly.glide(descent.look(x, y, z, v.getX(), v.getY(), v.getZ(), BOT.getYaw(), BOT.getPitch()));
        fly.doing("Landing, " + Math.round(Math.max(0, y - descent.site().y())) + " blocks above the ground");
        return true;
    }

    /** While it flies on as always. @return whether there is a place now */
    private boolean look(double x, double y, double z) {
        if (!Steady.gliding() || sinceJoin < JOIN_WAIT) return false;
        if (!Double.isNaN(lastX)) searched += Math.hypot(x - lastX, z - lastZ);
        lastX = x;
        lastZ = z;
        if (!fit(true)) return false;
        fly.doing("Looking for a place to land");
        if (searched > FAR_WITHOUT) {
            searched = 0;
            farWithout++;
            // Over an ocean that can go on for long.
            if (order.low == null || !order.told) fly.say((order.low == null ? "" : "It is running low, " + order.low + ". ") + "No good place to land for " + FAR_WITHOUT + " blocks. It keeps looking.");
            order.told = true;
        }
        var v = BOT.getVelocity();
        Cell site = search.look(blocks, x + v.getX() * 30, z + v.getZ() * 30, y, mobs(), c -> switch (order.what) {
            case PORTAL -> Frame.near(blocks, c, Frame.REACH) != null;
            case CHESTS -> ChestMine.room(blocks, c);
            default -> true;
        });
        // Without the rockets to get away again it comes down there, whatever it is like.
        if (site != null) descent = new Descent(site, order.low == null || Bag.count(Bag::rocket) >= Ascent.ROCKETS);
        return site != null;
    }

    /** Whether it is a good time to go down. */
    private boolean fit(boolean byDay) {
        var time = CACHE.getChunkCache().getWorldTimeData();
        if (byDay && (time == null || !Site.day(timeOfDay(), thunder()))) {
            fly.doing("Waiting for daylight before it lands");
            return false;
        }
        if (CACHE.getPlayerCache().getThePlayer().getHealth() < FIT) {
            fly.doing("Getting healthy before it lands");
            return false;
        }
        return true;
    }

    // ---- on foot ----

    /** In the last tick there were only those around that it can beat. */
    private boolean fightsBack;
    boolean fightsBack() { return fightsBack; }
    /** A totem in the hand, and nothing missing that it can wear beside the elytra. */
    private static boolean armed() {
        return Bag.totem(Bag.item(Bag.OFFHAND)) && Bag.item(Bag.HEAD) != null && Bag.worn() != null && Bag.item(Bag.LEGS) != null && Bag.item(Bag.FEET) != null;
    }
    static boolean shoots(Entity e) { return e instanceof EntityLiving l && (type(l) == Fight.Type.ARCHER || type(l) == Fight.Type.CROSSBOW); }

    private boolean foot(boolean airborne) {
        // Nothing is as bad there as staying: no eating, no fight, and no way out through a login under water.
        if (swims() && !BOT.isTouchingLava()) return inSea();
        boolean ready = ready();
        // A totem brings 40 seconds of fire resistance. In lava it gets out with that first, or it would come back in there.
        if (!BOT.isTouchingLava() && fly.totemOut()) {
            // What took it is still there when it comes back.
            if (order.trip) fly.tripWork().fled();
            return true;
        }
        if ((healthKnown || BOT.isTouchingLava()) && (order.what != What.SEA || BOT.isTouchingLava()) && getOut()) return true;
        if (stranger()) return true;
        boolean ground = !airborne && BOT.isOnGround(), calm = (builder == null || builder.calm()) && (mine == null || mine.calm()) && (tunnel == null || tunnel.calm()) && (sea == null || sea.calm());
        var body = body();
        fightsBack = false;
        boolean shelter = sheltered = shelter();
        List<Fight.Foe> foes = shelter ? List.of() : foes();
        boolean creeper = foes.stream().anyMatch(f -> f.type() == Fight.Type.CREEPER);
        out = inPortal() ? 0 : out + 1;
        if (!shelter && helps(foes)) return true;
        var stay = staying();
        // Each login beside those costs about 5 health, so it doesn't come back to them by itself. Into the portal beside it is quicker, unless they already hit it.
        var many = shelter || soon || stay == Danger.Stay.PORTAL && !body.hurting() ? List.<Fight.Foe>of() : Fight.tooHard(this, foes);
        if (!many.isEmpty()) {
            if (burrows(many, body.hurting())) return still("Closing the tunnel in against monsters");
            if (order.trip) fly.tripWork().fled();
            // With good health it may look once more when they have calmed down. After that it goes back through the portal.
            boolean well = healthKnown && body.health() + body.extra() >= WELL && Bag.count(Bag::totem) >= fly.totemLimit();
            return leave(names(many) + (many.size() > 1 ? " are" : " is") + " beside it" + beware(body), well && (inPortal() || tunnels() && !fly.tripWork().cornered()) ? MANY_MINUTES : 0, true);
        }
        // A single one that shoots from further off hits again and again, and can't be hit back.
        var shoots = body.hurting() && !shelter && !soon ? foes.stream().filter(f -> f.type() == Fight.Type.CROSSBOW || f.type() == Fight.Type.ARCHER).toList() : List.<Fight.Foe>of();
        if (!shoots.isEmpty() && burrows(shoots, true)) return still("Closing the tunnel in against monsters");
        // What it is low from is still beside it. After a totem, too: the next hit would only cost another one.
        Entity by = nether() && healthKnown && (!shelter || body.hurting()) && body.health() + body.extra() < Mauled.WELL ? hitter() : null;
        if (by != null) {
            if (order.trip) fly.tripWork().fled();
            return leave("a " + name(by) + " is beside it" + beware(body), 0, true);
        }
        if (shelter && waits() && shelled > SHELL_LONGEST) {
            if (order.trip) fly.tripWork().fled();
            return leave("monsters stand beside the portal and don't go away", MANY_MINUTES, true);
        }
        if (shelter && !walls.done()) {
            eat.reset();
            // That wasn't quick enough, and the next wall wouldn't be either.
            if (!retreat && fly.hits().all() != hitsThen) {
                if (burrow && retreats(foes(), Walk.feet(this), inTheWay())) return still("Back into the portal, because it is hit");
                fly.tripWork().fled();
                return leave("something went on hitting it while it closed itself in" + beware(body), MANY_MINUTES, true);
            }
            // The next hit comes sooner than the walls. Like this it can still come back by itself.
            if (body.hurting() && healthKnown && body.health() + body.extra() < 2 * Mauled.WELL && nook.walls().stream().filter(c -> !at(c).full()).count() > (retreat ? 0 : 1)
                && near().stream().filter(c -> Math.hypot(c.middleX() - x(), c.middleZ() - z()) < NOOK_SOON).count() > (retreat ? 0 : 1)) {
                fly.tripWork().fled();
                return leave((retreat ? "a monster hit it on the way back into the portal" : "several monsters stand at the portal already") + beware(body), MANY_MINUTES, true);
            }
            if (burrow && !Walk.middle(this, home)) {
                fly.doing("Closing the tunnel in against monsters");
                input(Walk.back(this, home), false);
                return true;
            }
            if (!nook.in(this, Walk.at(this, x(), y(), z()))) {
                fly.doing(retreat ? "Back into the portal, because monsters are near" : "Back into the portal, a hit pushed it out");
                // A hit has pushed it off that way, and straight on from there is the frame.
                if (retreat && toPortal != null && toPortal.state() == Tunnel.State.FAILED && BOT.isOnGround()) {
                    var in = Nook.in(this, Walk.feet(this), inTheWay(), REACH_BACK);
                    if (in != null) {
                        home = in.portal();
                        toPortal = new Tunnel(in.way(), config.groundPace);
                    }
                }
                input(retreat && toPortal != null && toPortal.state() == Tunnel.State.WORKING ? toPortal.tick(this, silent < ALIVE) : Walk.back(this, home), false);
                return true;
            }
            fly.doing(burrow ? "Closing the tunnel in against monsters" : "Closing the portal in against monsters");
            input(walls.tick(this), false);
            return true;
        }
        if (shelter && opens != null) {
            Act dig = at(opens).full() ? Cover.dig(this, opens) : null;
            if (dig == null) opens = null;
            else {
                eat.reset();
                fly.doing("Opening the closed portal to the step in front of it");
                input(dig, false);
                return true;
            }
        }
        if (soon) return still("Waiting for the world");
        // Right after a portal or a login neither the health nor the ground around is known.
        boolean early = sinceJoin < JOIN_WAIT && !body.hurting() && !creeper;
        var dare = stay == Danger.Stay.LAST ? Fight.Dare.ALL : order.trip && fly.tripWork().comesOut() ? Fight.Dare.CREEPERS : Fight.Dare.USUAL;
        // Not with the last totems, and not when it should leave after each one.
        boolean able = config.fightMonsters && (healthKnown ? eat.heals() || body.health() + body.extra() >= Fight.FIT : early) && Bag.count(Bag::totem) > Math.max(1, fly.totemLimit())
            && (early ? Fight.few(this, foes, dare) : Fight.able(this, foes, dare));
        fightsBack = able && healthKnown && armed() && Fight.swords(this, foes);
        // Into the portal beside it takes less time than a fight, but not less than a creeper.
        boolean fights = able && healthKnown && !eat.heals() && (stay != Danger.Stay.PORTAL || creeper || body.hurting()) && fight.wants(this, foes, dare);
        var next = Foot.next(new Foot.Now(body, Eat.carried(), monsters(able), order.what == What.STAND && !order.trip || order.what == What.SEA ? -1 : working, ready, stay,
            ground || BOT.isTouchingLava(), calm, harmed(), eat.eating(), nether(), config.logOutHealth, sinceApple, fireTicks(), fly.shaken(), eat.failed(), healthKnown, floorY - y() > OFF_THE_EDGE, sinceHurt, sinceTotem,
            fights, fights && Fight.settled(this, foes), fights ? Fight.hard(this, foes) : 0));
        if (next.what() == Foot.What.LEAVE) {
            // Archers stand beside it again when it comes back. The portal close by or a quick wall is better than that.
            if (next.mob() && next.minutes() > 0 && !shelter && !foes.isEmpty() && foes.stream().allMatch(f -> f.type() == Fight.Type.ARCHER || f.type() == Fight.Type.CROSSBOW)
                && burrows(foes, body.hurting())) return still("Closing the tunnel in against monsters");
            if (next.mob()) fly.info("Not fighting: {}", around(able, foes));
            if (next.mob() && order.trip) fly.tripWork().fled();
            if (next.mob() && next.minutes() > 0 && works() && !order.trip) order.fled = true;
            // As weak as now it would be when it comes back, and it isn't given the time to eat there.
            if (next.mob() && next.minutes() > 0 && healthKnown && body.health() + body.extra() <= WEAK) return leave(next.why() + beware(body), 0, true);
            return leave(next.why(), next.minutes(), next.mob());
        }
        if (next.what() == Foot.What.WAIT) return still("Waiting for the world");
        if (next.what() == Foot.What.FIGHT) {
            eat.reset();
            builder = null; // it may be pushed anywhere
            mine = null;
            if (tunnel != null) tunnel.again();
            input(fight.tick(this, foes, calm()), false);
            fly.doing("Fighting off " + (foes.size() == 1 ? "a monster" : foes.size() + " monsters"));
            return true;
        }
        if (order.low != null) return rests();
        if (next.what() == Foot.What.MEAL) {
            if (meal(next.meal())) return true;
            if (next.heals()) return still("Healing after a totem");
            if (fled() && sinceJoin < MENDS && body.health() < MENDED && hitter() == null) return still("Healing, because a monster was here");
            if (!ready) return still("Waiting for the world");
            if (World.getCurrentDimension().name().contains("overworld") && order.what != What.OUT && !winged && !leaving() && dress()) return still("Putting the chestplate on");
        }
        if (order.fled && ready && !fly.leaving()) {
            order.fled = false;
            save();
            if (order.what == What.CHESTS) return gaveUp("a monster came while it mined its ender chests");
            // Mobs don't go away while nobody is there. It isn't left in the nether, because nothing flies there without a trip.
            if (!nether() && (order.frame == null || !order.frame.lit(this))) {
                fly.say("A monster came while it built the portal, so it gives that up and flies on. Once more, at the next good place: pilot portal" + (order.through ? " through" : ""));
                cancel();
                fly.takeOffAfterTrip();
                return still("Getting ready to take off");
            }
        }
        if (order.what == What.PORTAL) return hold && order.trip ? held() : portal();
        if (order.what == What.CHESTS) return mine();
        if (!order.trip) return standing();
        if (order.what == What.OUT) return outside(order.text) || higher() || done();
        if (order.what == What.BACK) return opensWall() || outside(order.text) || again();
        if (order.what == What.OPEN) return opening();
        if (order.what == What.UP) return builder == null && outside(order.text) || up();
        if (order.what == What.SEA) return inPortal() && outside(order.text) || sea();
        if (order.what == What.TUNNEL && jumps) {
            if (BOT.isOnGround()) comeBack(homeward);
            return still(order.text);
        }
        if (order.what == What.TUNNEL) return outside(order.text) || digging();
        return still(order.text != null ? order.text : "On the ground. It takes off when you start or resume it");
    }

    /** It landed because it ran low. Out as soon as it stands, and when someone has put more in its bag, on with what it did. */
    private boolean rests() {
        boolean stands = BOT.isOnGround() && FlyModule.standing() && !BOT.isTouchingWater();
        rested = stands ? rested + 1 : 0;
        resting++;
        if (rested < RESTS && resting < RESTS_LONGEST || sinceJoin < FlyModule.BAG_KNOWN) return still("Running low, so it logs out here");
        String low = fly.shortOf(true);
        if (low == null) {
            cancel();
            fly.takeOffAfterTrip();
            return still("Getting ready to take off");
        }
        boolean before = order.landedLow;
        order.landedLow = true;
        return leave((before ? "it is still running low, " : "it was running low, ") + low + (before ? "" : ", so it landed first") + (stands ? ". It stands on the ground" : ". It is in the water")
            + " in the overworld, and its task is kept. Join the account and put more in its bag, and then start it", 0);
    }
    private int rested, resting;
    /** Ticks it stands first, and the longest it waits for that, such as in water. */
    private static final int RESTS = 30, RESTS_LONGEST = 600;

    private boolean held() {
        interrupted();
        if (stepOut == null && inPortal()) {
            Cell out = Arrival.aside(this, Walk.at(this, x(), y(), z()));
            if (out != null) stepOut = new StepOut(out);
        }
        return stepOut != null && !stepOut.done() ? outside("Stepping out of the portal to wait") : still("Paused, waiting on the ground");
    }

    /** Without a trip it doesn't stay in a portal, because that would carry it away. */
    private boolean standing() {
        if (order.dimension == null) order.dimension = World.getCurrentDimension().name();
        if (!World.getCurrentDimension().name().equals(order.dimension)) {
            if (order.what == What.OUT) fly.say("The portal took it along before it got out. It stays there. Back again: pilot portal through");
            order.what = What.STAND;
            order.dimension = World.getCurrentDimension().name();
            order.fly = false;
            order.text = null;
            save();
        }
        if (order.what == What.OUT && !outside("Stepping out of the portal")) {
            order.what = What.STAND;
            save();
        } else if (order.what == What.OUT) return true;
        if (work != Work.FAILED && !nether() && inPortal() && (order.at = Arrival.aside(this, Walk.at(this, x(), y(), z()))) != null) {
            order.what = What.OUT;
            stepOut = null;
            work = Work.BUSY;
            save();
            return outside("Stepping out of the portal");
        }
        if (!order.fly || work == Work.FAILED) return still(order.text != null ? order.text : "On the ground. It takes off when you start or resume it");
        cancel();
        fly.takeOffAfterTrip();
        return still("Getting ready to take off");
    }

    /** @return whether it is still on the way there */
    private boolean outside(String text) {
        if (work != Work.BUSY) return still(text);
        if (lower()) return true;
        // With a portal to go back into it doesn't stand beside lava that comes.
        if (stepOut == null) stepOut = new StepOut(order.at, order.trip && order.what == What.OUT && lit());
        if (stepOut.done()) return false;
        input(stepOut.tick(this), false);
        fly.doing(text);
        if (stepOut.failed()) finished(Work.FAILED, "It couldn't get out of the portal");
        return true;
    }

    /** @return whether it is still on the way through its own wall */
    private boolean opensWall() {
        if (tunnel == null || tunnel.state() != Tunnel.State.WORKING) return false;
        fly.doing(order.text);
        input(tunnel.tick(this, silent < ALIVE), false);
        return true;
    }

    private boolean done() {
        work = Work.DONE;
        return still(order.text);
    }

    private static final String FLOODS = "The portal went out, and what is beside it runs in";

    private boolean again() {
        Cell feet = Walk.at(this, x(), y(), z());
        order.frame = Frame.burning(this, feet, REACH_BACK);
        if (order.frame == null) order.frame = Frame.out(this, feet, REACH_BACK); // and lights it again
        order.what = What.PORTAL;
        stepOut = null;
        builder = null;
        save();
        if (order.frame != null && order.frame.floods(this)) return finished(Work.FAILED, FLOODS);
        return order.frame == null ? finished(Work.FAILED, "The portal behind it is gone") : portal();
    }

    private boolean opening() {
        working++;
        if (wayOut == null) wayOut = new WayOut(config.groundPace);
        input(wayOut.tick(this), false);
        fly.doing(order.text);
        return switch (wayOut.state()) {
            case WORKING -> true;
            case FAILED -> finished(Work.FAILED, wayOut.why());
            case DONE -> finished(Work.DONE, "There is a way out of the portal.");
        };
    }

    // ---- monsters where it came out ----

    /** Built once at each place, when some are in the same cave. */
    private Nook nook;
    /** It is about to try, or it can't for now. */
    private boolean soon, cannot;
    private static final int MANY_MINUTES = 5;
    private volatile Cover walls;
    private int sinceNook;
    private boolean rose, lined;
    private List<Cell> wayThere = List.of();
    private static final int NOOK_FROM = 5, NOOK_EVERY = 5, NOOK_LONGEST = 120, NOOK_SOON = 4, NOOK_NEAR = 24;

    /** It is about to close itself in. What it sees from there is different after that. */
    boolean closes() { return walls != null && !walls.done() || waits(); }

    /** Only the portal is closed in, and there is no way out of that yet. */
    private boolean waits() { return walls != null && nook != null && (nook.shell(this) || opens != null); }

    /** Its own block in front of the step, once that is closed in as well. */
    private Cell opens;
    /** What it was before that. It stays in there as long as the step can't be closed in. */
    private Nook alone;
    private int shelled;
    /** Where it stood in the portal. A hit pushes it about a block away from there. */
    private Cell home;
    private static final double PUSHED = 2.5;

    /** Whether it can step back in, and go on there. */
    private boolean pushed() { return home != null && Math.hypot(home.middleX() - x(), home.middleZ() - z()) < (retreat ? REACH_BACK + 1 : PUSHED) && Math.abs(y() - home.y()) < 1.5 && (burrow || at(home) == Kind.PORTAL); }
    private static final int SHELL_LONGEST = 600, SHELL_LOOK = 10;

    /** When one side is free, the step there gets its walls first, and then the block in between goes. */
    private void widen() {
        if (shelled % SHELL_LOOK != 0) return;
        Cell feet = Walk.at(this, x(), y(), z());
        var own = new java.util.HashSet<>(nook.walls());
        Blocks open = new Blocks() {
            @Override public Kind at(int x, int y, int z) { return own.contains(new Cell(x, y, z)) ? Kind.AIR : GroundWork.this.at(x, y, z); }
            @Override public int top(int x, int z) { return GroundWork.this.top(x, z); }
        };
        var there = inTheWay();
        var next = Nook.of(open, feet, there);
        if (next == null || next.shell(this) || next.blocked(this, there) || blocksLeft() < next.walls().stream().filter(c -> !at(c).full()).count()) return;
        fly.info("There is room on one side now, so it closes the step there in after {} s", shelled / 20);
        opens = next.front().add(0, 1, 0);
        alone = nook;
        nook = next;
        walls = wall(next);
        again = 0;
    }

    /** The step isn't closed in, but the portal behind the block in between still is. @return whether that is so */
    private boolean backAlone() {
        if (opens == null || !alone.closed(this) || !alone.in(this, Walk.at(this, x(), y(), z()))) return false;
        nook = alone;
        walls = wall(alone); // done at once, there is nothing to put
        opens = null;
        again = 0;
        return true;
    }

    private List<Cell> inTheWay() {
        var all = new ArrayList<Cell>();
        for (var e : CACHE.getEntityCache().getEntities().values()) if (fierce(e) && Math.hypot(e.getX() - x(), e.getZ() - z()) < NOOK_NEAR) all.addAll(Nook.stands(e.getX(), e.getY(), e.getZ()));
        return all;
    }

    /** Those that would come. */
    private List<Cell> near() {
        var from = new ArrayList<Cell>();
        for (var e : CACHE.getEntityCache().getEntities().values()) if (fierce(e) && Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y()) < NOOK_NEAR) from.add(Cell.at(e.getX(), e.getY() + 0.5, e.getZ()));
        return from;
    }

    /** Blocks that aren't needed for the next portal. */
    private int blocksLeft() {
        int each = Frame.PIECES + (config.skyPortal ? SkyBase.FILLER : 4);
        return Math.min(has(Stuff.FILLER), Bag.count(stuff(Stuff.OBSIDIAN)) + Bag.count(GroundWork::filler) - each);
    }

    /** Those that walk don't get at it now, also while it goes up from there and sees them. From those that shoot it is away sooner by going on. */
    private boolean sheltered;

    boolean closed() { return walls != null && walls.done(); }

    private Cover wall(Nook n) {
        sinceNook = 0;
        hitsThen = fly.hits().all();
        return new Cover(n.walls(), Stuff.FILLER, n.walls().size(), config.groundPace, config.skyPace);
    }
    /** What it was before the walls along the tunnel, while those are missing. */
    private Nook cell;
    private int again;
    /** Down from up there. */
    private Builder lowers;
    private static final int NOOK_LEFT = 8;
    private static final int WALLS = 6;

    private boolean landThere(Cell feet) {
        for (int dx = -1; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (at(feet.add(dx, 0, dz)) == Kind.UNKNOWN) return false;
        return true;
    }

    /** In a tunnel, closed in where it stands. There it eats, and the trip looks for another way from there. */
    private boolean burrow, told;
    private int burrows, landing;
    /** All walls of those. */
    private final Set<Cell> shut = new java.util.HashSet<>();
    /** How often something had hit it when it began to close itself in. */
    private int hitsThen;
    private static final int BURROWS = 4, QUICK_WALLS = 2, FEW_WALLS = 3, BURROW_WALLS = 6, TUNNEL_WALLS = 4, PLAIN = 16, LANDING = 20;

    private boolean tunnels() { return order.trip && nether() && !inPortal() && (order.what == What.TUNNEL || fly.tripWork().digs()); }

    /** What is at the end of a tunnel has mostly only seen it so far. @param hit whether it has hit it, @return whether it closes itself in against that */
    private boolean burrows(List<Fight.Foe> many, boolean hit) {
        if (!tunnels()) return false;
        if (home != null && Math.hypot(home.middleX() - x(), home.middleZ() - z()) > Trip.APART) burrows = 0;
        if (burrows >= BURROWS) return false;
        // In the middle of a step down.
        if (!BOT.isOnGround()) return ++landing < LANDING;
        landing = 0;
        Cell feet = Walk.feet(this);
        var there = inTheWay();
        if (retreats(many, feet, there)) return true;
        var next = Nook.here(this, feet, there);
        var first = next.toward(many.getFirst().x(), many.getFirst().z());
        // Under fire only when the wall toward that one stands within a second, and no second time.
        if (hit && (first.size() > QUICK_WALLS || next.walls().size() > FEW_WALLS || burrows > 0)) return false;
        if (next.walls().size() > BURROW_WALLS || blocksLeft() < next.walls().size() || Bag.count(GroundWork::filler) - next.walls().size() < PLAIN || next.blocked(this, there)) return false;
        // On its block in the air they would only keep it from digging, and there is nothing to put them against.
        if (fly.tripWork().perched() && next.walls().size() > TUNNEL_WALLS) return false;
        burrows++;
        if (burrows == 1) shut.clear();
        shut.addAll(next.walls());
        if (burrows == 1) fly.say(near(many) + "so it closes the tunnel and looks for another way");
        fly.info("Closing the tunnel in against {} monsters with {} blocks", many.size(), next.walls().size());
        nook = next.first(first);
        walls = wall(nook);
        cell = null;
        opens = null;
        home = feet;
        rose = false;
        lined = true;
        told = order.what != What.TUNNEL; // a new one isn't that one
        again = 0;
        burrow = true;
        retreat = false;
        fly.tripWork().closedIn();
        return true;
    }

    private static String near(List<Fight.Foe> many) {
        String who = names(many);
        return who.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + who.substring(1) + (many.size() > 1 ? " are" : " is") + " near, ";
    }

    /** Back in the portal it came through, or on the way there, so that it takes it along. */
    private boolean retreat;
    /** Ticks outside of it. Only after some of those a portal takes it again. */
    private int out;
    private static final int OUT = 15, RETREATS = 200;
    private Tunnel toPortal;

    /** Right beside the portal that is the better place, and its own walls out here would only stand in the way there. */
    private boolean retreats(List<Fight.Foe> many, Cell feet, List<Cell> there) {
        var in = Nook.in(this, feet, there, REACH_BACK);
        if (in == null) return false;
        if (out < OUT) return true;
        var next = Nook.alone(this, in.portal(), there);
        if (blocksLeft() < next.walls().size()) return false;
        burrows++;
        fly.say(near(many) + "so it goes back into the portal and closes that");
        nook = next;
        walls = wall(next);
        cell = null;
        opens = null;
        home = in.portal();
        rose = lined = burrow = false;
        again = shelled = 0;
        retreat = true;
        toPortal = in.way().way().size() > 1 ? new Tunnel(in.way(), config.groundPace) : null;
        fly.tripWork().turnsBack();
        return true;
    }

    /** Whether that step goes through a block it has closed itself in with. */
    boolean walled(Cell from, Cell to) { return burrow && nook != null && nook.through(from, to); }

    /** Whether it is closed in against those that walk, or about to be. */
    private boolean shelter() {
        if (nook == null) {
            soon = false;
            if (!order.trip || !nether() || !inPortal() || !fly.tripWork().arrives()) return false;
            // Whoever stands there already waits as little as it does. The first ticks belong to this.
            Cell feet = Walk.at(this, x(), y(), z());
            soon = sinceJoin < NOOK_FROM && sinceHurt > 0 && !landThere(feet);
            if (soon || cannot && sinceNook++ % NOOK_EVERY != 0) return false;
            var from = near();
            if (from.isEmpty()) return false;
            var there = inTheWay();
            var next = Nook.of(this, feet, there);
            // Once those four are there it takes the step in as well, in peace.
            if (next != null && from.stream().anyMatch(c -> Math.hypot(c.middleX() - x(), c.middleZ() - z()) < NOOK_SOON)) next = Nook.alone(this, feet, there);
            if (next == null || blocksLeft() < next.walls().size() || !Room.shares(this, feet, from)) {
                soon = next == null && !cannot && sinceJoin < JOIN_WAIT && sinceHurt > 0 && !landThere(feet);
                cannot = !soon;
                return false;
            }
            nook = next;
            walls = wall(next);
            opens = null;
            home = feet;
            burrow = retreat = false;
            shelled = 0;
            fly.info("Closing the portal in against {} monsters with {} blocks", from.size(), next.walls().size());
        }
        if (walls == null) return false;
        boolean inside = CACHE.getEntityCache().getEntities().values().stream().anyMatch(e -> fierce(e) && Math.abs(e.getY() - nook.front().y()) < 3 && nook.in(this, Cell.at(e.getX(), e.getY() + 0.5, e.getZ())));
        // With one of them in there it has to fight.
        if (inside || !walls.done() && (++sinceNook > NOOK_LONGEST || !nook.in(this, Walk.at(this, x(), y(), z())) && !pushed())) {
            if (backAlone()) return true;
            fly.info("Not closed in after {} blocks: {}", walls.blocks(), inside ? "one of them is in there" : sinceNook > NOOK_LONGEST ? "it took too long" : "it isn't in there any more");
            walls = null;
            return false;
        }
        if (walls.done() && !rose && !nook.closed(this)) {
            boolean digs = cell == null && lined;
            // One of them stood where the block belongs.
            if ((!digs || burrow && (!told || order.what != What.TUNNEL)) && !(burrow && fly.hits().any()) && ++again < WALLS) walls = wall(nook);
            else if (backAlone()) return true;
            else if (cell != null && cell.closed(this)) {
                nook = cell;
                cell = null;
                walls = wall(nook);
                if (order.what == What.TUNNEL) finished(Work.FAILED, "They stand where the walls of the way out belong");
            } else {
                fly.info("Not closed in any more, {} of {} blocks are there", nook.walls().stream().filter(c -> at(c).full()).count(), nook.walls().size());
                walls = null;
            }
        } else if (walls.done() && cell != null) cell = null;
        if (waits()) shelled++;
        // That portal is about to take it along.
        if (walls != null && walls.done() && nook.shell(this) && nook.closed(this) && !(retreat && shelled < RETREATS)) widen();
        return walls != null && (nook.in(this, Walk.at(this, x(), y(), z())) || !walls.done() && pushed());
    }

    /** Closed in under a roof that is too low for going up. It would take off against its own walls. */
    boolean low() { return closed() && nook.up(this) == 0; }

    /** From up there back down into the closed step, for whatever begins there. @return whether it is on its way */
    private boolean lower() {
        if (nook == null || !rose || stepOut != null || order.at == null || order.at.y() > nook.front().y()) return false;
        if (lowers == null) {
            if (!nook.on(Walk.at(this, x(), y(), z()))) return false;
            lowers = nook.down(config.groundPace);
        }
        fly.doing("Digging itself down again to the portal");
        input(lowers.tick(this, silent < ALIVE), false);
        if (lowers.state() == Builder.State.WORKING) return true;
        lowers = null;
        rose = false;
        return false;
    }

    /** From the closed step up to where those that walk don't reach it, and then it takes off. @return whether it is on its way */
    private boolean higher() {
        if (nook == null || !nook.front().equals(order.at) || rose && builder == null) return false;
        if (builder == null) {
            int up = nook.up(this);
            if (up == 0) return false;
            rose = true;
            builder = nook.pillar(up, config.groundPace);
        }
        fly.doing("Building itself up out of reach of the monsters");
        input(builder.tick(this, silent < ALIVE), false);
        if (builder.state() == Builder.State.WORKING) return true;
        builder = null;
        return false;
    }

    private boolean up() {
        working++;
        if (builder == null) {
            // What the pickaxe has left is for the portals first.
            if (!pickaxe()) return finished(Work.FAILED, "The pickaxe has too little left for digging up");
            builder = new Builder(new DigUp(fly::runway), config.groundPace);
            from = y();
        }
        fly.doing("Digging up out of a cave, " + Math.round(y() - from) + " blocks so far");
        input(builder.tick(this, silent < ALIVE), false);
        return switch (builder.state()) {
            case WORKING -> true;
            case FAILED -> finished(Work.FAILED, "It can't dig up: " + builder.why() + ".");
            case DONE -> finished(Work.DONE, "It is out of the cave.");
        };
    }

    private boolean sea() {
        if (sea == null) {
            if (!pickaxe()) return finished(Work.FAILED, "The pickaxe has too little left for digging up");
            sea = new SeaUp(order.at, fly::runway, config.groundPace);
        }
        // Once, closed in right below the water. After that the hands are needed for digging.
        if (!sea.opens()) fed = false;
        else if (!fed) {
            if (!worse() && golden(body(), "Eating an enchanted apple before it goes into the sea")) return true;
            fed = true;
        }
        // What it waits for down there, because it can't be seen from outside.
        if (sea.ticks() % 100 == 0) fly.info("{}: block click {} of {} answered, breath {}, light {}, health known {}, foe {}, on the ground {}", sea.doing().isEmpty() ? "Under the sea" : sea.doing(), answered, sequence(), breath(), lightForSea(), healthKnown, swimmers(), onGround());
        input(sea.tick(this, silent < ALIVE, new SeaUp.Now(breath(), lightForSea(), healthKnown && body().health() >= MENDED, swimmers(), flees || healthKnown && body().health() < FLEES, hearts())), false);
        fly.doing(sea.doing());
        if (sea.dark()) return leave("it got dark above the sea, and it is closed in below that", Danger.untilDay(Math.abs(timeOfDay()), thunder()));
        return switch (sea.state()) {
            case WORKING -> true;
            // At the surface it can breathe when it comes back.
            case FAILED -> swims() ? leave(sea.why() + ". It is in the water", 0) : finished(Work.FAILED, sea.why());
            case DONE -> finished(Work.DONE, "It is up at the surface of the sea.");
        };
    }
    /** In the water. Hurt badly it goes to the nearest air and leaves there, or at once when it wouldn't live that long: the breath stands still meanwhile. */
    private boolean inSea() {
        var body = body();
        float health = healthKnown ? body.health() + body.extra() : FULL;
        flees |= sinceTotem < HURT_TICKS || health < FLEES && sinceHurt < HURT_TICKS;
        boolean dies = health <= DIES && sinceHurt < HURT_TICKS, air = at(Cell.at(x(), eye(), z())) != Kind.WATER;
        if (!dies && !(flees && air)) return sea();
        flees = false;
        return fly.totemOut() || leave("something hurt it badly in the sea" + beware(body), SEA_MINUTES, true);
    }
    private boolean flees;
    private static final int FLEES = 8, DIES = 5, SEA_MINUTES = 5;
    private static final int SEA_LIGHT = 1200, SWIMMERS = 24, PRICKS = 6, BREATH = 300;
    private static final Set<EntityType> SWIM = EnumSet.of(EntityType.DROWNED, EntityType.GUARDIAN, EntityType.ELDER_GUARDIAN);

    /** From below the floor until it is up in the air it takes a minute, not as long as building a portal. */
    private boolean lightForSea() { return !Site.dusk(timeOfDay(), thunder()) && !Site.dusk(Math.abs(timeOfDay()) + SEA_LIGHT, false); }

    private static int breath() {
        Integer left = CACHE.getPlayerCache().getThePlayer().getMetadataValue(1, MetadataTypes.INT, Integer.class);
        return left == null ? BREATH : left;
    }

    private boolean fed;
    private SeaUp.Hearts hearts() {
        if (!healthKnown || worse()) return SeaUp.Hearts.NONE;
        return body().extra() >= GOLD / 2 ? SeaUp.Hearts.HAS : !swims() && Eat.carried().enchanted() > GOLD_KEPT ? SeaUp.Hearts.CAN : SeaUp.Hearts.NONE;
    }
    /** Guardians hit from far away, and the elder ones make digging very slow. Extra hearts aren't enough there. */
    private boolean worse() {
        return fatigued() || CACHE.getEntityCache().getEntities().values().stream().anyMatch(e -> e.getEntityType() != EntityType.DROWNED && SWIM.contains(e.getEntityType())
            && Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y()) < tooNear(e));
    }
    /** What an elder guardian does. */
    private static boolean fatigued() { return CACHE.getPlayerCache().getThePlayer().getPotionEffectMap().containsKey(Effect.MINING_FATIGUE); }

    private boolean swimmers() {
        return fatigued()
            || CACHE.getEntityCache().getEntities().values().stream().anyMatch(e -> Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y()) < tooNear(e));
    }
    /** What swims in a cave below the closed step doesn't get into the sea. */
    private double tooNear(Entity e) {
        if (e.getEntityType() == EntityType.PUFFERFISH) return PRICKS;
        if (!SWIM.contains(e.getEntityType()) || !swims() && e.getY() < y() - PRICKS) return 0;
        // One without a trident has to come close, and that takes it longer than the way up.
        var hand = ((EntityLiving) e).getEquipment().get(EquipmentSlot.MAIN_HAND);
        return e.getEntityType() == EntityType.DROWNED && (hand == null || hand.getId() != ItemRegistry.TRIDENT.id()) ? SWIMMERS / 2 : SWIMMERS;
    }

    private boolean digging() {
        if (tunnel == null) return finished(Work.FAILED, "It doesn't know the way any more");
        working++;
        // Close to the portal that is the way out. Further off it goes on, and whoever looks after monsters does so here, too.
        if (tunnel.gone() < REACH_BACK && !tunnel.leadsBack() && seen().stream().filter(m -> !fly.tripWork().perched() || m.y() > y() - BELOW || NetherWings.shoots(m.x(), m.z())).anyMatch(m -> Math.hypot(Math.hypot(m.x() - x(), m.z() - z()), m.y() - y()) < COMPANY)) return finished(Work.FAILED, "Something dangerous came near while it was digging");
        if (nook != null && rose && nook.on(Walk.at(this, x(), y(), z()))) return finished(Work.FAILED, "It stands up on its own blocks");
        if (burrow && !told && closed()) {
            told = true;
            if (!tunnel.leadsBack() || homeward == null) return finished(Work.FAILED, "Monsters are at the end of it, so it has closed that");
            // On the way back it only looks for another way there, and leaves at the latest when it has closed itself in too often.
            comeBack(homeward);
            return still("Going back to the portal");
        }
        if (burrow) lined = true;
        if (walls != null && !lined && !tunnel.leadsBack()) {
            lined = true;
            var next = nook.along(this, wayThere);
            if (next == null) fly.info("From {} through {}", nook.front(), wayThere);
            if (next == null) return finished(Work.FAILED, "The way there leads through the open, with monsters outside");
            cell = nook;
            nook = next;
            walls = wall(next);
            again = 0;
            return still("Closing the first steps in against monsters");
        }
        fly.doing(tunnel.leadsBack() ? order.text : "Digging to where there is room to fly");
        input(tunnel.tick(this, silent < ALIVE), false);
        return switch (tunnel.state()) {
            case WORKING -> true;
            case FAILED -> finished(Work.FAILED, "It can't dig there: " + tunnel.why());
            case DONE -> finished(Work.DONE, "It has dug to where there is room to fly.");
        };
    }

    /** Something else needs the hands for a while. */
    private void interrupted() {
        if (builder != null) builder.again();
        if (mine != null) mine.again();
        if (tunnel != null) tunnel.again();
        if (sea != null) sea.again();
    }

    private static boolean nether() { return World.getCurrentDimension().name().contains("nether"); }

    private void fail(Work how, String reason) {
        work = how;
        why = reason;
    }

    /** Out of lava, fire or water comes before everything else, also before eating: every tick in there costs more than an apple gives. */
    private boolean getOut() {
        if (!Walk.inTrouble(this)) {
            getting = soaked = 0;
            dry = null;
            return false;
        }
        if (BOT.isTouchingLava()) return lava();
        Act out = ++getting > GET_OUT ? null : Walk.out(this);
        if (out == null) return leave("it couldn't get out of water, lava or fire. It is still beside it or in it, so be ready to get out at once before you start it or join", 0);
        if (eat.eating()) sinceApple = 1000; // that one was never finished
        eat.reset();
        interrupted();
        // On a platform the only way out may be over the edge.
        input(sky.hangs(order.frame) ? new Act(out.yaw(), out.pitch(), out.forward(), false, true, null) : out, false);
        fly.doing("Getting out of water, lava or fire");
        return true;
    }

    /** Ticks in lava without having got out of it. */
    int soaked() { return soaked; }
    private WayOut dry;

    /** Onto a dry block first, before anything else. In deep lava an enchanted apple on the way up, and then to the shore. */
    private boolean lava() {
        interrupted();
        // Eating takes longer than getting out.
        Act step = ++soaked > DASH ? null : Walk.out(this);
        if (step == null && soaked <= DASH && BOT.isOnGround() && has(Stuff.FILLER) > 0) {
            if (dry == null) dry = new WayOut(config.groundPace);
            step = dry.tick(this);
            if (dry.state() != WayOut.State.WORKING) step = null;
        }
        if (step != null) {
            if (eat.eating()) sinceApple = 1000;
            eat.reset();
            input(step, false);
            fly.doing("Getting out of lava");
            return true;
        }
        var body = body();
        if (Care.leavesInLava(body, Eat.carried(), Bag.count(Bag::totem) > 0)) return leave("it was dying in lava and had nothing left against it", 0);
        var want = body.fireproof() ? Care.Do.NOTHING : Care.choose(body, Eat.carried(), config.logOutHealth, sinceApple);
        if (want == Care.Do.OUT) want = Care.Do.NOTHING;
        fly.doing("Getting out of lava");
        // Nobody can click in the inventory while moving.
        if (want != Care.Do.NOTHING && !eat.eating() && moving && !Eat.atHand(want)) {
            input(Act.look(BOT.getYaw(), BOT.getPitch()), false);
            return true;
        }
        boolean click = eat.tick(want);
        if (eat.heals()) sinceApple = 0;
        // Up meanwhile, but not forward: Zenith is slowed down by eating at another moment than the server thinks.
        Act out = eat.eating() ? new Act(BOT.getYaw(), BOT.getPitch(), false, true, false, null) : Walk.out(this);
        input(out != null ? out : swim.tick(this), click);
        return true;
    }

    private boolean meal(Care.Do want) {
        if (moving && !eat.eating() && want != Care.Do.NOTHING) return still("Stopping to eat");
        boolean was = eat.eating(), click = eat.tick(want);
        if (!was && !eat.eating()) return false;
        // Not for one that it only wants, or it would wait for the next as if it had eaten it.
        if (eat.heals()) sinceApple = 0;
        interrupted();
        input(Act.look(BOT.getYaw(), BOT.getPitch()), click);
        fly.doing("Eating");
        return true;
    }

    private Care.Body body() {
        var me = CACHE.getPlayerCache().getThePlayer();
        Float extra = me.getMetadataValue(15, MetadataTypes.FLOAT, Float.class);
        Byte flags = me.getMetadataValue(0, MetadataTypes.BYTE, Byte.class);
        return new Care.Body(me.getHealth(), extra == null ? 0 : extra, me.getFood(), flags != null && (flags & 1) != 0, BOT.isTouchingLava(), !BOT.isOnGround(),
            sinceHurt < HURT_TICKS, me.getPotionEffectMap().containsKey(Effect.FIRE_RESISTANCE), burns.takes());
    }

    /** Fire and effects stay with the account when it logs out. With something near, that is the danger. */
    private boolean harmed() {
        var effects = CACHE.getPlayerCache().getThePlayer().getPotionEffectMap();
        var body = body();
        return (body.burning() && !body.fireproof() || effects.containsKey(Effect.WITHER) || effects.containsKey(Effect.POISON))
            && !provoked() && mobs().stream().noneMatch(m -> { double d = Math.hypot(Math.hypot(m.x() - x(), m.z() - z()), m.y() - y()); return d < NEAR || d < Danger.SHOOTS && visible(m.x(), m.y() + 1.4, m.z()); });
    }

    /** Those who only hit back count when they are close enough for that. */
    private boolean provoked() {
        return CACHE.getEntityCache().getEntities().values().stream().anyMatch(e -> (e.getEntityType() == EntityType.ENDERMAN || e.getEntityType() == EntityType.ZOMBIFIED_PIGLIN)
            && Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y()) < CLOSE);
    }

    /** It is gone through the portal in a few seconds, and needs the elytra there. Changing twice would take longer than building. */
    private boolean leaving() { return order.what == What.PORTAL && order.through && config.portalPace > 0 && (builder == null || builder.quick()); }

    /** The chestplate, once it stands still. */
    private boolean dress() {
        var v = BOT.getVelocity();
        still = Math.hypot(v.getX(), v.getZ()) < 0.003 ? still + 1 : 0;
        if (still < STAND_STILL || dressed >= DRESS_TRIES || Bag.chestplate(Bag.worn())) return false;
        still = 0;
        dressed++;
        int slot = Bag.fetch(Bag::chestplate);
        if (slot < 0 || slot == Bag.OFFHAND) return false;
        Bag.changeWorn(slot);
        return true;
    }

    /** @return whether there is still hope of getting one on */
    private boolean wings() {
        if (dressed >= DRESS_TRIES * WINGS_EVERY) return false;
        if (moving || dressed++ % WINGS_EVERY != 0) return true;
        int best = -1;
        for (int i = 9; i <= Bag.OFFHAND; i++) if (fly.good(Bag.item(i)) && (best < 0 || Bag.left(Bag.item(i)) > Bag.left(Bag.item(best)))) best = i;
        if (best < 0) return false;
        Bag.changeWorn(best);
        return true;
    }

    private boolean still(String text) {
        if (order != null && order.what == What.STAND && ready() && !waits() && shut()) {
            Act dig = Cover.open(this);
            if (dig != null) {
                fly.doing("Digging out of the portal it closed in");
                input(dig, false);
                return true;
            }
        }
        fly.doing(text);
        // Also so that AntiAFK doesn't walk it around.
        input(Act.look(BOT.getYaw() + (++stir % STIR == 0 ? (stir / STIR % 2 == 0 ? 15 : -15) : 0), Math.max(DOWN, BOT.getPitch())), false);
        return true;
    }

    /** Ticks. Then there really is none. */
    private static final int LOOKS = 40;
    private int looks;

    private boolean portal() {
        working++;
        if (stepOut != null && !stepOut.done()) return outside("Stepping out of the portal and in again");
        if (stepOut != null) {
            stepOut = null;
            builder = null;
        }
        if (!World.getCurrentDimension().name().equals(order.dimension)) return finished(Work.DONE, "It went through the portal and stands on the other side.");
        if (builder == null) {
            Cell feet = Walk.at(this, x(), y(), z());
            if (order.frame != null && order.frame.left(this, feet)) order.frame = null; // the server went back in time, or something pushed it far away
            if (order.frame == null) {
                if (order.through) order.frame = Frame.burning(this, feet, REACH_BACK);
                if (order.frame == null && order.through && nether()) order.frame = Frame.there(this, feet, REACH_THERE);
                if (order.frame == null) order.frame = Frame.near(this, feet, Frame.REACH);
                // A hit can have thrown it into the air, and from up there it finds no place that it could walk to.
                if (order.frame == null && ++looks < LOOKS) return still("Looking for a place for the portal");
                looks = 0;
                if (order.frame == null) fly.info("No place: height {}, on ground {}, in {} on {}, right here {}", y() - Math.floor(y()), BOT.isOnGround(), at(feet), at(feet.x(), feet.y() - 1, feet.z()), Frame.whyNot(this, feet));
                if (order.frame == null) return finished(Work.FAILED, "There is no level place for a portal here.");
                save();
            }
            String missing = order.frame.lit(this) ? null : Builder.missing(this, order.frame);
            if (missing != null) return finished(Work.NEVER, "The portal can't be built. " + missing + ".");
            Act act = sky.base(order.frame, silent < ALIVE);
            if (sky.wrong() != null) return finished(Work.FAILED, "The bottom of the portal isn't finished: " + sky.wrong() + ".");
            if (act != null && !sky.quiet()) return finished(Work.FAILED, "Something that shoots came into sight.");
            if (act != null) {
                fly.doing("Building the bottom of a portal in the air");
                input(act, false);
                return true;
            }
            builder = new Builder(order.frame, order.through, config.groundPace, sky.hangs(order.frame) ? sky.pace() : config.portalPace);
        }
        if (order.through && order.frame.floods(this)) return finished(Work.FAILED, FLOODS);
        String shot = order.frame.lit(this) ? null : shot();
        if (shot != null) return finished(Work.FAILED, shot);
        if (config.coverPortals && nether() && order.through && watched && builder.lights() && !order.frame.lit(this)) {
            // The quick way lights it from in front, but it is closed in from inside.
            if (builder.quick()) {
                builder = new Builder(order.frame, true, config.groundPace, 0);
                return true;
            }
            if (cover == null) cover = new Cover(order.frame, Math.min(Cover.CELLS, toSpare()), config.groundPace, config.skyPace);
            if (!cover.done()) {
                fly.doing("Closing the portal in against ghasts");
                input(cover.tick(this), false);
                return true;
            }
        }
        if (order.through && later > 0 && builder.lights() && sky.hangs(order.frame) && !sky.enough(later)) return finished(Work.NEVER, "There aren't enough blocks left for the way out.");
        // Before it lights it, and before it walks into one that burns already.
        boolean inside = at(Walk.at(this, x(), y(), z())) == Kind.PORTAL;
        if (order.through && (builder.lights() || !inside && builder.calm() && BOT.isOnGround() && order.frame.lit(this)) && precaution()) return true;
        if (order.through && inside && !fly.good(Bag.worn()) && wings()) return still("Putting the elytra on in the portal");
        fly.doing("Building a portal, " + order.frame.done(this) + " of 10 obsidian");
        int before = builder.took();
        boolean quick = builder.quick();
        input(builder.tick(this, silent < ALIVE), false);
        if (quick && !builder.quick()) {
            if (sky.hangs(order.frame)) sky.slow(order.frame);
            if (!sky.hangs(order.frame) || sky.pace() == 0) fly.info("No blocks in the air here, so it builds the portal with corners and steps");
        }
        if (quick && !builder.quick() && sky.hangs(order.frame)) {
            builder = null;
            return true;
        }
        if (before < 0 && builder.took() >= 0) fly.info("The portal burns {} ticks after its first block", builder.took());
        return switch (builder.state()) {
            case WORKING -> true;
            case FAILED -> {
                if (!sky.retry(order.frame)) yield finished(Work.FAILED, "The portal isn't finished: " + builder.why() + ".");
                builder = null;
                yield true;
            }
            case DONE -> {
                if (!order.through) yield finished(Work.DONE, "The portal is lit.");
                if (!order.frame.lit(this)) {
                    // A fireball has put it out. So it lights it again.
                    builder = null;
                    waitInPortal = 0;
                    yield true;
                }
                // The server may have put it back beside it in the last step.
                beside = !inside && BOT.isOnGround() ? beside + 1 : 0;
                if (beside > BESIDE) {
                    beside = 0;
                    builder = null;
                    yield true;
                }
                fly.doing("Waiting in the portal");
                if (++waitInPortal % CARRIED == 0) {
                    order.at = Arrival.aside(this, Walk.at(this, x(), y(), z()));
                    if (order.at != null) stepOut = new StepOut(order.at);
                }
                yield waitInPortal > PORTAL_WAIT ? finished(Work.FAILED, "The portal didn't take it to the other side.") : true;
            }
        };
    }

    /** What makes this a bad place because of what shoots there, or null. */
    private String shot() {
        boolean hangs = sky.hangs(order.frame);
        if (!hangs && !nether()) return null;
        boolean quiet = sky.quiet();
        watched |= !quiet;
        if (quiet) return null;
        if (sky.wither()) return "A wither is in sight.";
        // With the frame complete it is through sooner than it is somewhere else.
        if (order.frame.done(this) == Frame.PIECES) return null;
        if (sinceHurt < HURT_TICKS) return "A ghast shoots at it.";
        if (!config.coverPortals) return null;
        return order.frame.done(this) == 0 ? "A ghast is near." : sky.fireball() ? "A ghast shoots at it." : null;
    }

    /** Hard blocks that no portal needs, with one more portal kept for a bad exit. */
    private int toSpare() {
        int each = Frame.PIECES + (config.skyPortal ? SkyBase.FILLER : 4);
        return Math.min(has(Stuff.HARD), Bag.count(stuff(Stuff.OBSIDIAN)) + Bag.count(GroundWork::filler) - Math.max(1, later) * each);
    }

    /** Whether it has come back into a portal that it closed in. */
    boolean shut() { return waits() || config.coverPortals && nether() && Cover.shut(this, Walk.at(this, x(), y(), z())); }

    /** Once it burns, it is in the other world four seconds later, and that may be next to lava. */
    private boolean precaution() {
        String missing = order.trip ? fly.tripWork().missing() : null;
        if (missing != null) return finished(Work.NEVER, "Something is missing for the nether by now: " + missing);
        var body = body();
        var what = Care.before(body, Eat.carried());
        if (what != Care.Do.NOTHING && meal(what)) return true;
        if (!Eat.atHand(Care.Do.ENCHANTED) && Eat.carried().enchanted() > 0) {
            if (!moving) Eat.fetch(Care.Do.ENCHANTED);
            return still("Getting ready for the other side");
        }
        // The other side may be a platform in the air, and with the chestplate on it would only fall.
        if (!fly.good(Bag.worn())) {
            if (!winged) {
                winged = true;
                dressed = 0;
            }
            if (wings()) return still("Putting the elytra on before it goes through");
            if (!nether()) return finished(Work.NEVER, "It can't put a good elytra on to go through");
        }
        winged = true;
        boolean totem = Bag.totem(Bag.item(Bag.OFFHAND));
        if ((!totem || body.health() < FULL) && ++waitFull < FULL_WAIT) return still("Getting healthy before it goes through");
        // On the way out of the nether there is nothing better than going on.
        if ((!totem || body.health() < FIT) && !nether()) return finished(Work.NEVER, totem ? "It isn't healthy enough to go through" : "It needs a totem in the other hand to go through");
        return golden(body, "Eating an enchanted apple before it goes through");
    }

    /** Extra hearts for what is on the other side, as the very last thing, because they last two minutes. Going in comes first when something is at it. */
    private boolean golden(Care.Body body, String doing) {
        if (Eat.carried().enchanted() <= GOLD_KEPT || body.extra() >= GOLD && goldTicks() > GOLD_LASTS || sinceApple < GOLD_NEWS || eat.failed() > 1) return false;
        if (fly.hits().any() || hitter() != null || !sky.quiet()) return false;
        if (!meal(Care.Do.ENCHANTED) && !eat.rests()) return false;
        fly.doing(doing);
        return true;
    }
    /** Enchanted apples that are left for emergencies. */
    private static final int GOLD_KEPT = 8;
    /** With so much extra health for so many ticks it doesn't need another one. */
    private static final int GOLD = 8, GOLD_LASTS = 400;
    /** Ticks after an apple in which the server tells what it did. */
    private static final int GOLD_NEWS = 100;

    /** It stays where it is, and is still looked after. */
    private boolean finished(Work how, String text) {
        if (how != Work.DONE) fly.witness().happened(Moment.Kind.FAILED, text);
        if (order.trip && how != Work.DONE) fly.info("Didn't work: {}", text);
        order.what = What.STAND;
        order.text = null;
        builder = null;
        stepOut = null;
        fail(how, text.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + (text.endsWith(".") ? text.substring(1, text.length() - 1) : text.substring(1)));
        save();
        if (!order.trip) fly.say(text);
        else if (how != Work.DONE) fly.info("It didn't work here: {}", text);
        return still(text);
    }

    /** The game's rule for it, with twice the room. It begins at once, but only comes after about five ticks. */
    @Override public boolean stares(float yaw, float pitch) {
        double p = Math.toRadians(pitch), t = Math.toRadians(yaw), lx = -Math.sin(t) * Math.cos(p), ly = -Math.sin(p), lz = Math.cos(t) * Math.cos(p);
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (e.getEntityType() != EntityType.ENDERMAN || !(e instanceof EntityLiving l) || angry(l)) continue;
            double dx = e.getX() - x(), dy = e.getY() + ENDERMAN_EYES - eye(), dz = e.getZ() - z(), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < STARES && (dx * lx + dy * ly + dz * lz) / d > 1 - 0.05 / d && visible(e.getX(), e.getY() + ENDERMAN_EYES, e.getZ())) return true;
        }
        return false;
    }

    /** The same, but down for two ticks when it has looked into its eyes for two. That often it looks whether someone still does. */
    private Act aside(Act a) {
        staring = stares(BOT.getYaw(), BOT.getPitch()) ? staring + 1 : 0;
        if (staring >= 2) aside = 2;
        if (aside == 0 || a.dig() != null) return a;
        aside--;
        return new Act(a.yaw(), stares(a.yaw(), DOWN) ? 2 * DOWN : DOWN, a.forward(), a.jump(), a.sneak(), null);
    }

    private void input(Act wanted, boolean use) {
        Act a = aside(wanted);
        moving = a.forward() || a.jump() || a.sneak();
        // The short way round, like someone with a mouse.
        float yaw = Angles.yaw(BOT.getYaw() + FlyModule.wrap(a.yaw() - BOT.getYaw()), BOT.getYaw()), pitch = Math.abs(a.pitch()) >= 90 ? a.pitch() : Angles.pitch(a.pitch());
        if (Math.abs(yaw - BOT.getYaw()) < 0.01f) yaw = BOT.getYaw();
        if (Math.abs(pitch - BOT.getPitch()) < 0.01f) pitch = BOT.getPitch();
        var in = Input.builder().pressingForward(a.forward()).jumping(a.jump()).sneaking(a.sneak()).rightClick(use).hand(Hand.MAIN_HAND);
        if (a.dig() == null) in.clickTarget(ClickTarget.None.INSTANCE);
        else in.leftClick(true).clickTarget(new ClickTarget.BlockPosition(a.dig().x(), a.dig().y(), a.dig().z()));
        INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY).yaw(yaw).pitch(pitch).input(in.build()).build());
    }

    // ---- danger ----

    private long timeOfDay() {
        var t = CACHE.getChunkCache().getWorldTimeData();
        return t == null ? 0 : t.getDayTime();
    }

    private static boolean thunder() { return CACHE.getChunkCache().isRaining() && CACHE.getChunkCache().getThunderStrength() > 0.5f; }

    private boolean stranger() { return fly.strangerOut(Math.max(STRANGER, config.strangerBlocks)); }

    /** What came for it. For endermen, piglins and hoglins the server tells whether they are after someone. */
    static boolean angry(EntityLiving e) {
        Byte flags = e.getMetadataValue(15, MetadataTypes.BYTE, Byte.class);
        return flags != null && (flags & 4) != 0;
    }

    /** Piglins do nothing to someone with gold on. */
    private static boolean golden() {
        for (int slot = 5; slot <= 8; slot++) if (Bag.item(slot) != null && name(Bag.item(slot)).startsWith("golden_")) return true;
        return false;
    }

    /** Those it can hit back at. */
    private static Fight.Type type(EntityLiving e) {
        return switch (e.getEntityType()) {
            case ENDERMAN -> angry(e) ? Fight.Type.ENDERMAN : null;
            // Grown ones always come, but it takes them a moment until the server says so.
            case HOGLIN -> !e.isBaby() ? Fight.Type.HARD : null;
            case PIGLIN -> {
                var hand = e.getEquipment().get(EquipmentSlot.MAIN_HAND);
                yield !angry(e) && golden() || e.isBaby() ? null : hand != null && hand.getId() == ItemRegistry.CROSSBOW.id() ? Fight.Type.CROSSBOW : Fight.Type.PIGLIN;
            }
            case PIGLIN_BRUTE -> !e.isBaby() ? Fight.Type.BRUTE : null;
            case WITHER_SKELETON -> Fight.Type.HARD;
            // Each hit throws it back before it goes off. A charged one is too much.
            case CREEPER -> Boolean.TRUE.equals(e.getMetadataValue(17, MetadataTypes.BOOLEAN, Boolean.class)) ? null : Fight.Type.CREEPER;
            case ZOMBIE, HUSK, ZOMBIE_VILLAGER, SPIDER, CAVE_SPIDER, SILVERFISH, ENDERMITE -> Fight.Type.USUAL;
            case SKELETON, STRAY, BOGGED, BLAZE -> Fight.Type.ARCHER;
            default -> null;
        };
    }

    /** Where someone at the screen would see it, on its way to where the server has it. An anti-cheat counts from there too. */
    private static Fight.Foe foe(EntityLiving e, Fight.Type type) {
        var size = e.dimensions();
        return new Fight.Foe(e.getEntityId(), type, e.getX(), e.getY(), e.getZ(), size.getX(), size.getY());
    }

    /** Whether it can do nothing from down there, as when it digs itself up out of a cave. Going on brings it further away. */
    private boolean below(Entity e) { return STAY_BELOW.contains(e.getEntityType()) && y() - e.getY() >= TOO_HIGH; }

    /** Those that hurt a lot and come running, and piglins with crossbows. */
    private static boolean fierce(Entity e) {
        return FIERCE.contains(e.getEntityType()) && monster(e) && e instanceof EntityLiving l && l.isAlive() && !l.isBaby();
    }
    private static final Set<EntityType> FIERCE = EnumSet.of(EntityType.PIGLIN, EntityType.PIGLIN_BRUTE, EntityType.HOGLIN, EntityType.ZOGLIN, EntityType.WITHER_SKELETON, EntityType.ENDERMAN, EntityType.ZOMBIFIED_PIGLIN);

    /** Whether some of them are in the same cave, also round a corner. It flies through all of that when it is narrow. */
    boolean sharesCave(Cell from) {
        var all = new ArrayList<Cell>();
        for (var e : CACHE.getEntityCache().getEntities().values()) if (fierce(e) && !below(e)) all.add(Cell.at(e.getX(), e.getY() + 0.5, e.getZ()));
        return Room.shares(this, from, all);
    }

    /** The one that is nearest and can hit it where it is now, or null. */
    Entity hitter() {
        Entity best = null;
        double near = Double.POSITIVE_INFINITY;
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (!fierce(e)) continue;
            double d = Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y());
            var hand = ((EntityLiving) e).getEquipment().get(EquipmentSlot.MAIN_HAND);
            double reach = hand != null && hand.getId() == ItemRegistry.CROSSBOW.id() ? 2 * Mauled.REACH : Mauled.REACH;
            if (d >= Math.min(near, reach) || d > FOE_NEAR && !visible(e.getX(), e.getY() + 1.4, e.getZ())) continue;
            near = d;
            best = e;
        }
        return best;
    }

    private List<Fight.Foe> foes() {
        var all = new ArrayList<Fight.Foe>();
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (!(e instanceof EntityLiving l) || !l.isAlive()) continue;
            var type = type(l);
            if (type == null || below(e)) continue;
            double d = Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y());
            // Behind a block, a near one is there again in a moment.
            if (d < FOE_NEAR && !(walls != null && walls.done()) || d < SEES && visible(e.getX(), e.getY() + 1.4, e.getZ())) all.add(foe(l, type));
        }
        return all;
    }

    /** For the log: what is near, how far, and what speaks against fighting. */
    private String around(boolean able, List<Fight.Foe> foes) {
        var all = new ArrayList<String>();
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            double d = Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y());
            if (e instanceof EntityLiving l && d < SEES && (monster(e) || type(l) != null)) all.add(String.format(java.util.Locale.ROOT, "%s%s%s at %.1f", l.isBaby() ? "small " : "", type(l) == null ? "other " : "", e.getEntityType().name().toLowerCase(java.util.Locale.ROOT), d));
        }
        return (all.isEmpty() ? "nothing near" : String.join(", ", all)) + (able ? "" : ". Health " + (healthKnown ? body().health() + body().extra() : "unknown") + ", " + Bag.count(Bag::totem) + " totems, "
            + (has(Stuff.SWORD) == 0 ? "no sword" : Fight.able(this, foes) ? "room for it" : "too many or no room for it"));
    }

    static String name(Entity e) { return e.getEntityType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '); }

    private String beware(Care.Body body) { return (healthKnown ? ", and it has about " + Math.round(body.health() + body.extra()) + " health" : "") + ". Whoever joins there should eat an apple or leave at once"; }

    /** Such as "an angry enderman and 2 hoglins". */
    private static String names(List<Fight.Foe> foes) {
        var all = new java.util.TreeMap<String, Integer>();
        for (var f : foes) {
            var e = CACHE.getEntityCache().get(f.id());
            if (e != null) all.merge((f.type() == Fight.Type.ENDERMAN ? "angry " : "") + e.getEntityType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), 1, Integer::sum);
        }
        return all.entrySet().stream().map(e -> e.getValue() == 1 ? (e.getKey().startsWith("a") ? "an " : "a ") + e.getKey() : e.getValue() + " " + (e.getKey().endsWith("man") ? e.getKey().replace("man", "men") : e.getKey() + "s"))
            .collect(java.util.stream.Collectors.joining(" and "));
    }

    /** Those no hit may touch. */
    private List<Fight.Foe> calm() {
        var all = new ArrayList<Fight.Foe>();
        for (var e : CACHE.getEntityCache().getEntities().values())
            if (e instanceof EntityLiving l && e != CACHE.getPlayerCache().getThePlayer() && CALM.contains(e.getEntityType()) && type(l) == null) all.add(foe(l, null));
        return all;
    }

    @Override public void hit(int id) {
        Bag.send(new ServerboundInteractPacket(id, InteractAction.ATTACK, false));
        Bag.send(new ServerboundSwingPacket(Hand.MAIN_HAND));
    }

    /** Endermen and zombified piglins only when they are after someone, and piglins too while it wears gold. */
    static boolean monster(Entity e) {
        var t = e.getEntityType();
        if (t == EntityType.PIGLIN && golden()) return e instanceof EntityLiving l && angry(l);
        return t == EntityType.CREEPER || ARCHERS.contains(t) || MONSTERS.contains(t) || (t == EntityType.ENDERMAN || t == EntityType.ZOMBIFIED_PIGLIN) && e instanceof EntityLiving l && angry(l);
    }

    private Danger.Stay staying() {
        boolean cornered = order.trip ? fly.tripWork().cornered() : order.mobs >= Trip.MOBS;
        if (cornered) return Danger.Stay.LAST;
        if (!(order.trip ? fly.tripWork().back() : order.fled)) return Danger.Stay.NEW;
        return order.trip && lit() ? Danger.Stay.PORTAL : Danger.Stay.BACK;
    }

    /** Whether a portal burns right beside it. */
    private boolean lit() { return Frame.burning(this, Walk.at(this, x(), y(), z()), REACH_BACK) != null; }

    /** @param able it can hit back, so those are no reason to leave */
    private Danger.Seen monsters(boolean able) {
        double creeper = Double.POSITIVE_INFINITY, archer = creeper, other = creeper, wither = creeper;
        int archers = 0;
        boolean blows = false, bow = false;
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            boolean shoots = ARCHERS.contains(e.getEntityType());
            if (e.getEntityType() == EntityType.WITHER) {
                double far = Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y());
                // It breaks what is in between.
                if (far < Danger.WITHER || visible(e.getX(), e.getY() + 2, e.getZ())) wither = Math.min(wither, far);
            }
            if (!monster(e) || below(e) || sheltered && (shoots || fierce(e)) || able && !shoots && e instanceof EntityLiving l && type(l) != null) continue;
            double d = Math.hypot(Math.hypot(e.getX() - x(), e.getZ() - z()), e.getY() - y());
            if (d > SEES || !visible(e.getX(), e.getY() + 1.4, e.getZ())) continue;
            if (e.getEntityType() == EntityType.CREEPER) {
                creeper = Math.min(creeper, d);
                blows |= d < CLOSE + 1 && e instanceof EntityLiving l && l.getMetadataValue(16, MetadataTypes.INT, Integer.class) instanceof Integer way && way > 0;
            } else if (shoots) {
                archer = Math.min(archer, d);
                archers++;
                bow |= BOWS.contains(e.getEntityType());
            }
            else other = Math.min(other, d);
        }
        var body = body();
        // What one with a bow does heals again while it works, and golden hearts take it first.
        if ((able && archers == 1 && bow || body.extra() > 0) && body.health() + body.extra() >= WELL) archer = Double.POSITIVE_INFINITY;
        // Nothing gets up to a platform in the air, also in the dark. In a cave it is always dark, and beside a portal it is gone before that matters.
        boolean sky = World.getCurrentDimension().name().contains("overworld") && !shaft() && (config.skyByDay || !this.sky.hangs(order.frame))
            && blocks.top((int) Math.floor(x()), (int) Math.floor(z())) <= y() + ROOF && !(order.trip && lit());
        return new Danger.Seen(creeper, archer, other, wither, blows, body.hurting(), silent, timeOfDay(), thunder(), sky);
    }

    /** In the rock, on its way up out of a cave. Only from there on does the dark matter, and coming back it would be in the same place. */
    private boolean shaft() {
        if (order.what != What.UP) return false;
        Cell feet = Walk.at(this, x(), y(), z());
        for (int up = 0; up < 2; up++) for (int d = -1; d <= 1; d += 2) if (!full(feet, d, up, 0) || !full(feet, 0, up, d)) return false;
        return full(feet, 0, 2, 0) || full(feet, 0, 3, 0);
    }
    private boolean full(Cell from, int dx, int dy, int dz) { return blocks.at(from.add(dx, dy, dz)).full(); }

    boolean visible(double x, double y, double z) { return visible(x(), eye(), z(), x, y, z); }

    /** Fewer look through between two blocks that touch at a corner. */
    private static final int LOOKS_PER_BLOCK = 10;
    private boolean visible(double fromX, double fromY, double fromZ, double x, double y, double z) {
        double dx = x - fromX, dy = y - fromY, dz = z - fromZ;
        int steps = (int) Math.ceil(LOOKS_PER_BLOCK * Math.sqrt(dx * dx + dy * dy + dz * dz));
        for (int i = 1; i < steps; i++) if (blocks.at(Cell.at(fromX + dx * i / steps, fromY + dy * i / steps, fromZ + dz * i / steps)).full()) return false;
        return true;
    }

    /** For the choice of a place in the nether. */
    static List<Choice.Near> dangers() {
        var all = new ArrayList<Choice.Near>();
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            var t = e.getEntityType();
            var what = t == EntityType.WITHER ? Choice.Mob.WITHER : t == EntityType.GHAST ? Choice.Mob.GHAST : t == EntityType.BLAZE ? Choice.Mob.BLAZE
                : t == EntityType.ENDERMAN && monster(e) ? Choice.Mob.ANGRY
                // One look into the eyes of an enderman is enough.
                : t == EntityType.ENDERMAN || monster(e) ? Choice.Mob.OTHER : null;
            if (what != null) all.add(new Choice.Near(what, e.getX(), e.getY(), e.getZ()));
        }
        return all;
    }

    /** From its eyes to those of someone who builds there. */
    boolean sees(Choice.Near m, Cell place) { return visible(place.middleX(), place.y() + 1.6, place.middleZ(), m.x(), m.y() + (m.what() == Choice.Mob.GHAST ? 2.6 : 1.4), m.z()); }

    /** With nothing left to do on the ground, or after too many times, someone has to look first. */
    /** Something has hit it too hard. What did that is still there when it comes back. */
    boolean struck(String why, int minutes) {
        if (order.trip) fly.tripWork().fled();
        else if (minutes > 0 && works()) order.fled = true;
        return leave(why + beware(body()), minutes, true);
    }

    /** Hurt beside a monster after such a login: whether the portal is right there, or there is something to eat against the first hit. */
    boolean helpsItself() {
        var c = Eat.carried();
        return inPortal() || c.enchanted() + c.apples() > 0 || besidePortal();
    }
    private boolean besidePortal() {
        var in = Nook.in(this, Walk.feet(this), inTheWay(), REACH_BACK);
        return in != null && in.way().way().size() <= TWO_STEPS;
    }
    private static final int TWO_STEPS = 3; // with the one it stands on

    /** Into the portal, or an apple before the first hit. @return whether it does one of those */
    private boolean helps(List<Fight.Foe> foes) {
        var body = body();
        if (!healthKnown || !fled() || sinceJoin >= FlyModule.AT_ONCE || body.health() + body.extra() >= FlyModule.WEAK || body.health() + body.extra() <= FlyModule.COMES_BACK || inPortal() || hitter() == null) return false;
        if (!foes.isEmpty() && order.trip && nether() && besidePortal() && retreats(foes, Walk.feet(this), inTheWay())) return still("Back into the portal, because monsters are still there");
        return meal(Eat.carried().enchanted() > 0 ? Care.Do.ENCHANTED : Eat.carried().apples() > 0 ? Care.Do.APPLE : Care.Do.NOTHING);
    }

    /** It does more than standing there, so it doesn't just go on when a monster made it leave. */
    private boolean works() { return order.what == What.PORTAL || order.what == What.CHESTS; }

    /** Whether it had to leave here because of a monster, and has joined again. */
    boolean fled() { return order != null && (order.trip ? fly.tripWork().cameFled() : order.fled); }

    private boolean leave(String why, int minutes) { return leave(why, minutes, false); }
    private boolean leave(String why, int minutes, boolean mob) {
        if (fly.leaving()) return true; // counted once, although some ticks still come
        boolean comesBack = minutes > 0 && (order.trip ? fly.tripWork().leaves(mob) : order.what != What.STAND && ++order.outs <= OUTS_MAX);
        if (comesBack && mob && !order.trip) order.mobs++;
        save();
        boolean last = comesBack && mob && (order.trip ? fly.tripWork().cornered() : order.mobs >= Trip.MOBS);
        fly.out(last ? why + " again. From now on it fights them here or gets away, and logs out only when its health is low, after a totem or for a player" : why, comesBack ? minutes : 0);
        return true;
    }

    /** The ones that see it. */
    List<Site.Thing> seen() { return mobs().stream().filter(m -> visible(m.x(), m.y() + 1.4, m.z())).toList(); }

    private static List<Site.Thing> mobs() {
        var all = new ArrayList<Site.Thing>();
        for (var e : CACHE.getEntityCache().getEntities().values()) if (monster(e)) all.add(new Site.Thing(e.getX(), e.getY(), e.getZ()));
        return all;
    }

    // ---- the game, for the work ----

    @Override public Kind at(int x, int y, int z) { return blocks.at(x, y, z); }
    @Override public int top(int x, int z) { return blocks.top(x, z); }
    @Override public boolean taken(Cell c) {
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (!(e instanceof EntityLiving l) || !l.isAlive() || e == CACHE.getPlayerCache().getThePlayer()) continue;
            double r = l.dimensions().getX() / 2;
            if (e.getX() + r > c.x() && e.getX() - r < c.x() + 1 && e.getZ() + r > c.z() && e.getZ() - r < c.z() + 1 && e.getY() + l.dimensions().getY() > c.y() && e.getY() < c.y() + 1) return true;
        }
        return false;
    }
    @Override public double x() { return BOT.getX(); }
    @Override public double y() { return BOT.getY(); }
    @Override public double z() { return BOT.getZ(); }
    @Override public double vx() { return BOT.getVelocity().getX(); }
    @Override public double vz() { return BOT.getVelocity().getZ(); }
    @Override public double vy() { return BOT.getVelocity().getY(); }
    @Override public boolean gliding() { return Steady.gliding(); }
    @Override public int answerTicks() { return Glider.pingTicks(); }
    /** In the air only the key for the elytra counts, not what was pressed on the ground. */
    void letGo() { moving = !fly.mayClick(); }
    @Override public float yaw() { return BOT.getYaw(); }
    @Override public float pitch() { return BOT.getPitch(); }
    @Override public double eye() { return BOT.getEyeY(); }
    @Override public boolean onGround() { return BOT.isOnGround(); }
    @Override public int has(Stuff what) { return Bag.count(stuff(what)) + (what == Stuff.FILLER || what == Stuff.HARD ? spare() : 0); }

    static boolean filler(ItemStack s) { return s != null && Filler.is(name(s)); }

    /** Obsidian that no portal needs any more. */
    private int spare() {
        // Too little for a frame is only good for the way back to the first portal.
        int obsidian = Bag.count(stuff(Stuff.OBSIDIAN));
        if (obsidian < Frame.PIECES && fly.tripWork().goesHome()) return obsidian;
        boolean builds = order != null && order.what == What.PORTAL;
        int here = Frame.PIECES - (order == null || order.frame == null ? 0 : order.frame.done(this));
        // Closing something in is no reason to use up what the next portal stands on.
        if (!builds) here += Math.max(0, SkyBase.FILLER - Bag.count(GroundWork::filler));
        return Math.max(0, Bag.count(stuff(Stuff.OBSIDIAN)) - here - later * Frame.PIECES);
    }

    static Predicate<ItemStack> stuff(Stuff what) {
        return s -> s != null && switch (what) {
            case OBSIDIAN -> s.getId() == ItemRegistry.OBSIDIAN.id();
            case FILLER -> filler(s);
            case HARD -> Filler.hard(name(s));
            case CHEST -> s.getId() == ItemRegistry.ENDER_CHEST.id();
            case PLAIN_PICKAXE -> stuff(Stuff.PICKAXE).test(s) && !silk(s);
            case LIGHTER -> s.getId() == ItemRegistry.FLINT_AND_STEEL.id();
            case SWORD -> name(s).endsWith("_sword") && Bag.left(s) > SOMETHING_LEFT;
            case PICKAXE -> (s.getId() == ItemRegistry.DIAMOND_PICKAXE.id() || s.getId() == ItemRegistry.NETHERITE_PICKAXE.id()) && Bag.left(s) > SOMETHING_LEFT;
        };
    }

    private static boolean silk(ItemStack s) {
        var all = Bag.component(s, DataComponentTypes.ENCHANTMENTS);
        return all != null && all.getEnchantments().keySet().stream().anyMatch(id -> EnchantmentRegistry.REGISTRY.get(id) == null || EnchantmentRegistry.REGISTRY.get(id).name().equals("silk_touch"));
    }

    @Override public boolean enderChest(Cell c) {
        Block b = World.getBlock(c.x(), c.y(), c.z());
        return b != null && b.name().equals("ender_chest");
    }
    @Override public int fits() { return Bag.fits(stuff(Stuff.OBSIDIAN)); }
    @Override public List<double[]> obsidian() {
        var all = new ArrayList<double[]>();
        for (var e : CACHE.getEntityCache().getEntities().values())
            if (e.getEntityType() == EntityType.ITEM && e.getMetadataValue(8, MetadataTypes.ITEM, ItemStack.class) instanceof ItemStack s && stuff(Stuff.OBSIDIAN).test(s)) all.add(new double[]{e.getX(), e.getY(), e.getZ()});
        return all;
    }
    @Override public boolean window() { return CACHE.getPlayerCache().getInventoryCache().getOpenContainerId() != 0; }
    @Override public void closeWindow() {
        int id = CACHE.getPlayerCache().getInventoryCache().getOpenContainerId();
        Bag.send(new ServerboundContainerClosePacket(id));
        CACHE.getPlayerCache().getInventoryCache().closeContainer(id);
    }

    /** What it has dug up counts as soon as it is in the bag. */
    private Predicate<ItemStack> bestFiller() {
        int best = Filler.NONE;
        for (int i = 9; i < Bag.OFFHAND; i++) if (Bag.item(i) != null) best = Math.min(best, Filler.rank(name(Bag.item(i))));
        if (best == Filler.NONE) return stuff(spare() > 0 ? Stuff.OBSIDIAN : Stuff.FILLER);
        int rank = best;
        return s -> s != null && Filler.rank(name(s)) == rank;
    }

    private static String name(ItemStack s) {
        var item = ItemRegistry.REGISTRY.get(s.getId());
        return item == null ? "" : item.name();
    }

    @Override public boolean hold(Stuff what) {
        if (what == null) return true;
        var want = what == Stuff.FILLER ? bestFiller() : stuff(what == Stuff.HARD && Bag.count(stuff(what)) == 0 && spare() > 0 ? Stuff.OBSIDIAN : what);
        if (want.test(Bag.item(Bag.held()))) return true;
        if (moving) return false;
        int slot = Bag.fetchHand(want);
        if (slot >= 0) Bag.select(slot);
        return false;
    }

    @Override public double[] middle(Cell c) {
        var boxes = World.getBlockState(c.x(), c.y(), c.z()).getLocalizedInteractionBoxes();
        if (boxes.isEmpty()) return Sky.super.middle(c);
        var b = boxes.getFirst();
        return new double[]{(b.minX() + b.maxX()) / 2, (b.minY() + b.maxY()) / 2, (b.minZ() + b.maxZ()) / 2};
    }

    @Override public void click(Reach.Spot spot, Cell put, Kind as) {
        int sequence;
        Cell on = spot.on();
        String name = name(Bag.item(Bag.held()));
        try (var prediction = CACHE.getChunkCache().getBlockStatePredictionHandler().startPredicting()) {
            sequence = prediction.currentSequence();
            // Like the game: it stands on what it puts at once, and takes it back if the server says so.
            if (put != null) CACHE.getChunkCache().updateBlock(put.x(), put.y(), put.z(), name.equals("ender_chest") ? dry(block(name)) : block(name).minStateId());
        }
        Bag.send(new ServerboundUseItemOnPacket(on.x(), on.y(), on.z(), Direction.VALUES[spot.side().ordinal()], Hand.MAIN_HAND,
            (float) (spot.x() - on.x()), (float) (spot.y() - on.y()), (float) (spot.z() - on.z()), false, false, sequence));
        Bag.send(new ServerboundSwingPacket(Hand.MAIN_HAND));
    }

    /** The first state of an ender chest is one under water. */
    private static int dry(Block b) {
        for (int s = b.minStateId(); s <= b.maxStateId(); s++) if (BLOCK_DATA.getFluidState(s) == null) return s;
        return b.minStateId();
    }

    private static Block block(String name) {
        Block b = BlockRegistry.REGISTRY.get(name);
        return b == null ? BlockRegistry.OBSIDIAN : b;
    }

    @Override public int sequence() { return CACHE.getChunkCache().getBlockStatePredictionHandler().currentSequence(); }
    @Override public boolean answered(int sequence) { return answered >= sequence; }

    // ---- packets ----

    @Override
    public PacketHandlerCodec registerClientPacketHandlerCodec() {
        return PacketHandlerCodec.clientBuilder()
            .setId("zenith-pilot-ground")
            .setPriority(-101)
            .state(ProtocolState.GAME, PacketHandlerStateCodec.clientBuilder()
                .inbound(ClientboundBlockChangedAckPacket.class, (p, s) -> {
                    s.executeInEventLoop(() -> answered = Math.max(answered, p.getSequence()));
                    return p;
                })
                .inbound(ClientboundSetHealthPacket.class, (p, s) -> {
                    // One after the other with the way through a portal, or that would forget it again.
                    s.executeInEventLoop(() -> healthKnown = true);
                    if (p.getHealth() <= 0) s.executeInEventLoop(fly.tripWork()::died);
                    return p;
                })
                .inbound(ClientboundDamageEventPacket.class, (p, s) -> {
                    if (p.getEntityId() == CACHE.getPlayerCache().getEntityId()) s.executeInEventLoop(() -> hit(p));
                    return p;
                })
                .inbound(ClientboundLoginPacket.class, (p, s) -> {
                    newWorld();
                    s.executeInEventLoop(fly.tripWork()::login);
                    return p;
                })
                .inbound(ClientboundRespawnPacket.class, (p, s) -> {
                    s.executeInEventLoop(() -> {
                        newWorld();
                        forget();
                        fly.tripWork().forget();
                    });
                    return p;
                })
                .inbound(ClientboundSetTimePacket.class, (p, s) -> {
                    silent = 0;
                    return p;
                })
                .build())
            .build();
    }

    /** Zenith takes health and food to be full until the server tells. */
    /** Tells what hurts it, but not every bit of fire. */
    private void hit(ClientboundDamageEventPacket p) {
        var type = DamageTypeRegistry.REGISTRY.get(p.getSourceTypeId());
        if (type != null && type.name().endsWith("fly_into_wall")) fly.tripWork().wall();
        if (p.getSourceCauseId() >= 0 || p.getSourceDirectId() >= 0) fly.hit(p.getSourceCauseId());
        Entity who = CACHE.getEntityCache().get(p.getSourceCauseId());
        fly.witness().hurt(type == null ? "something" : type.name(), who);
        String what = (type == null ? "something" : type.name()) + (who == null ? "" : " from a " + who.getEntityType().name().toLowerCase(java.util.Locale.ROOT) + " "
            + Math.round(Math.hypot(Math.hypot(who.getX() - x(), who.getZ() - z()), who.getY() - y())) + " blocks away");
        long now = System.nanoTime();
        if (type != null && type.name().equals(hitBy) && now - hitAt < 5_000_000_000L && who == null) return;
        hitBy = type == null ? "" : type.name();
        hitAt = now;
        fly.info("Hurt by {}", what);
    }
    private String hitBy = "";
    private long hitAt;

    private void newWorld() {
        healthKnown = false;
        healthWait = answered = 0;
    }
}
