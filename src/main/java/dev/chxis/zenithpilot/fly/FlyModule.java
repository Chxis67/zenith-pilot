package dev.chxis.zenithpilot.fly;

import com.github.rfresh2.EventConsumer;
import com.zenith.Proxy;
import com.zenith.discord.DiscordBot;
import com.zenith.discord.Embed;
import com.zenith.event.client.ClientBotTick;
import com.zenith.event.client.ClientConnectEvent;
import com.zenith.event.client.ClientDisconnectEvent;
import com.zenith.event.client.ClientTickEvent;
import com.zenith.event.module.TotemPopEvent;
import com.zenith.event.player.PlayerConnectedEvent;
import com.zenith.event.player.PlayerLoginEvent;
import com.zenith.feature.inventory.InventoryActionRequest;
import com.zenith.cache.data.chunk.Chunk;
import com.zenith.cache.data.entity.EntityPlayer;
import com.zenith.feature.player.Bot;
import com.zenith.feature.player.ClickTarget;
import com.zenith.feature.player.Input;
import com.zenith.feature.player.InputRequest;
import com.zenith.feature.player.World;
import com.zenith.module.api.Module;
import com.zenith.network.client.ClientSession;
import com.zenith.network.codec.PacketHandlerCodec;
import com.zenith.network.codec.PacketHandlerStateCodec;
import com.zenith.util.math.MutableVec3d;
import dev.chxis.stashfinder.guard.GuardLogic;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.Course;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.Pilot;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.core.Tasks.Answer;
import dev.chxis.zenithpilot.core.Supplies;
import dev.chxis.zenithpilot.ground.Ascent;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Kind;
import dev.chxis.zenithpilot.ground.Lander;
import dev.chxis.zenithpilot.ground.Hits;
import dev.chxis.zenithpilot.ground.Mauled;
import dev.chxis.zenithpilot.ground.Totems;
import dev.chxis.zenithpilot.nether.LandMemory;
import dev.chxis.zenithpilot.trip.Coast;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.task.ZenithLink;
import dev.chxis.zenithpilot.world.SavedWorldMap;
import org.geysermc.mcprotocollib.protocol.data.ProtocolState;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.GameMode;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundPingPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundPongPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityDataPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityMotionPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundPlayerPositionPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundRespawnPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundExplodePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundBlockUpdatePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundForgetLevelChunkPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelChunkWithLightPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSectionBlocksUpdatePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSetTimePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClosePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundAcceptTeleportationPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundPlayerInputPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosRotPacket;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntConsumer;

import static com.github.rfresh2.EventConsumer.of;
import static com.zenith.Globals.*;

/** Flies the account whenever nobody plays with it. */
public final class FlyModule extends Module implements Pilot {
    /** After the other modules and the clicks they ask for, before Zenith decides whose input counts. */
    private static final int TICK = -6000, FIRST = 20_000, LAST = -40_000;
    private static final int INPUT_PRIORITY = 100_000;
    /** Keeps AutoArmor and AutoEat away from the inventory, but lets AutoTotem work. */
    private static final int INVENTORY_PRIORITY = 12_500;
    /** Pitch40 goes this far below the height it pulls up at. */
    private static final int DIP = 4;
    /** With work on the ground: rockets that count as plenty on top of what is needed, and the most for one climb. */
    private static final int PLENTY = 100, CLIMB_ROCKETS = 16;
    /** Rockets are used to get up when this far below. */
    private static final int CLIMB_FROM = 30;
    /** Degrees per tick while circling, which makes a circle about 200 blocks wide. */
    private static final float CIRCLE = 1;
    private static final int ELYTRA_WAIT = 20, FETCH_WAIT = 100, SAVE_COURSE = 100, NO_WAY_UP = 10;
    /** Ground ticks before a jump, tries, and how far up a try counts as in the air. */
    private static final int SETTLED = 10, TRIES = 3, OFF_GROUND = 8;
    private static final float LOOK_STEP = 20;
    /** Straight down is the fastest way out of a climb. */
    private static final float SINK_PITCH = 85;
    /** About how far up one rocket takes us, on the low side. */
    private static final int BLOCKS_PER_ROCKET = 30;
    private static final int GIVE_UP_WAITING = 2400;
    /**
     * Wait this long for a chunk with the chestplate on when the last move didn't go down. The server kicks whoever floats
     * without a glide for 80 ticks.
     */
    private static final int WAIT_WITH_PLATE = 20, WAIT_TO_TELL = 10, WAIT_TO_LOOK = 30;
    /** The server ends the glide on the tick after the chestplate went on, so this is on the safe side. */
    private static final int TOLD_WITHIN = 4;
    /** Ticks to wait for more land in a climb before the elytra goes on for it. */
    private static final int WAIT_FOR_LAND = 600;
    /** Our own answers are sent this many ticks before the account gets to a chunk that needs them. */
    private static final int ANSWER_AHEAD = 5;
    /** How far from where it will be the account might end up instead. */
    private static final double SPARE = 0.25;
    private static final int SEE_AHEAD = 12 * 16;
    /** Where a dive turns into a climb. */
    private static final double PULL_UP_PITCH = 10, STILL_SINKING = -0.2, SINKING_AGAIN = -0.1;
    /** Health, items and where we are have to arrive first. */
    private static final int JOIN_WAIT = 40;
    /** In the nether: ticks until it is clear that nobody flies it, and blocks that are more than a jump. */
    private static final int LEFT_THERE = 5, HIGH = 6, BETWEEN = 10;
    private int between;
    private static final long GUEST_MS = 1200, GUEST_CHECK_MS = 25;

    private final Config.Fly config;
    private final Pongs pongs = new Pongs();
    private final SaverWatch watch = new SaverWatch();
    private final Steady steady = new Steady(pongs, watch);
    private final Glider glider = new Glider();
    private final Meal meal = new Meal();
    private final Safety safety = new Safety();
    private final Trail trail = new Trail();
    private final Arrivals arrivals = new Arrivals();
    private final Recorder recorder;
    private final Witness witness;
    private final GroundWork ground;
    private final NetherWings wings;
    private final TripWork trip;

    private volatile Course course;
    private volatile boolean paused;
    private static final int TOTEM_STRANGER = 64;
    private volatile boolean totemUsed;
    /** One went off in the nether, and that has its own rule. */
    private volatile boolean netherPop;
    private boolean popped;
    private final Totems totems = new Totems();
    /** Someone is joining, so the elytra goes on until this time. */
    private volatile long guestUntil;
    private volatile Runnable logOut = new ZenithLink()::logOut;
    /** Logs out and comes back after this many minutes. */
    private volatile IntConsumer logOutFor = minutes -> logOut.run();
    private volatile PilotState state;
    private volatile List<Item> items = List.of();
    private volatile int heldSlot = -1;
    private volatile String doing = "Starting", warning = "";
    /** Why it was logged out, until it connects again. */
    private volatile String out = "";

    /** Someone told it to fly, and it hasn't got off the ground since. */
    private volatile boolean ordered;
    /** Whether everything it needs was there since the order or the last landing. */
    private volatile boolean checked;
    private volatile boolean afterTrip;
    private boolean launching;
    private float launchYaw;
    private double launchFrom;
    private int rocketsBefore, climbFrom;
    private volatile int tries;

    private boolean flying, chunkMissing;
    /** Whether it was in the air when the land was last there, on this connection. */
    private boolean inAir;
    private float heading;
    /** How far it still has to turn for its course, only for the recordings. */
    private float turns;
    /** Taken away for a moment, so that Zenith doesn't move the account. */
    private Chunk hidden;
    private boolean letGo;
    private int missingTicks, waited, forLand, climbingTo, looks, sinceJoin, sinceChange, sinceFetch, noWayUp, groundTicks, bare, ticks;
    private double blocksPerSecond, lastX, lastZ, movedX, movedY, movedZ;

    /** @param records where move backs are written to */
    public FlyModule(Config.Fly config, Path records) {
        this.config = config;
        recorder = new Recorder(records);
        witness = new Witness(config, records.resolveSibling("bad-moments"));
        ground = new GroundWork(this, config, records.resolveSibling("ground.json"));
        wings = new NetherWings(this);
        trip = new TripWork(this, ground, wings, config, records.resolveSibling("trip.json"), new Disk(this::error));
    }

    @Override public boolean enabledSetting() { return config.enabled; }

    // ---- for the other parts ----

    @Override public void follow(Course next) {
        var before = course;
        course = next;
        if (before != null && before != next) before.save();
    }
    @Override public Course course() { return course; }
    @Override public void pause(boolean on) { paused = on; }
    @Override public boolean paused() { return paused; }
    @Override public void flyAbove(int y) {
        config.lowestY = y;
        saveConfigAsync();
    }

    @Override public void strangers(int blocks) {
        config.strangerBlocks = blocks;
        saveConfigAsync();
    }

    @Override public void totems(int limit) {
        config.netherTotems = limit;
        saveConfigAsync();
    }
    @Override public boolean savesElytra() { return config.saveElytra; }

    /**
     * Only the setting, between two ticks. Off, the next tick takes the same way out as for a meal or a player who joins: the
     * elytra goes on with the next start of the glide, and stays on. On, it waits for everything it always waits for.
     */
    @Override public Answer saveElytra(boolean on) {
        onBot(() -> {
            if (on && !config.saveElytra) watch.tryAgain();
            config.saveElytra = on;
            saveConfigAsync();
        });
        return new Answer(true, on ? "It saves the elytra with the chestplate again, as soon as that is safe."
            : "It wears the elytra all the time now, which costs about 18 durability a minute, so a new one with Unbreaking III lasts about 23 minutes.");
    }

    @Override public List<Moment> moments() { return witness.all(); }
    @Override public boolean recordsMoments() { return config.recordBadMoments; }
    @Override public Answer recordMoments(boolean on) {
        config.recordBadMoments = on;
        saveConfigAsync();
        return new Answer(true, on ? "It records bad moments from now on." : "It doesn't record bad moments any more. Those that are there stay.");
    }

    @Override public boolean remembersNether() { return config.netherMemory; }
    @Override public Answer rememberNether(boolean on) {
        String busy = "It is on a trip, and the way it is on was chosen with the old setting. Try again after it.";
        if (on != config.netherMemory && trip.busy()) return new Answer(false, busy);
        onBot(() -> {
            if (on == config.netherMemory) return;
            if (trip.busy()) { // it may have begun in between
                tell("Remembered nether land is still turned " + (on ? "off. " : "on. ") + busy);
                return;
            }
            config.netherMemory = on;
            saveConfigAsync();
        });
        return new Answer(true, on ? "From the next trip on it also chooses its way by nether land from earlier trips."
            : "It chooses its way only by what it sees on the trip itself. It still writes down what it sees.");
    }

    @Override public boolean airPortals() { return config.skyPortal; }

    /** Never in the middle of something: whether it stands on a platform in the air, and has to open the elytra when it falls off, is only looked at with this on. */
    @Override public Answer airPortals(boolean on) {
        if (on != config.skyPortal && builds() != null) return new Answer(false, builds());
        onBot(() -> {
            if (on == config.skyPortal) return;
            String why = builds(); // it may have begun in between
            if (why != null) {
                tell("Portals in the air are still turned " + (on ? "off. " : "on. ") + why);
                return;
            }
            config.skyPortal = on;
            saveConfigAsync();
        });
        return new Answer(true, on ? "It builds portals in the air, from the next one on."
            : "It builds portals on the ground from the next one on, where it has to find a good place first and monsters can reach it.");
    }

    /** Why portals can't change now, or null. */
    private String builds() {
        if (trip.busy()) return "It is on a trip, and builds all portals of a trip the same way. Try again after it. If the server takes no blocks in the air, it builds on the ground by itself.";
        return ground.busy() ? "It is landing, building, or standing where it landed. Try again when it flies." : null;
    }
    @Override public int totemsNeeded() { return Totems.needed(config.netherTotems); }

    @Override public List<Item> items() { return items; }
    @Override public int heldSlot() { return heldSlot; }

    @Override public void takeOff() {
        if (Proxy.getInstance().hasActivePlayer()) {
            if (!Steady.gliding()) tell("Can't take off: someone is playing on the account. Tell it again when they have left.");
            return;
        }
        onBot(() -> {
            if (trip.deep()) return;
            // Whoever wants it to fly on knows why it lands.
            if (inAir && ground.landsLow()) keepsFlying();
            trip.cancel();
            ground.callOff();
            order();
        });
    }

    @Override public void nextByItself() { onBot(() -> { if (!ground.ranLow()) takeOff(); }); }

    /** Orders come from other threads. They are carried out between two ticks, and in the order they came. */
    static void onBot(Runnable work) {
        var client = Proxy.getInstance().getClient();
        if (client == null) work.run(); // no ticks either
        else client.executeInEventLoop(work);
    }

    /** At the end of a trip nobody is watching, so it doesn't just stand there when that doesn't work. */
    void takeOffAfterTrip() {
        order();
        afterTrip(config.ground);
    }

    private void afterTrip(boolean on) {
        afterTrip = on;
        ground.takesOff(on);
    }

    void order() {
        afterTrip(false);
        refused = null;
        checked = false;
        tries = 0;
        ordered = true;
    }

    /** Why it couldn't take off since the last order, or null, and whether another place wouldn't help. */
    String refused() { return refused; }
    boolean lacking() { return lacking; }
    private String refused;
    private boolean lacking;

    @Override public void startAgain() {
        onBot(() -> {
            trip.again();
            if (!ground.busy() && !trip.busy()) takeOff();
        });
    }

    @Override public void comeBack() {
        onBot(() -> { if (!ground.busy() && !trip.busy()) takeOff(); });
    }

    @Override public PilotState state() {
        var proxy = Proxy.getInstance();
        var s = state;
        boolean queue = proxy.isInQueue(), player = proxy.hasActivePlayer();
        // Others ask from their own threads, and the connection can go away meanwhile.
        var client = proxy.getClient();
        boolean online = client != null && client.isConnected() && client.isOnline() && !queue;
        String name = CONFIG.authentication.username, now = queue ? "In the queue"
                : !online ? out.isEmpty() ? "Offline" : "Logged out: " + out : player ? "Someone is playing" : trip.part() == null ? doing : "Nether trip, " + trip.part() + ". " + doing;
        if (s == null) return new PilotState(name, online, queue, proxy.getQueuePosition(), player, false, paused, "", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, now, warning);
        return new PilotState(name, online, queue, proxy.getQueuePosition(), player, online && s.gliding(), paused, s.dimension(), s.x(), s.y(), s.z(), s.yaw(),
                online ? s.blocksPerSecond() : 0, s.health(), s.food(), s.goodElytras(), s.elytraDurability(), s.rockets(), s.totems(), now, warning);
    }

    /** @param out logs the account out and keeps it out until someone starts it again */
    public void onDanger(Runnable out) { logOut = out; }
    /** @param out logs the account out for this many minutes */
    public void onStranger(IntConsumer out) { logOutFor = out; }

    // ---- events ----

    @Override
    public List<EventConsumer<?>> registerEvents() {
        return List.of(
            of(ClientBotTick.class, FIRST, e -> first()),
            of(ClientBotTick.class, TICK, e -> tick()),
            of(ClientBotTick.class, Bot.TICK_PRIORITY - 1, e -> moved()),
            of(ClientBotTick.Starting.class, LAST, e -> takeOver()),
            of(ClientBotTick.Stopped.class, LAST, e -> handOver()),
            of(ClientTickEvent.End.class, e -> look()),
            of(PlayerLoginEvent.Pre.class, this::guest),
            of(PlayerConnectedEvent.class, LAST, e -> awaitHandOver()),
            of(TotemPopEvent.class, e -> {
                if (e.entityId() != CACHE.getPlayerCache().getEntityId()) return;
                witness.happened(Moment.Kind.TOTEM, "A totem went off");
                if (inNether()) netherPop = true;
                else totemUsed = true;
            }),
            of(ClientConnectEvent.class, e -> connected()),
            // Before the bot is stopped and everything is forgotten because of that.
            of(ClientDisconnectEvent.class, FIRST, e -> witness.left(e.reason(), e.manualDisconnect())),
            of(ClientDisconnectEvent.class, e -> gone())
        );
    }

    @Override public void onDisable() { stop(); }

    private void connected() {
        warning = out = "";
        hits.reset();
        sinceLogin = 0;
        trail.forget();
        arrivals.forget();
        safety.reset();
        watch.reset();
        totemUsed = false;
    }

    private void gone() {
        launching = false;
        stop();
        trail.forget();
    }

    private void stop() {
        steady.reset();
        glider.stop();
        meal.stop();
        if (flying && course != null) saveCourse();
        flying = false;
    }

    /** A player joins: get the elytra on while the bot still flies, so they start in a real glide. */
    private void guest(PlayerLoginEvent.Pre event) {
        if (event.session().isSpectator() || !flying) return;
        long end = System.currentTimeMillis() + GUEST_MS;
        guestUntil = end + GUEST_MS;
        try {
            Thread.sleep(2 * GUEST_CHECK_MS);
            while (steady.plate() && System.currentTimeMillis() < end) Thread.sleep(GUEST_CHECK_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean guest() { return System.currentTimeMillis() < guestUntil; }

    // ---- for the ground ----

    public GroundWork ground() { return ground; }
    TripWork tripWork() { return trip; }
    @Override public String refuseTrip(double x, double z) { return trip.refuse(x, z); }
    @Override public String warnTrip(double x, double z) { return trip.warn(x, z); }
    /** What it remembers of the nether from earlier trips. */
    public void remember(LandMemory nether) { wings.remember(nether); }
    /** The map of this account, to see where land is. */
    public void map(SavedWorldMap map) {
        trip.coasts(new TripWork.Coasts() {
            @Override public Coast around(double x, double z, int blocks) { return map.coast(x, z, blocks); }
            @Override public double seen(double x, double z, double toX, double toZ) { return map.seen("the_nether", x, z, toX, toZ); }
        });
    }
    @Override public void beginTrip(double x, double z) { trip.begin(x, z); }
    @Override public boolean minesEnderChests() { return config.ground && config.enderChests; }
    @Override public Answer mineFirst(double x, double z, dev.chxis.zenithpilot.core.Tasks.There there) { return trip.mineFirst(x, z, there); }
    @Override public Answer stopTrip() { return trip.stop(); }
    @Override public String trip() { return trip.part(); }
    @Override public boolean inTheNether() { return trip.deep(); }
    @Override public String stillLow() { return trip.stillLow(); }
    @Override public boolean canPause() { return trip.canPause(); }
    @Override public Answer land() { return ground.land(); }
    @Override public Answer portal(boolean through) { return ground.portal(through); }

    @Override public void groundWork(boolean on) {
        onBot(() -> {
            if (!on && trip.deep()) return; // it couldn't get out of there any more
            if (!on) trip.cancel();
            config.ground = on;
            saveConfigAsync();
            if (!on) ground.callOff();
            ground.syncEnabledFromConfig();
        });
    }

    void doing(String text) { doing = text; }
    void say(String text) { tell(text); }
    Witness witness() { return witness; }

    /** One tick in the air the way the landing wants it, with the elytra on. */
    void glide(Lander.Look look) {
        if (!mayMoveOn()) return;
        missingTicks = 0;
        flying = true;
        ticks++;
        measure();
        changeElytra();
        float from = BOT.getYaw(), yaw = Angles.yaw(from + wrap(look.yaw() - from), from), pitch = Angles.pitch(look.pitch());
        steady.tick(false, config.restartTicks, true, false, 0, -BOT.getVelocity().getY(), yaw, pitch);
        INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY).yaw(yaw).pitch(pitch)
            .input(Input.builder().clickTarget(ClickTarget.None.INSTANCE).build()).build());
    }

    /** One tick of the flight through the nether, which looks after everything itself. */
    void wing(float yaw, float pitch, boolean jump, boolean use) {
        missingTicks = 0;
        steady.release();
        steady.moved();
        // After a login and after each move-back Zenith takes us to be on the ground for a tick. A jump would be a real one then,
        // in the middle of the air, and doesn't open the elytra. Waiting for the next tick is no way out: with a move-back in
        // every one it would never end.
        if ((jump && BOT.isOnGround() || steady.movedBack()) && !standing() && !BOT.isTouchingLava()) {
            jump = false;
            if (steady.mayClick()) steady.startInAir();
        }
        flying = true;
        ticks++;
        measure();
        INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY).yaw(yaw).pitch(pitch)
            .input(Input.builder().jumping(jump).rightClick(use).hand(Hand.MAIN_HAND).clickTarget(ClickTarget.None.INSTANCE).build()).build());
    }

    /** Hanging in a vine it only climbs. One hit from above and it is gone. */
    void cut(Cell vine) {
        missingTicks = 0;
        steady.release();
        steady.moved();
        flying = true;
        ticks++;
        measure();
        INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY).yaw(BOT.getYaw()).pitch(90)
            .input(Input.builder().leftClick(true).hand(Hand.MAIN_HAND).clickTarget(new ClickTarget.BlockPosition(vine.x(), vine.y(), vine.z())).build()).build());
    }

    /** A tick in which nothing moves, like the game does it where the land isn't loaded. */
    void freeze() {
        flying = true;
        ticks++;
        steady.hold(false, false, Integer.MAX_VALUE, false, BOT.getYaw(), BOT.getPitch());
        if (++missingTicks == WAIT_TO_LOOK) steady.look(BOT.getYaw(), BOT.getPitch());
        hide();
    }

    /** Whether standing still any longer comes with a look, and none after that. */
    boolean looksSoon() { return missingTicks < WAIT_TO_LOOK; }

    boolean mayClick() { return steady.mayClick(); }
    boolean pushed() { return glider.pushed(); }

    void landed() {
        steady.tick(false, config.restartTicks, false, false, 0, 0, BOT.getYaw(), BOT.getPitch());
        stop();
        safety.low();
        ordered = launching = false;
    }

    /** Back up from a landing, like from the ground. */
    void climbAway() {
        launchYaw = runway();
        if (Float.isNaN(launchYaw)) launchYaw = BOT.getYaw();
        launching = flying = true;
        launchFrom = BOT.getY();
        rocketsBefore = glider.used();
        heading = BOT.getYaw();
        glider.start();
        glider.launch(true);
        safety.low();
    }

    /** Everything that makes it leave in the air, except for the height. @return whether it has */
    boolean hurt() {
        if (totemLeave()) return true;
        boolean totem = totemUsed && config.logOutOnTotem;
        totemUsed = false;
        if (sinceJoin < JOIN_WAIT && !totem) return false;
        String why = safety.check(CACHE.getPlayerCache().getThePlayer().getHealth(), shaken() ? 0 : config.logOutHealth, totem, goodElytras(), config.fewestElytras, true);
        if (why != null) dangerOut(why);
        return why != null;
    }

    /** Long enough here to know where it is. */
    boolean settled() { return sinceJoin >= JOIN_WAIT; }

    /** Not in the world. In the queue there are no ticks either. */
    boolean offline() {
        var client = Proxy.getInstance().getClient();
        return !connected(client) || !client.isOnline() || Proxy.getInstance().isInQueue();
    }

    boolean inTheQueue() { return offline() && connected(Proxy.getInstance().getClient()); }

    private static boolean connected(ClientSession client) { return client != null && client.isConnected(); }

    static boolean inNether() { return World.getCurrentDimension().name().contains("nether"); }

    /** Whether a totem went off since the last tick. */
    boolean popped() { return popped; }
    /** With fewer than this left after one went off, it doesn't go on. */
    int totemLimit() { return config.netherTotems == Totems.ALWAYS ? Integer.MAX_VALUE : config.netherTotems; }
    /** That there are fewer now, or null. */
    String fewTotems() { return totems.few() ? totems.out() : null; }
    void forgetTotems() { totems.reset(); }
    int fireTicks() { return ground.fireTicks(); }

    /** Whether it goes on after a totem went off a moment ago, and its health is still low from that. */
    boolean shaken() { return inNether() && totems.shaken(System.currentTimeMillis()); }

    private void countTotems() {
        long now = System.currentTimeMillis();
        popped = netherPop;
        if (netherPop) {
            netherPop = false;
            totems.pop(now, strangerWithin(TOTEM_STRANGER) != null);
        }
        var d = totems.tick(now, Bag.count(Bag::totem), config.netherTotems);
        if (d != null) tell("A totem went off in the nether, " + d.left() + " left. " + (d.out() == null ? "It gets out of there, eats and goes on." : "It gets out of there and then logs out, because " + d.out() + "."));
    }

    boolean totemLeave() {
        String why = totems.out();
        // Too few left is no danger by itself. In the air it lands first.
        if (why == null || totems.few() && trip.landsFirst()) return false;
        totems.reset();
        dangerOut(why);
        return true;
    }

    /** Not to be asked while it is still in lava. */
    boolean totemOut() {
        if (totemLeave()) return true;
        boolean totem = totemUsed && config.logOutOnTotem;
        totemUsed = false;
        if (totem) dangerOut("a totem was used");
        return totem;
    }

    /** Logged out, and the connection is about to close. */
    boolean leaving() { return !out.isEmpty(); }

    /** @param minutes until it comes back, or 0 for not at all */
    void out(String why, int minutes) {
        if (minutes <= 0) dangerOut(why);
        else leave(why, "It comes back in " + minutes + (minutes == 1 ? " minute." : " minutes."), () -> logOutFor.accept(minutes));
    }

    /** Zenith stops the bot on another thread, and tells the player where and how fast they are right after this. */
    private void awaitHandOver() {
        var client = Proxy.getInstance().getClient();
        if (client == null || client.getClientEventLoop().inEventLoop()) return;
        try {
            client.getClientEventLoop().submit(() -> { }).get(GUEST_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RejectedExecutionException e) {
            warn("The account may start with a wrong speed for the player", e);
        }
    }

    /** The bot has stopped, and a player goes on from here. */
    private void handOver() {
        var v = BOT.getVelocity();
        CACHE.getPlayerCache().setVelX(v.getX()).setVelY(v.getY()).setVelZ(v.getZ());
        guestUntil = 0;
        if (Proxy.getInstance().hasActivePlayer()) {
            afterTrip(false);
            trip.cancel();
            ground.guest();
        }
        ordered = launching = false;
        steady.handOver(BOT.getYaw(), BOT.getPitch());
        stop();
        witness.stop();
    }

    /** The bot starts from a standstill, but the player who left was moving. */
    private void takeOver() {
        stop();
        steady.joined();
        inAir = false;
        var v = trail.speed();
        if (v != null) BOT.getVelocity().set(v.x(), v.y(), v.z());
        safety.reset();
        watch.reset();
        totemUsed = false;
        ground.forget();
        trip.forget();
        sinceJoin = groundTicks = missingTicks = alone = 0;
        letGo = false;
        stood = false;
        nowhere.forget();
        waitsWith = 0;
        blocksPerSecond = 0;
        lastX = BOT.getX();
        lastZ = BOT.getZ();
    }

    // ---- each tick ----

    boolean canAct() {
        var p = CACHE.getPlayerCache();
        return p.getThePlayer().isAlive() && !Proxy.getInstance().isInQueue()
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)
                && !p.getThePlayer().isInVehicle() && p.getTeleportQueue().isEmpty();
    }

    private void first() {
        ground.stay();
        if (flying || ordered || ground.busy() || trip.busy()) INVENTORY.submit(InventoryActionRequest.noAction(this, INVENTORY_PRIORITY));
    }

    private void tick() {
        if (struck() || getsNowhere()) return;
        if (!canAct()) {
            if (CACHE.getPlayerCache().getTeleportQueue().isEmpty()) inAir = false;
            stop();
            if (!CACHE.getPlayerCache().getThePlayer().isAlive()) {
                ground.cancel(); // it would go on somewhere else, with nothing
                trip.died();
            }
            doing = CACHE.getPlayerCache().getThePlayer().isAlive() ? "Waiting" : "Dead";
            return;
        }
        sinceJoin++;
        countTotems();
        if (mauled()) return;
        // The bot doesn't move there either.
        chunkMissing = !landHere();
        if (chunkMissing) {
            if (!hitWhileWaiting()) waitForChunk(false, false);
            return;
        }
        alone = 0;
        waitsWith = 0;
        // Zenith only tells the server about a key that changes, also after a login. One that was held at the log-out and is
        // pressed again at once would never get there, so every key is let go of first.
        if (!letGo) {
            letGo = true;
            INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY + 1).input(Input.builder().build()).build());
        }
        // After a teleport Zenith takes us to be on the ground, also in the air.
        // And while the server moves back each start of a glide, it only does so on every other tick. Then the height tells.
        boolean level = BOT.getY() == lastY;
        lastY = BOT.getY();
        groundTicks = (BOT.isOnGround() || level) && standing() ? groundTicks + 1 : 0;
        // Whoever comes back standing on something hasn't been up yet.
        boolean airborne = groundTicks < (inAir || flying ? 3 : 1) && !BOT.isTouchingWater() && !BOT.isTouchingLava();
        inAir = airborne;
        steady.early(airborne);
        steady.atEdge(!landAround(0));
        if (trip.busy() ? trip.tick(airborne) : ground.tick(airborne)) {
            between = 0;
            return;
        }
        if (danger(airborne) || stranded(airborne)) return;
        if (airborne && flying && !mayMoveOn()) return;
        missingTicks = 0;
        // A hop or a step down is no flight, also not while it gets ready for one: AntiAFK walks about, and a glide right above
        // the ground is moved back. And without an order nothing starts below a ceiling: the rocket flies it into that, and
        // falling costs less, unless it is deep.
        stood = !airborne || stood && !flying && floorBelow(HOP);
        if (!airborne || stood && !launching || !flying && !ordered && !openAbove() && floorBelow(DEEP) || hangs()) {
            boolean landed = flying;
            steady.tick(false, config.restartTicks, false, false, 0, 0, BOT.getYaw(), BOT.getPitch());
            stop();
            launching = false;
            if (!airborne) hung = 0;
            ordered |= afterTrip; // the connection can go in between
            if (ordered) fromGround();
            else {
                doing = "On the ground. It takes off when you start or resume it";
                if (landed) tell("The account is on the ground. It takes off when you start or resume it.");
            }
            return;
        }
        runsLow();
        fly();
    }

    /**
     * In the overworld it lands while it still can, rather than leaving in the air when everything is used up. It flies on as
     * always until there is a good place, and all that makes it log out comes first.
     */
    private void runsLow() {
        if (!config.ground || ticks % SUPPLIES_EVERY != 0 || sinceJoin < BAG_KNOWN || launching || !Steady.gliding() || ground.busy() || trip.busy()
            || guest() || Proxy.getInstance().hasActivePlayer() || !World.getCurrentDimension().name().contains("overworld") || goodElytras() == 0) return;
        String low = shortOf(false);
        if (low == null) {
            lowFor = 0;
            fliesLow = false;
        } else if (!fliesLow && ++lowFor >= LOW_LOOKS) {
            lowFor = 0;
            info("Running low in the overworld, {}. It looks for a place to land", low);
            ground.landLow(low);
        }
    }
    /** What has nearly run out, or null. @param again see {@link Supplies#low} */
    String shortOf(boolean again) { return Supplies.low(Bag.all(), config.elytraLimitPercent, config.fewestElytras, config.saveElytra, again); }
    /** It doesn't land because of that any more until there is enough again. */
    void keepsFlying() { fliesLow = true; }
    private boolean fliesLow;
    private int lowFor;
    /** Ticks between two looks, how many in a row, as an item can be on its way between two places, and ticks until the bag is known. */
    private static final int SUPPLIES_EVERY = 20, LOW_LOOKS = 5;
    static final int BAG_KNOWN = 100;

    private final Hits hits = new Hits();
    private int sinceLogin;
    /** From the id of whoever did it, or -1. */
    private int hitBy = -1;
    /** Ticks since something shot it. */
    private int shotAt = 1000;
    private static final int SHOT = 100;
    /** Ticks after the login that follows such a log-out, in which every hit means that it is still there. */
    static final int AT_ONCE = 100;
    private static final int STRUCK_MINUTES = 5;
    /** With more than that it can take a hit and do something about it. */
    static final float WEAK = 16;
    /** With so much health left it can come back by itself. */
    static final float COMES_BACK = 10;

    /** Something has hit it, told by the server. */
    void hit(int by) {
        hitBy = by;
        if (GroundWork.shoots(CACHE.getEntityCache().get(by))) shotAt = 0;
        hits.hit();
    }

    Hits hits() { return hits; }

    /**
     * Something hits it, and the next time could be too much. This is asked before everything else in the tick, whatever it does:
     * whoever waits for something here waits without it. Only lava, where it would come back in, and a totem have their own rules.
     */
    private boolean struck() {
        sinceLogin++;
        shotAt++;
        var me = CACHE.getPlayerCache().getThePlayer();
        Float extra = me.getMetadataValue(15, MetadataTypes.FLOAT, Float.class);
        float health = me.getHealth() + (extra == null ? 0 : extra);
        if (netherPop || totemUsed) hits.totem();
        hits.tick(health);
        if (leaving() || !me.isAlive() || Proxy.getInstance().isInQueue() || !trip.busy() && !ground.busy() || BOT.isTouchingLava() || netherPop || totemUsed) return false;
        boolean foot = ground.onFoot(), back = sinceLogin < AT_ONCE && config.logOutHealth > 0 && health < WEAK && (foot ? ground.fled() : trip.cameBack());
        // They stand where they stood, and the first hit comes a second or two after the login.
        var beside = back && foot && ground.knowsHealth() && !hits.any() ? ground.hitter() : null;
        if (beside != null && (health <= COMES_BACK || !ground.helpsItself())) return ground.struck("a " + GroundWork.name(beside) + " is still beside it there", 0);
        boolean again = back && hits.any();
        if (!again && !hits.enough(health, config.logOutHealth, foot && shotAt > SHOT && ground.fightsBack())) return false;
        var who = CACHE.getEntityCache().get(hitBy);
        String why = (who == null ? "something" : "a " + GroundWork.name(who)) + (again ? " still hits it there" : " hit it");
        if (foot) return ground.struck(why, health >= COMES_BACK ? STRUCK_MINUTES : 0);
        out(why + ", and it has about " + Math.round(health) + " health", inNether() && (health >= COMES_BACK || !trip.cameBack()) & trip.leavesFlight() ? STRUCK_MINUTES : 0);
        return true;
    }

    private final Mauled mauled = new Mauled();
    /** Ticks after a login in which it looks whether that is still there. The server tells what is around a moment later. */
    private static final int STILL_THERE = 40;
    private static final int MAULED_MINUTES = 5;

    /** Something hits it in the air of the nether, and it doesn't get away from that. */
    private boolean mauled() {
        if (!Steady.gliding() || !inNether() || !trip.busy() || leaving() || !ground.knowsHealth()) {
            mauled.reset();
            return false;
        }
        var me = CACHE.getPlayerCache().getThePlayer();
        Float extra = me.getMetadataValue(15, MetadataTypes.FLOAT, Float.class);
        var who = ground.hitter();
        boolean stays = mauled.tick(me.getHealth() + (extra == null ? 0 : extra), who != null);
        if (who == null) return false;
        // Nothing moves there while nobody is near. So by itself it only looks once more.
        if (sinceJoin < STILL_THERE && trip.cameBack()) dangerOut("a " + GroundWork.name(who) + " is still there where it had to leave");
        else if (stays) out("a " + GroundWork.name(who) + " is beside it in the air and it doesn't get away from there", !trip.cameBack() & trip.leavesFlight() ? MAULED_MINUTES : 0);
        return leaving();
    }

    /** Whether it was on the ground last, and hasn't left it for good. */
    private boolean stood;
    private double lastY;
    private final Nowhere nowhere = new Nowhere();
    /** Counted on the network thread. */
    private volatile int movedBack;
    private int movedBackSeen;

    /** Joining again often helps. When it doesn't, it stays out. */
    private boolean getsNowhere() {
        int all = movedBack;
        // Leaving the queue would cost its place there.
        boolean back = all != movedBackSeen && !Proxy.getInstance().isInQueue();
        movedBackSeen = all;
        double x = BOT.getX(), y = BOT.getY(), z = BOT.getZ();
        if (!nowhere.tick(back, x, y, z) || leaving()) return false;
        // A trip in the nether has its own limit for coming back into the air there.
        boolean stay = nowhere.again(x, y, z, System.currentTimeMillis()) || inNether() && !trip.leavesFlight();
        out("the server moved it back " + Nowhere.MOST + " times in the same place", stay ? 0 : NOWHERE_MINUTES);
        return true;
    }
    private static final int NOWHERE_MINUTES = 2;

    private double hungX, hungY, hungZ;
    private int hung;
    private static final int HANGS = 1200;

    /** A minute of flying in one place. Whatever it hangs on, it stands there until it moves. Waits don't come this far. */
    private boolean hangs() {
        double x = BOT.getX(), y = BOT.getY(), z = BOT.getZ();
        if (Math.abs(x - hungX) + Math.abs(y - hungY) + Math.abs(z - hungZ) > 0.5) {
            hungX = x;
            hungY = y;
            hungZ = z;
            hung = 0;
        }
        if (++hung == HANGS) {
            ordered = false;
            afterTrip(false);
        }
        return hung >= HANGS;
    }

    private static boolean openAbove() { return Runway.openAbove(BOT.getX(), BOT.getY(), BOT.getZ(), World.getCurrentDimension().buildHeight(), FlyModule::wall); }

    /** Whether there is something to land on that close below. Lava is not. */
    private static boolean floorBelow(int blocks) {
        for (int i = 0; i < 4; i++) for (int d = 0; d <= blocks; d++) {
            int state = World.getBlockStateId((int) Math.floor(BOT.getX() + (i < 2 ? -0.3 : 0.3)), (int) Math.floor(BOT.getY()) - d, (int) Math.floor(BOT.getZ() + (i % 2 == 0 ? -0.3 : 0.3)));
            if (World.isFluid(state) && !World.isWater(state)) break;
            if (solid(state)) return true;
        }
        return false;
    }
    /** A fall of less than that costs half a heart at most. */
    private static final int HOP = 4;
    /** A longer fall costs as much as a ceiling, which is about 14 of the 20 health. */
    private static final int DEEP = 14;

    /** Ticks without the chunk it is in, and the most health it had in that time. */
    private int alone;
    private float waitsWith;
    private static final int HIT_FOR = 600, HIT_MINUTES = 2;

    /**
     * Without its own chunk it can't move away, eat or fight, so leaving is all that helps. Slow land alone is no reason, and
     * neither is health that was low before: whoever looks after that goes on as soon as the land is there.
     */
    private boolean hitWhileWaiting() {
        alone++;
        if (leaving() || !BOT.isTouchingLava() && totemOut()) return true;
        if (sinceJoin < JOIN_WAIT) return false;
        if (strangerOut(inNether() ? Math.max(TOTEM_STRANGER, config.strangerBlocks) : config.strangerBlocks)) return true;
        float health = CACHE.getPlayerCache().getThePlayer().getHealth();
        if (!ground.knowsHealth()) return false;
        waitsWith = Math.max(waitsWith, health);
        if (health > waitsWith - Safety.WORSE) return false;
        if (health <= config.logOutHealth) dangerOut("health was " + Math.round(health));
        else if (inNether() && alone > HIT_FOR) out("something hits it where the world doesn't load", trip.leavesFlight() ? HIT_MINUTES : 0);
        return leaving();
    }

    /**
     * Mostly the server is slow. But it can also have held us back without us knowing, and then it never sends chunks for
     * where we think we are. Only joining again helps there: moving would just look wrong to an anti-cheat.
     */
    private void waitForChunk(boolean answer, boolean early) {
        waited++;
        ticks++;
        // Whoever sank on the last tick doesn't count as floating, however long nothing comes from them.
        boolean sinks = BOT.getVelocity().getY() < STILL_SINKING;
        boolean wear = guest() || !config.saveElytra || !early && !sinks && missingTicks > WAIT_WITH_PLATE;
        // After a teleport it doesn't fly yet, but the server goes on counting.
        if (flying || inAir) steady.hold(answer, wear, early ? config.restartTicks : WAIT_WITH_PLATE, !sinks, BOT.getYaw(), BOT.getPitch());
        // The server only looks for a glide when something comes from us. Without one, this would count as floating.
        if (flying && !steady.plate() && missingTicks == WAIT_TO_LOOK) steady.look(BOT.getYaw(), BOT.getPitch());
        if (missingTicks > WAIT_TO_TELL) doing = "Waiting for the world to load";
        if (++missingTicks != GIVE_UP_WAITING) return;
        warn("The world didn't load, so it joins again");
        EXECUTOR.execute(() -> Proxy.getInstance().disconnect("The world didn't load"));
    }

    /**
     * An anti-cheat moves us back when we fly into a chunk it doesn't count as loaded. So stand still right before it, like
     * the game does inside one. The speed stays the same.
     */
    private boolean mayMoveOn() {
        var v = BOT.getVelocity();
        double x = BOT.getX() + v.getX(), z = BOT.getZ() + v.getZ();
        boolean here = true, counts = true;
        for (int i = 0; i < 4; i++) {
            int cx = chunk(x + (i < 2 ? -SPARE : SPARE)), cz = chunk(z + (i % 2 == 0 ? -SPARE : SPARE));
            here &= here(cx, cz);
            counts &= counts(cx, cz);
        }
        if (here && counts) {
            // The server kicks who rises for too long without a glide, so first let it tell us, and start again.
            if (steady.silent() ? BOT.getPitch() < PULL_UP_PITCH && v.getY() < STILL_SINKING : steady.plate() && climbing(BOT.getPitch()) && waitForLand()) {
                standStill(false, !steady.silent());
                return false;
            }
            if (answersNeeded(v)) steady.answerSoon();
            return true;
        }
        standStill(here, false);
        return false;
    }

    /** Whether a chunk close ahead is here, and only our answer is missing. */
    private boolean answersNeeded(MutableVec3d v) {
        for (int n = 2; n <= ANSWER_AHEAD; n++) {
            int cx = chunk(BOT.getX() + v.getX() * n), cz = chunk(BOT.getZ() + v.getZ() * n);
            if (here(cx, cz) && !counts(cx, cz)) return true;
        }
        return false;
    }

    /** @param early not at the edge of the land yet, so the server still tells us about the glide, and it can go on being started */
    private void standStill(boolean answer, boolean early) {
        waitForChunk(answer, early);
        hide();
    }

    /** Zenith doesn't move the account where there is no land. */
    private void hide() {
        // Not chunk(): this has to be the one Zenith looks at.
        hidden = CACHE.getChunkCache().getCache().remove(Chunk.chunkPosToLong((int) BOT.getX() >> 4, (int) BOT.getZ() >> 4));
    }

    /** Zenith's bot is done with this tick. */
    private void moved() {
        if (hidden != null) CACHE.getChunkCache().getCache().put(Chunk.chunkPosToLong(hidden.getX(), hidden.getZ()), hidden);
        hidden = null;
        double x = BOT.getX(), y = BOT.getY(), z = BOT.getZ();
        if (!inAir) steady.notInAir();
        else steady.moved(x == movedX && y == movedY && z == movedZ ? Double.NaN : y - movedY);
        movedX = x;
        movedY = y;
        movedZ = z;
        if (config.recordMoveBacks && flying) recorder.tick(BOT.getX(), BOT.getY(), BOT.getZ(), BOT.getVelocity(), BOT.getYaw(), BOT.getPitch(), steady.plate(), steady.rounds(), missingTicks, ahead(SEE_AHEAD));
    }

    private interface Land { boolean at(int x, int z); }
    private static int chunk(double at) { return (int) Math.floor(at) >> 4; }
    /**
     * Whether Zenith moves the account. It cuts off decimals, so with a coordinate below zero it looks at the chunk next to
     * ours on the last block before that one. Flying along there, we would look up and down for moves that never happen.
     */
    private static boolean landHere() {
        double x = BOT.getX(), z = BOT.getZ();
        return here(chunk(x), chunk(z)) && here((int) x >> 4, (int) z >> 4);
    }
    private static boolean here(int x, int z) { return CACHE.getChunkCache().isChunkLoaded(x, z); }
    boolean counts(int x, int z) { return here(x, z) && arrivals.counts(x, z, System.currentTimeMillis()); }

    /** Blocks we can fly on in this direction before we get to a chunk that doesn't count, up to a limit. */
    private int ahead(int most) { return ahead(most, this::counts); }

    private static int ahead(int most, Land land) {
        var v = BOT.getVelocity();
        double speed = Math.max(0.01, v.horizontalDistance());
        for (int d = 0; d < most; d++)
            if (!land.at(chunk(BOT.getX() + v.getX() / speed * d), chunk(BOT.getZ() + v.getZ() / speed * d))) return d;
        return most;
    }

    private static boolean climbing(float pitch) { return pitch < PULL_UP_PITCH || BOT.getVelocity().getY() > SINKING_AGAIN; }

    /**
     * The server kicks who rises for too long without a glide, and next to missing land the glide can't be started again to
     * avoid that. Land may come all the time and still be too little. So in a climb stand still before it gets there.
     */
    private boolean waitForLand() {
        if (!riskyAhead()) forLand = 0;
        else if (forLand < WAIT_FOR_LAND) return ++forLand > 0;
        return false;
    }

    /** Whether to have the elytra on in a climb: when that land doesn't come, or while it is on anyway. */
    private boolean riskyClimb(float pitch) {
        return climbing(pitch) && (!steady.plate() || forLand >= WAIT_FOR_LAND) && riskyAhead();
    }

    /** Whether the server might not tell us about a glide that starts now. */
    private static boolean riskyAhead() { return !landAround(0) || !landAround(TOLD_WITHIN); }

    /** Whether the land is there that the server needs to tell us about the glide: two chunks each way in Paper. */
    private static boolean landAround(int ticks) {
        var v = BOT.getVelocity();
        int x = chunk(BOT.getX() + v.getX() * ticks), z = chunk(BOT.getZ() + v.getZ() * ticks);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (!here(x + dx, z + dz)) return false;
        return true;
    }

    private void fly() {
        var dimension = World.getCurrentDimension();
        if (dimension.name().contains("nether") && BOT.getY() < 128) {
            stop();
            doing = "Under the Nether roof, where it can't fly";
            return;
        }
        if (CACHE.getPlayerCache().getInventoryCache().getOpenContainerId() != 0)
            Bag.send(new ServerboundContainerClosePacket(CACHE.getPlayerCache().getInventoryCache().getOpenContainerId()));
        if (!flying) {
            flying = true;
            heading = BOT.getYaw();
            climbingTo = Integer.MIN_VALUE;
            noWayUp = 0;
            glider.start();
            if (launching) glider.launch(true);
        }
        // It is up, so the order is carried out. Landing later needs a new one.
        if (!launching && Steady.gliding()) {
            if (ordered) warning = "";
            ordered = false;
            afterTrip(false);
        }
        ticks++;
        measure();

        int lower = config.lowestY + DIP;
        boolean gliding = Steady.gliding(), elytraOn = gliding && !steady.plate() && Bag.elytra(Bag.worn());
        if (config.ground && !launching && BOT.getY() < config.lowestY && ticks % 5 == 0 && Bag.count(Bag::rocket) > 0 && ground.tooLow()) climbAway();
        if (launching) launch(lower);
        else climb(lower);
        var status = glider.tick(lower, config.emergencyRockets, gliding, elytraOn);
        steer();
        float yaw = Angles.yaw(BOT.getYaw() + wrap(heading + glider.turned() - BOT.getYaw()), BOT.getYaw());
        float pitch = Angles.pitch(glider.pitch());
        if (steady.mustSink()) pitch = Angles.pitch(Math.min(SINK_PITCH, BOT.getPitch() + LOOK_STEP));
        if (Math.abs(pitch - BOT.getPitch()) < 0.01f) pitch = BOT.getPitch();

        boolean calm = status == Glider.Status.FLYING && !glider.needsElytra();
        boolean low = changeElytra();
        boolean guest = guest();
        boolean eat = meal.tick(calm && gliding && !steady.plate() && steady.mayClick() && !guest, config.eatAtFood);
        boolean risky = riskyClimb(pitch);
        boolean save = config.saveElytra && calm && !risky && !low && !guest && !meal.wants() && !meal.eating() && hasChestplate();
        steady.tick(save, config.restartTicks, true, meal.eating(), glider.room(), -BOT.getVelocity().getY(), yaw, pitch);
        int flown = steady.flownWith();
        watch.tick(steady.plate(), flown < 0 ? -1 : Bag.left(Bag.item(flown)));
        restNews();
        if (!meal.eating()) glider.fire(gliding && !steady.plate() && free(yaw, pitch), steady.mayClick(), yaw, pitch);

        INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY).yaw(yaw).pitch(pitch)
            .input(Input.builder().rightClick(eat).hand(meal.hand())
                .clickTarget(ClickTarget.None.INSTANCE).clickRequiresRotation(false).build())
            .build());

        if (!launching || BOT.getY() > launchFrom + OFF_GROUND) watch(status);
        doing = status == Glider.Status.LOST || status == Glider.Status.FALLING ? "Falling" : launching ? "Taking off" : glider.needsElytra() ? "Climbing with rockets"
                : glider.climbingBack() ? "Climbing back up" : paused ? "Circling" : course == null ? "Flying straight on" : "Flying";
        if (ticks % SAVE_COURSE == 0 && course != null) saveCourse();
    }

    // ---- from the ground ----

    /** Gets ready and jumps. Everything after that is flying. */
    private void fromGround() {
        doing = "Getting ready to take off";
        // Nothing takes off inside a portal, and that would carry it to the nether meanwhile.
        if (config.ground && !inNether() && ground.inPortal()) {
            ordered = false;
            ground.stand(doing, true);
            stayPut();
            return;
        }
        boolean wet = BOT.isTouchingWater() || BOT.isTouchingLava();
        if (sinceJoin < JOIN_WAIT || groundTicks < SETTLED && !wet) {
            stayPut();
            return;
        }
        if (!checked) {
            String wrong = tries >= TRIES ? "it landed again " + TRIES + " times" : missing();
            if (wrong != null) {
                ordered = false;
                refused = wrong;
                if (!trip.busy()) tell("Can't take off: " + wrong + "." + (afterTrip ? " It stays there and looks after itself. Try again with: pilot resume" : ""));
                if (afterTrip) ground.stand("On the ground after the trip", false);
                afterTrip(false);
                return;
            }
            checked = true;
        }
        if (!good(Bag.worn())) {
            // Not right away: AntiAFK may have been walking until now, and the server refuses a click with a key still down.
            if (++bare % SETTLED == 0) {
                int slot = Bag.fetch(this::good);
                if (slot >= 0) Bag.changeWorn(slot);
            }
            stayPut();
            return;
        }
        bare = 0;
        float turn = wrap(launchYaw - BOT.getYaw()), tilt = Runway.PITCH - BOT.getPitch();
        float yaw = Angles.yaw(BOT.getYaw() + Math.clamp(turn, -LOOK_STEP, LOOK_STEP), BOT.getYaw());
        float pitch = BOT.getPitch() + Math.clamp(tilt, -LOOK_STEP, LOOK_STEP);
        boolean jump = Math.abs(turn) < 1 && Math.abs(tilt) < 1 && groundTicks > 2 * SETTLED;
        INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY).yaw(yaw).pitch(pitch).input(Input.builder().jumping(jump).build()).build());
        if (!jump) return;
        tries++;
        launching = true;
        checked = false;
        launchFrom = BOT.getY();
        rocketsBefore = glider.used();
        groundTicks = 0;
    }

    /** AntiAFK would walk around, and an anti-cheat refuses clicks in the inventory from someone who walks. */
    private void stayPut() {
        if (config.ground) INPUTS.submit(InputRequest.builder().owner(this).priority(INPUT_PRIORITY).yaw(BOT.getYaw()).pitch(BOT.getPitch()).input(new Input()).build());
    }

    /** What a take-off needs and isn't there, or null. Also picks the direction. */
    private String missing() {
        List<String> wrong = new ArrayList<>();
        int elytras = goodElytras(), rockets = Bag.count(Bag::rocket);
        int needed = config.ground ? Ascent.ROCKETS : config.keepRockets + (int) Math.ceil(Math.max(0, config.lowestY + DIP - BOT.getY()) / BLOCKS_PER_ROCKET);
        if (BOT.isTouchingWater() || BOT.isTouchingLava()) wrong.add("it isn't on dry ground");
        if (elytras < Math.max(1, config.fewestElytras)) wrong.add(elytras == 0 ? "no good elytra" : "only " + elytras + " good elytras");
        if (rockets < needed) wrong.add("only " + rockets + " rockets without stars, and it needs " + needed);
        if (config.saveElytra && Bag.count(Bag::chestplate) == 0 && !Bag.chestplate(Bag.worn())) wrong.add("no chestplate for saving the elytra");
        lacking = !wrong.isEmpty() && !wrong.getFirst().startsWith("it isn't on");
        if (World.getCurrentDimension().name().contains("nether") && BOT.getY() < 128) wrong.add("it is under the Nether roof, and it only flies there on a trip");
        else {
            launchYaw = runway();
            if (Float.isNaN(launchYaw)) wrong.add("something is above it");
        }
        return wrong.isEmpty() ? null : String.join(", ", wrong);
    }

    /** Whether it can take off from there. */
    boolean runway(Cell c) { return Runway.any(c.x() + 0.5, c.y(), c.z() + 0.5, World.getCurrentDimension().buildHeight(), FlyModule::wall); }

    private float runway() { return runway(BOT.getX(), BOT.getY(), BOT.getZ()); }

    private float runway(double from, double feet, double at) {
        return Runway.find(from, feet, at, wanted(BOT.getYaw()), World.getCurrentDimension().buildHeight(),
            FlyModule::wall);
    }

    private static boolean wall(int x, int y, int z) { return World.isChunkLoadedBlockPos(x, z) && solid(World.getBlockStateId(x, y, z)); }

    static boolean standing() {
        for (int i = 0; i < 4; i++) {
            int x = (int) Math.floor(BOT.getX() + (i < 2 ? -0.3 : 0.3)), z = (int) Math.floor(BOT.getZ() + (i % 2 == 0 ? -0.3 : 0.3));
            // Fences reach half a block above their own.
            if (solid(World.getBlockStateId(x, (int) Math.floor(BOT.getY() - 0.1), z)) || solid(World.getBlockStateId(x, (int) Math.floor(BOT.getY() - 0.6), z))) return true;
        }
        return false;
    }

    private static boolean solid(int state) { return World.isFluid(state) || !BLOCK_DATA.getCollisionBoxesFromBlockStateId(state).isEmpty(); }

    /** Up to where no blocks can be, and from there as always. */
    private void launch(int lower) {
        if (config.ground && Bag.count(Bag::rocket) > 0) {
            // The way up it chose is free all the way to where no blocks can be. In any other direction there may be a mountain.
            boolean quick = quick() && rocketsTo() > launchFrom + Ascent.ROOM && glider.used() - rocketsBefore < CLIMB_ROCKETS;
            if (quick ? BOT.getY() < Math.min(lower, rocketsTo()) : !Ascent.highEnough(BOT.getY() - launchFrom, BOT.getVelocity().getY(), glider.used() - rocketsBefore, glider.pushed())) return;
            launching = false;
            glider.launch(false);
            climbingTo = Integer.MIN_VALUE;
            climb(lower);
            return;
        }
        if (BOT.getY() < Math.min(lower, World.getCurrentDimension().buildHeight()) && Bag.count(Bag::rocket) > 0) return;
        launching = false;
        glider.launch(false);
        climb(lower);
    }

    private void measure() {
        double moved = Math.hypot(BOT.getX() - lastX, BOT.getZ() - lastZ) * 20;
        lastX = BOT.getX();
        lastZ = BOT.getZ();
        if (moved < 200) blocksPerSecond = blocksPerSecond == 0 ? moved : blocksPerSecond + (moved - blocksPerSecond) / 100;
    }

    /** Rockets take us up when a flight starts low or the height is raised. After that it flies without. */
    private void climb(int lower) {
        int rockets = Bag.count(Bag::rocket), to = config.ground ? Math.min(lower, rocketsTo()) : lower;
        if (climbingTo != lower) {
            if (BOT.getY() < to - CLIMB_FROM && quick()) {
                glider.rocketClimb(true);
                climbFrom = glider.used();
            }
            climbingTo = lower;
        }
        // When they don't take it up, gliding has to.
        boolean wasted = config.ground && glider.used() - climbFrom >= CLIMB_ROCKETS;
        if (glider.rocketClimbing() && (rockets <= config.keepRockets || BOT.getY() >= to || wasted)) glider.rocketClimb(false);
    }

    /** Not higher than it needs for a portal that comes first, or it only has to come down again. */
    private int rocketsTo() { return trip.portalInTheAirNext() ? Math.min(FOR_PORTAL, config.climbRocketsTo) : config.climbRocketsTo; }
    private static final int FOR_PORTAL = 300;

    private boolean quick() { return config.climbWithRockets && Bag.count(Bag::rocket) > keep(); }

    /**
     * The server pushes at once the way we look, a whole ping before we see it, and a wall that close costs up to 12 health
     * though we never touch it.
     */
    private static boolean free(float yaw, float pitch) {
        double flat = Math.cos(Math.toRadians(pitch)), dx = -Math.sin(Math.toRadians(yaw)) * flat, dy = -Math.sin(Math.toRadians(pitch)), dz = Math.cos(Math.toRadians(yaw)) * flat;
        for (double d = 0.5; d <= AHEAD_FREE; d += 0.5) for (int i = 0; i < 8; i++)
            if (wall((int) Math.floor(BOT.getX() + dx * d + (i % 2 == 0 ? -0.35 : 0.35)), (int) Math.floor(BOT.getY() + dy * d + (i < 4 ? 0.1 : 0.6)), (int) Math.floor(BOT.getZ() + dz * d + (i / 2 % 2 == 0 ? -0.35 : 0.35)))) return false;
        return true;
    }
    private static final int AHEAD_FREE = 4;

    /** Rockets a climb has to leave. With work on the ground it can do without them, so only when there are clearly more than the rest needs. */
    private int keep() { return config.ground ? config.keepRockets + trip.rockets() + PLENTY : config.keepRockets; }

    private void steer() {
        float turn;
        double limit = launching ? LOOK_STEP : glider.turnLimit();
        var c = course;
        if (launching) turn = wrap(launchYaw - heading);
        else if (paused) turn = CIRCLE;
        else if (c == null) turn = 0;
        else {
            turn = wrap(wanted(heading) - heading);
        }
        turns = turn;
        heading = wrap(heading + (float) Math.max(-limit, Math.min(limit, turn)));
    }

    /** Where the course wants to go, or the given direction when it doesn't care. */
    private float wanted(float otherwise) {
        var c = course;
        if (c == null) return otherwise;
        try {
            float want = c.yaw(BOT.getX(), BOT.getZ(), blocksPerSecond);
            return Float.isNaN(want) ? otherwise : want;
        } catch (RuntimeException e) {
            if (ticks % 200 == 0) error("The course failed, so it flies straight on", e);
            return otherwise;
        }
    }

    static float wrap(float degrees) {
        float d = degrees % 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }

    private void saveCourse() {
        try {
            course.save();
        } catch (RuntimeException e) {
            error("The course couldn't be saved", e);
        }
    }

    private boolean hasChestplate() {
        if (steady.plate() || Bag.inReach(Bag::chestplate) >= 0) return true;
        if (++sinceFetch > FETCH_WAIT && steady.mayClick() && Bag.inBackpack(Bag::chestplate) >= 0) {
            sinceFetch = 0;
            Bag.fetch(Bag::chestplate);
        }
        return false;
    }

    // ---- elytras ----

    boolean good(ItemStack s) {
        return Bag.elytra(s) && Bag.left(s) > 3 && Bag.left(s) * 100.0 / Bag.max(s) > config.elytraLimitPercent;
    }

    private int goodElytras() { return Bag.count(this::good) + (good(Bag.worn()) ? 1 : 0); }

    /** Puts on the next elytra when this one is used up. @return whether it must stay on for that */
    private boolean changeElytra() {
        sinceChange++;
        int flown = steady.flownWith();
        if (flown < 0) return false;
        var now = Bag.item(flown);
        List<GuardLogic.Elytra> spares = new ArrayList<>();
        for (int i = 9; i <= Bag.OFFHAND; i++) {
            var s = Bag.item(i);
            if (i != flown && Bag.elytra(s)) spares.add(new GuardLogic.Elytra(i, Bag.left(s), Bag.max(s)));
        }
        var decision = GuardLogic.decide(new GuardLogic.Elytra(-1, Bag.left(now), Bag.max(now)), spares, config.elytraLimitPercent, GuardLogic.WhenAllLow.ONLY_WARN);
        if (decision.action() != GuardLogic.Action.SWAP) return false;
        if (!steady.plate() && steady.mayClick() && sinceChange > ELYTRA_WAIT) {
            sinceChange = 0;
            Bag.changeWorn(decision.slot());
            info("Put on the next elytra, {} good ones left", goodElytras());
        }
        return true;
    }

    // ---- danger ----

    /** In the nether without a trip, such as when someone played on it and left there. Nothing flies there or looks after it. */
    private boolean stranded(boolean airborne) {
        if (!inNether() || BOT.getY() >= 128) return false;
        if (airborne) {
            // On a trip nothing is wrong yet. That can be one tick between two steps.
            if (trip.busy() && ++between < BETWEEN) return true;
            if (sinceJoin < LEFT_THERE || !high()) return false;
            dangerOut("it is in the air in the nether and nothing flies it, and it would fall. Join and land it");
            return true;
        }
        if (!config.ground || ordered) return false;
        ground.stand("On the ground in the nether, without a trip", false);
        return true;
    }

    /** Whether there is nothing to stand on for some blocks. */
    private static boolean high() {
        for (int d = 0; d <= HIGH; d++) {
            int state = World.getBlockStateId((int) Math.floor(BOT.getX()), (int) Math.floor(BOT.getY()) - d, (int) Math.floor(BOT.getZ()));
            if (World.isFluid(state)) return true;
            if (solid(state)) return false;
        }
        return true;
    }

    private boolean danger(boolean airborne) {
        if (!BOT.isTouchingLava() && totemLeave()) return true;
        boolean totem = totemUsed && config.logOutOnTotem;
        totemUsed = false;
        if (sinceJoin < JOIN_WAIT && !totem) return false;
        String why = safety.check(CACHE.getPlayerCache().getThePlayer().getHealth(), config.logOutHealth, totem, goodElytras(), config.fewestElytras, airborne);
        if (why == null) why = safety.checkHeight(BOT.getY(), config.logOutBelowY, config.lowestY, airborne, config.ground);
        if (why == null) return strangerOut(config.strangerBlocks);
        dangerOut(why);
        return true;
    }

    private record Stranger(EntityPlayer who, double distance) { }

    private Stranger strangerWithin(int blocks) {
        EntityPlayer nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var entity : CACHE.getEntityCache().getEntities().values()) {
            if (!(entity instanceof EntityPlayer other) || other == CACHE.getPlayerCache().getThePlayer() || known(other)) continue;
            double x = other.getX() - BOT.getX(), y = other.getY() - BOT.getY(), z = other.getZ() - BOT.getZ(), d = Math.sqrt(x * x + y * y + z * z);
            if (d >= distance) continue;
            distance = d;
            nearest = other;
        }
        return Safety.strangerNear(distance, blocks) ? new Stranger(nearest, distance) : null;
    }

    boolean strangerOut(int blocks) {
        var near = blocks <= 0 ? null : strangerWithin(blocks);
        if (near == null) return false;
        int minutes = Math.max(1, config.strangerMinutes);
        var entry = CACHE.getTabListCache().get(near.who.getUuid());
        String why = entry.map(e -> e.getName()).orElse("someone") + " was " + Math.round(near.distance) + " blocks away";
        leave(why, "It comes back in " + minutes + (minutes == 1 ? " minute." : " minutes."), () -> logOutFor.accept(minutes));
        return true;
    }

    /** Friends, and everyone who may use or watch the account. */
    private static boolean known(EntityPlayer other) {
        var id = other.getUuid();
        return PLAYER_LISTS.getFriendsList().contains(id) || PLAYER_LISTS.getWhitelist().contains(id) || PLAYER_LISTS.getSpectatorWhitelist().contains(id);
    }

    private void watch(Glider.Status status) {
        boolean bad = status == Glider.Status.NO_ROCKET || status == Glider.Status.LOST || status == Glider.Status.FALLING;
        noWayUp = bad && sinceJoin > JOIN_WAIT ? noWayUp + 1 : 0;
        if (noWayUp < NO_WAY_UP) return;
        dangerOut(status == Glider.Status.NO_ROCKET ? "too low to get back up without rockets" : "it fell and couldn't glide");
    }

    private void dangerOut(String why) { leave(why, "It stays out until you start it again." + falls(), logOut); }

    /** What whoever joins has to know when it left in the air of the nether. */
    private String falls() {
        if (!inNether() || BOT.getY() >= 128 || !inAir && !Steady.gliding()) return "";
        int totems = Bag.count(Bag::totem), elytras = goodElytras(), rockets = Bag.count(Bag::rocket);
        return " IT IS IN THE AIR OF THE NETHER" + (overLava() ? ", OVER LAVA" : "") + ". Whoever joins falls at once, and has to open the elytra and use a rocket right away."
            + (Bag.elytra(Bag.worn()) ? "" : " The elytra isn't on.")
            + (trip.busy() ? " Safer is: pilot start. Then it joins by itself and flies on with the trip." : "")
            + " It has " + totems + (totems == 1 ? " totem, " : " totems, ") + elytras + (elytras == 1 ? " good elytra and " : " good elytras and ") + rockets + (rockets == 1 ? " rocket" : " rockets") + " left."
            + (totems == 0 ? " Flying on without a totem is a risk." : "");
    }

    /** Whether lava is the first thing below, or right beside that. */
    private boolean overLava() {
        for (int dx = -2; dx <= 2; dx += 2) for (int dz = -2; dz <= 2; dz += 2) {
            int x = (int) Math.floor(BOT.getX()) + dx, y = (int) Math.floor(BOT.getY()), z = (int) Math.floor(BOT.getZ()) + dz;
            while (y > 0 && !ground.at(x, y, z).full() && ground.at(x, y, z) != Kind.LAVA) y--;
            if (ground.at(x, y, z) == Kind.LAVA) return true;
        }
        return false;
    }

    private void leave(String why, String next, Runnable how) {
        if (!out.isEmpty()) return;
        witness.happened(Moment.Kind.LOGGED_OUT, "Logged out: " + why);
        out = why;
        ordered = launching = false;
        tell("Logged out: " + why + ". " + next);
        how.run();
    }

    private void tell(String text) {
        warning = text;
        warn(text);
        EXECUTOR.execute(() -> DISCORD.sendEmbedMessage(DiscordBot.mentionAccountOwner(), Embed.builder().title("Zenith Pilot").description(text).errorColor()));
    }

    // ---- packets ----

    @Override
    public PacketHandlerCodec registerClientPacketHandlerCodec() {
        return PacketHandlerCodec.clientBuilder()
            .setId("zenith-pilot-fly")
            // After Zenith's own handlers for what comes in, and before them for what goes out.
            .setPriority(-100)
            .state(ProtocolState.GAME, PacketHandlerStateCodec.clientBuilder()
                .inbound(ClientboundLevelChunkWithLightPacket.class, (p, s) -> {
                    arrivals.came(p.getX(), p.getZ(), System.currentTimeMillis());
                    if (config.recordMoveBacks) recorder.chunk(p.getX(), p.getZ());
                    wings.heard();
                    s.executeInEventLoop(() -> wings.came(p.getX(), p.getZ()));
                    return p;
                })
                .inbound(ClientboundForgetLevelChunkPacket.class, (p, s) -> {
                    arrivals.left(p.getX(), p.getZ());
                    s.executeInEventLoop(() -> wings.left(p.getX(), p.getZ()));
                    return p;
                })
                .inbound(ClientboundBlockUpdatePacket.class, (p, s) -> {
                    wings.heard();
                    s.executeInEventLoop(() -> wings.changed(p.getEntry().getX(), p.getEntry().getY(), p.getEntry().getZ()));
                    return p;
                })
                .inbound(ClientboundSectionBlocksUpdatePacket.class, (p, s) -> {
                    wings.heard();
                    s.executeInEventLoop(() -> { for (var e : p.getEntries()) wings.changed(e.getX(), e.getY(), e.getZ()); });
                    return p;
                })
                .inbound(ClientboundRespawnPacket.class, (p, s) -> {
                    arrivals.forget();
                    wings.heard();
                    s.executeInEventLoop(wings::joined);
                    return p;
                })
                .inbound(ClientboundPingPacket.class, (p, s) -> {
                    wings.heard();
                    arrivals.ping(p.getId());
                    if (config.recordMoveBacks) recorder.ping();
                    pongs.ping(p.getId(), s);
                    return p;
                })
                .inbound(ClientboundSetTimePacket.class, (p, s) -> {
                    wings.heard();
                    return p;
                })
                .inbound(ClientboundSetEntityDataPacket.class, (p, s) -> {
                    wings.heard();
                    if (p.getEntityId() != CACHE.getPlayerCache().getEntityId() || glide(p) == null) return p;
                    steady.told(glide(p));
                    if (glide(p)) return p;
                    pongs.glideEnded();
                    if (config.recordMoveBacks) recorder.glideEnded();
                    return p;
                })
                .inbound(ClientboundSetEntityMotionPacket.class, (p, s) -> {
                    wings.heard();
                    if (p.getEntityId() != CACHE.getPlayerCache().getEntityId()) return p;
                    steady.pushed();
                    if (config.recordMoveBacks) recorder.push(p.getMotionX(), p.getMotionY(), p.getMotionZ());
                    return p;
                })
                .inbound(ClientboundExplodePacket.class, (p, s) -> {
                    if (p.getPlayerKnockback() != null) steady.pushed();
                    return p;
                })
                .inbound(ClientboundPlayerPositionPacket.class, (p, s) -> {
                    wings.heard();
                    pongs.teleport(s);
                    s.executeInEventLoop(() -> pulled(p));
                    return p;
                })
                .outbound(ServerboundPongPacket.class, (p, s) -> {
                    if (pongs.keepsBack(p.getId())) return null;
                    arrivals.answered(p.getId());
                    if (config.recordMoveBacks) recorder.pong();
                    return p;
                })
                .outbound(ServerboundAcceptTeleportationPacket.class, (p, s) -> {
                    trail.teleported();
                    steady.teleported();
                    movedBack++;
                    pongs.teleportAnswered();
                    return p;
                })
                .outbound(ServerboundPlayerInputPacket.class, (p, s) -> {
                    steady.inputSent(p.isJump());
                    return p;
                })
                .outbound(ServerboundMovePlayerPosPacket.class, (p, s) -> {
                    trail.moved(p.getX(), p.getY(), p.getZ(), p.isOnGround());
                    return p;
                })
                .outbound(ServerboundMovePlayerPosRotPacket.class, (p, s) -> {
                    trail.moved(p.getX(), p.getY(), p.getZ(), p.isOnGround());
                    return p;
                })
                .build())
            .build();
    }

    /** Whether we glide, or null when it isn't about that. */
    private static Boolean glide(ClientboundSetEntityDataPacket p) {
        for (var m : p.getMetadata()) if (m.getId() == 0 && m.getValue() instanceof Byte b) return (b & 0x80) != 0;
        return null;
    }

    /** The server moved us back. */
    private void pulled(ClientboundPlayerPositionPacket p) {
        wings.movedBack();
        if (!flying || sinceJoin < JOIN_WAIT) return;
        if (config.recordMoveBacks) recorder.movedBack(p.getX(), p.getY(), p.getZ(), p.getId() < 0);
        watch.pulled();
    }

    private void restNews() {
        String why = watch.news();
        if (why != null) info(why + ", so it wears the elytra normally for " + watch.rest() / 20 + " seconds.");
        String last = watch.stopped();
        if (last != null) tell("Saving the elytra with the chestplate has stopped working. " + last + ". It flies on with the elytra on, which costs about 18 durability a minute, and tries again every 10 minutes or sooner."
            + " To stop that, turn it off on the website or with: pilot swap off. This is only told once, until it has worked well again.");
    }

    // ---- what others see ----

    private void look() {
        var p = CACHE.getPlayerCache();
        var me = p.getThePlayer();
        int flown = Proxy.getInstance().hasActivePlayer() ? (Bag.elytra(Bag.worn()) ? Bag.CHEST : -1) : steady.flownWith();
        boolean player = Proxy.getInstance().hasActivePlayer();
        // Somebody looks after it. It doesn't take off or leave because of that once they are gone.
        if (player) ground.playedOn();
        state = new PilotState("", true, false, 0, player, Steady.gliding(), paused, "minecraft:" + World.getCurrentDimension().name(), p.getX(), p.getY(), p.getZ(), p.getYaw(),
                blocksPerSecond, me.getHealth(), me.getFood(), goodElytras(), flown < 0 ? 0 : Bag.left(Bag.item(flown)), Bag.count(Bag::rocket), Bag.count(Bag::totem), "", "");
        if (++looks % 20 == 1) {
            items = Bag.all();
            heldSlot = Bag.held();
        }
        if (!player) witness.tick(state, doing, trip.part(), flying && course != null && !ground.busy() && !trip.deep() ? turns : null, ground.comesDown() || trip.comesDown(), missingTicks, steady, movedBack, ground.knowsHealth());
        if (config.logFlight && !player && flying && ticks % 20 == 0) info("fly y={} v={} vy={} pitch={} yaw={} dur={} elytras={} rockets={} food={} hp={} plate={} rounds={} missed={} pulls={} bursts={} waited={} ahead={} x={} z={} ping={} | {}",
                Math.round(BOT.getY()), Math.round(blocksPerSecond * 10) / 10.0, Math.round(BOT.getVelocity().getY() * 100) / 100.0, Math.round(BOT.getPitch()), Math.round(BOT.getYaw()),
                state.elytraDurability(), state.goodElytras(), state.rockets(), state.food(), state.health(), steady.plate(), steady.rounds(), steady.missed(), watch.pulls(), watch.bursts(), waited, ahead(SEE_AHEAD), Math.round(BOT.getX()), Math.round(BOT.getZ()), Glider.pings(), doing);
    }
}
