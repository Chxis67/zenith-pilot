package dev.chxis.zenithpilot.fly;

import com.zenith.Proxy;
import com.zenith.cache.CacheResetType;
import com.zenith.cache.data.chunk.Chunk;
import com.zenith.cache.data.entity.EntityLiving;
import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.dimension.DimensionRegistry;
import com.zenith.mc.item.ItemRegistry;
import com.zenith.network.client.ClientSession;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.trip.Trip;
import dev.chxis.zenithpilot.world.FakeChunk;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.network.tcp.TcpConnectionManager;
import org.geysermc.mcprotocollib.protocol.MinecraftProtocol;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ByteEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.IntEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.GameMode;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static com.zenith.Globals.*;

/** The flying module in Zenith's real caches, with a flat world and a connection that goes nowhere. Only one at a time. */
final class FakeClient {
    static final int FLOOR = 64;

    /** What was handed to the client's thread and hasn't run yet. */
    final Deque<Runnable> waiting = new ArrayDeque<>();
    /** Whether that runs at once. */
    boolean atOnce = true;
    boolean connected = true, online = true;
    /** Reasons are in {@link FlyModule#state()}. 0 is for good. */
    final List<Integer> outs = new ArrayList<>();
    final List<Packet> sent = new ArrayList<>();
    /** What the server says after each tick. */
    float health = 20;
    final Config.Fly config = new Config.Fly();
    final FlyModule fly;

    FakeClient(Path folder) {
        config.ground = config.fightMonsters = true;
        set(Proxy.getInstance(), "client", new ClientSession("localhost", 1, "0.0.0.0", new MinecraftProtocol("Some_One"), new TcpConnectionManager()) {
            @Override public boolean isConnected() { return connected; }
            @Override public boolean isOnline() { return online; }
            @Override public void sendAsync(Packet p) { sent.add(p); }
            @Override public void executeInEventLoop(Runnable work) {
                if (atOnce) work.run();
                else waiting.add(work);
            }
        });
        queue(false);
        CACHE.reset(CacheResetType.FULL);
        CACHE.getEntityCache().getEntities().clear();
        set(BOT, "isTouchingLava", false);
        set(BOT, "startedUsingItem", false);
        // A flight in another test may have left it lying. Zenith itself sets it in every tick.
        set(BOT, "pose", org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.Pose.STANDING);
        fly = new FlyModule(config, folder.resolve("records"));
        fly.onDanger(() -> outs.add(0));
        fly.onStranger(outs::add);
        set(fly.ground(), "healthKnown", true);
        CACHE.getPlayerCache().setGameMode(GameMode.SURVIVAL);
        CACHE.getPlayerCache().getThePlayer().setUuid(new java.util.UUID(1, 1));
        world(false);
        put(45, "totem_of_undying", 1);
    }

    /** What the server does on the way through a portal, or at the login. */
    void world(boolean nether) { world(nether, 3, (x, y, z) -> y < FLOOR ? BlockRegistry.STONE.minStateId() : 0); }

    /** @param chunks each way, @param land by height in the world and not in the chunk */
    void world(boolean nether, int chunks, FakeChunk.Blocks land) {
        CACHE.getChunkCache().getCache().clear();
        CACHE.getChunkCache().setCurrentDimension((nether ? DimensionRegistry.THE_NETHER : DimensionRegistry.OVERWORLD).get());
        int bottom = CACHE.getChunkCache().getMinSection() * 16;
        for (int x = -chunks; x <= chunks; x++) for (int z = -chunks; z <= chunks; z++)
            CACHE.getChunkCache().getCache().put(Chunk.chunkPosToLong(x, z), new Chunk(x, z, FakeChunk.make(CACHE.getChunkCache().getSectionsCount(), true, 0, (bx, y, bz) -> land.at(bx, y + bottom, bz)),
                CACHE.getChunkCache().getMaxSection(), CACHE.getChunkCache().getMinSection(), new ArrayList<>(), null));
        at(8.5, FLOOR, 8.5);
    }

    void at(double x, double y, double z) {
        CACHE.getPlayerCache().setX(x).setY(y).setZ(z);
        BOT.syncFromCache(true);
        set(BOT, "onGround", y == Math.floor(y) && FlyModule.standing());
    }

    void block(int x, int y, int z, String name) { CACHE.getChunkCache().updateBlock(x, y, z, BlockRegistry.REGISTRY.get(name).minStateId()); }

    /** Lit, and the account stands in it. */
    void portal() {
        for (int x = 7; x <= 10; x++) for (int y = FLOOR - 1; y <= FLOOR + 3; y++)
            block(x, y, 8, x == 7 || x == 10 || y == FLOOR - 1 || y == FLOOR + 3 ? "obsidian" : "nether_portal");
        at(8.5, FLOOR, 8.5);
    }

    void put(int slot, String item, int count) {
        CACHE.getPlayerCache().setInventorySlot(0, count == 0 ? null : new ItemStack(ItemRegistry.REGISTRY.get(item).id(), count), slot);
    }

    /** An elytra on its back that can take so much. */
    void wearElytra(int left) {
        var parts = new DataComponents(new java.util.HashMap<>());
        parts.put(DataComponentTypes.DAMAGE, 432 - left);
        CACHE.getPlayerCache().setInventorySlot(0, new ItemStack(ItemRegistry.ELYTRA.id(), 1, parts), 6);
    }

    /** Everything a trip needs, and more. */
    void pack() {
        put(6, "elytra", 1);
        for (int i = 9; i < 13; i++) put(i, "elytra", 1);
        put(13, "firework_rocket", 64);
        for (int i = 14; i < 20; i++) put(i, "firework_rocket", 64);
        put(20, "obsidian", 64);
        put(21, "enchanted_golden_apple", 64);
        put(22, "golden_carrot", 64);
        for (int i = 23; i < 27; i++) put(i, "totem_of_undying", 1);
        put(27, "flint_and_steel", 1);
        put(28, "netherite_pickaxe", 1);
        put(29, "netherite_chestplate", 1);
        put(30, "netherrack", 64);
    }

    /** Whether the server has it in a glide. */
    void glide(boolean on) {
        CACHE.getPlayerCache().getThePlayer().getMetadata().put(0, new ByteEntityMetadata(0, MetadataTypes.BYTE, (byte) (on ? 0x80 : 0)));
        BOT.getVelocity().set(on ? 1.5 : 0, 0, 0);
    }

    /** Whether the server has told the health since the last portal or login. */
    void know(boolean health) {
        set(fly.ground(), "healthKnown", health);
        set(fly.ground(), "healthWait", 0);
    }

    /** As dark as at night, for the ones that come then. */
    void thunder() {
        set(CACHE.getChunkCache(), "isRaining", true);
        set(CACHE.getChunkCache(), "thunderStrength", 1f);
    }

    /** It hits, and the server tells that and the health. @param by what does it, or -1 for a fall or fire */
    void hit(int by, float takes) {
        health -= takes;
        CACHE.getPlayerCache().getThePlayer().setHealth(health);
        if (by >= 0) fly.hit(by);
    }

    /** Something a creeper tells before it goes off. */
    void swell(int id) { ((EntityLiving) CACHE.getEntityCache().get(id)).getMetadata().put(16, new IntEntityMetadata(16, MetadataTypes.INT, 1)); }

    void burn() { CACHE.getPlayerCache().getThePlayer().getMetadata().put(0, new ByteEntityMetadata(0, MetadataTypes.BYTE, (byte) 1)); }

    /** As long as nothing moves it, it stays in there. */
    void lava() { set(BOT, "isTouchingLava", true); }

    void totem() { set(fly, "netherPop", true); }

    void monster(double x, double y, double z) { monster(EntityType.HOGLIN, x, y, z); }

    void monster(EntityType type, double x, double y, double z) { monster(type, 77, x, y, z, false); }

    /** @param angry after someone, as the server tells it */
    void monster(EntityType type, int id, double x, double y, double z, boolean angry) {
        var e = new EntityLiving();
        e.setEntityId(id).setEntityType(type).setX(x).setY(y).setZ(z);
        if (angry) e.getMetadata().put(15, new ByteEntityMetadata(15, MetadataTypes.BYTE, (byte) 4));
        CACHE.getEntityCache().add(e);
    }

    Trip.Saved saved() { return ((Trip) get(fly.tripWork(), "trip")).saved(); }
    void leg(Trip.Leg leg) { saved().leg = leg; }

    void queue(boolean in) { set(Proxy.getInstance(), "inQueue", in); }

    void tick(int times) {
        for (int i = 0; i < times; i++) {
            ((NetherWings) get(fly, "wings")).heard();
            call("tick");
            call("look");
            CACHE.getPlayerCache().getThePlayer().setHealth(health);
        }
    }

    void call(String method) {
        try {
            Method m = FlyModule.class.getDeclaredMethod(method);
            m.setAccessible(true);
            m.invoke(fly);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e.getCause() == null ? e : e.getCause());
        }
    }

    /** Another connection, seen from the module. */
    void joinAgain() {
        call("handOver");
        fly.tripWork().login();
        call("connected");
        call("takeOver");
        fly.ground().forget();
        call("look");
    }

    /** Orders may take another thread on the way. */
    void settle() {
        try {
            EXECUTOR.submit(() -> { }).get();
            Thread.sleep(20);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** Everything is written, so the folder can go. The threads for files keep the module alive, so the ticks it remembers go here. */
    void end() {
        fly.witness().stop();
        ((Disk) get(fly.ground(), "disk")).awaitDone();
        ((Disk) get(fly.tripWork(), "disk")).awaitDone();
        recorded();
    }

    /** The bad moments so far, the newest first. */
    List<Moment> recorded() {
        ((dev.chxis.zenithpilot.moment.Moments) get(fly.witness(), "moments")).awaitDone();
        return fly.moments();
    }

    /** What Zenith tells the module, in the order of their priorities. */
    @SuppressWarnings("unchecked")
    void event(Object e) {
        fly.registerEvents().stream().filter(c -> c.eventClass() == e.getClass()).sorted(java.util.Comparator.comparingInt(c -> -c.priority())).forEach(c -> ((java.util.function.Consumer<Object>) c.handler()).accept(e));
    }

    String doing() { return fly.state().doing(); }

    String warning() { return (String) get(fly, "warning"); }

    static Object get(Object of, String name) {
        try {
            return field(of, name).get(of);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    static void set(Object of, String name, Object value) {
        try {
            field(of, name).set(of, value);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    private static Field field(Object of, String name) {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) for (Field f : c.getDeclaredFields()) if (f.getName().equals(name)) {
            f.setAccessible(true);
            return f;
        }
        throw new AssertionError("No " + name);
    }
}
