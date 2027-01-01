package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.EntityStandard;
import com.zenith.feature.player.ClickTarget;
import com.zenith.feature.player.Input;
import com.zenith.feature.player.InputRequest;
import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.ground.Blocks;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Frame;
import dev.chxis.zenithpilot.ground.Kind;
import dev.chxis.zenithpilot.ground.SkyServer;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.Pose;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ObjectEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerState;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundPlayerCommandPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemOnPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemPacket;

import java.nio.file.Path;
import java.util.OptionalInt;
import java.util.UUID;

import static com.zenith.Globals.*;

/**
 * The whole module against {@link SkyServer}: orders, trip and ground work are the real ones, and what they send and press
 * goes to the simulator. Only Zenith's own movement is left out, that is the simulator's.
 */
final class SkyClient {
    static final int FLOOR = 40, ROOF = 124;

    final FakeClient c;
    SkyServer server;
    boolean nether;
    /** The first free block over the land. */
    int land = FLOOR;
    /** The last free block under the roof of the nether. */
    int roof = ROOF;
    int ticks;
    /** Zenith's AntiAFK, but it wants to walk in every tick instead of every 20 seconds. */
    boolean antiAfk;
    /** Of the platform, once it stands there. */
    double floor;
    /** The least height it had, and whether a chestplate was ever on. */
    double lowest = 1000;
    boolean plate;

    SkyClient(Path folder) {
        c = new FakeClient(folder);
        c.config.skyPortal = true;
        c.pack();
        // Where it can reach them without the clicks that a real server answers.
        c.put(37, "obsidian", SkyServer.OBSIDIAN);
        c.put(20, "obsidian", 0);
        c.put(38, "netherrack", SkyServer.FILLER);
        c.put(30, "netherrack", 0);
        c.put(39, "flint_and_steel", 1);
        c.put(27, "flint_and_steel", 0);
        c.put(40, "netherite_pickaxe", 1);
        c.put(41, "firework_rocket", 64);
        c.put(42, "enchanted_golden_apple", 64);
    }

    /** In a glide over flat land. In the nether there is a roof, and under it nothing else. */
    void world(boolean nether, double y, long seed, int ms) {
        this.nether = nether;
        int stone = BlockRegistry.STONE.minStateId(), rack = BlockRegistry.NETHERRACK.minStateId();
        c.world(nether, 9, (x, h, z) -> h < land ? nether ? rack : stone : nether && h > roof ? rack : 0);
        Blocks all = new Blocks() {
            @Override public Kind at(int x, int h, int z) { return h < land || nether && h > roof ? Kind.GROUND : Kind.AIR; }
            @Override public int top(int x, int z) { return nether ? 128 : land; }
        };
        server = new SkyServer(all, seed, ms);
        server.start(-40, y, 8.5, 1.5, 0, 0);
        see();
    }

    void step() {
        ticks++;
        int from = c.sent.size();
        ((NetherWings) FakeClient.get(c.fly, "wings")).heard();
        c.call("first");
        if (antiAfk) INPUTS.submit(InputRequest.builder().owner(this).priority(5000).yaw(ticks / 200 * 90f).input(Input.builder().pressingForward(true).build()).build());
        c.call("tick");
        if (FakeClient.get(c.fly.ground(), "order") instanceof Object o && FakeClient.get(o, "frame") instanceof Frame f) server.frame(f);
        boolean starts = false; // the glide, which the server takes without the jump key
        for (var p : c.sent.subList(from, c.sent.size()).toArray()) {
            starts |= p instanceof ServerboundPlayerCommandPacket s && s.getState() == PlayerState.START_ELYTRA_FLYING;
            if (p instanceof ServerboundUseItemOnPacket u)
                server.click(u.getX(), u.getY(), u.getZ(), u.getFace().ordinal(), u.getCursorX(), u.getCursorY(), u.getCursorZ(), ItemRegistry.REGISTRY.get(Bag.item(Bag.held()).getId()).name(), u.getSequence());
            if (p instanceof ServerboundUseItemPacket && Bag.rocket(Bag.item(Bag.held()))) server.rocket();
        }
        var request = (InputRequest) FakeClient.get(INPUTS, "currentMovementInputRequest");
        FakeClient.set(INPUTS, "currentMovementInputRequest", FakeClient.get(INPUTS, "DEFAULT_MOVEMENT_INPUT_REQUEST"));
        var in = request == null ? null : request.input();
        // The module takes the land away from Zenith for a tick to stand still.
        boolean moves = CACHE.getChunkCache().get((int) Math.floor(server.x()) >> 4, (int) Math.floor(server.z()) >> 4) != null;
        if (moves) server.boost();
        else server.boost = Math.max(0, server.boost - 1);
        if (!moves) server.stands();
        else server.tick(request == null || request.yaw() == null ? BOT.getYaw() : request.yaw(), request == null || request.pitch() == null ? BOT.getPitch() : request.pitch(),
            in != null && in.isPressingForward(), in != null && in.isJumping(), in != null && in.isSneaking(),
            in != null && in.isLeftClick() && in.getClickTarget() instanceof ClickTarget.BlockPosition b ? new int[]{(int) FakeClient.get(b, "x"), (int) FakeClient.get(b, "y"), (int) FakeClient.get(b, "z")} : null, starts || in != null && in.isJumping());
        see();
        c.call("moved");
        c.call("look");
        CACHE.getPlayerCache().getThePlayer().setHealth(c.health);
        searched();
    }

    /** Ways are looked for on another thread. A real tick is long enough for that, but here hundreds would pass meanwhile, and more of them the busier the PC is. */
    private void searched() {
        Object flight = FakeClient.get(FakeClient.get(c.fly, "wings"), "flight");
        if (flight == null) return;
        Object router = FakeClient.get(flight, "router");
        var found = (java.util.concurrent.atomic.AtomicReference<?>) FakeClient.get(router, "found");
        for (long end = System.nanoTime() + 10_000_000_000L; (boolean) FakeClient.get(router, "busy") && found.get() == null && System.nanoTime() < end; ) Thread.onSpinWait();
    }

    /** The client sees each rocket that pushes it, and the wings look for that. Without it they take every rocket for a dud and go on firing. */
    private void rocket() {
        var all = CACHE.getEntityCache().getEntities();
        if (server.boost <= 0) all.remove(ROCKET);
        else if (!all.containsKey(ROCKET)) {
            var e = new EntityStandard();
            e.setEntityType(EntityType.FIREWORK_ROCKET).setEntityId(ROCKET).setUuid(new UUID(0, ROCKET));
            e.setX(server.x()).setY(server.y()).setZ(server.z());
            e.getMetadata().put(9, new ObjectEntityMetadata<>(9, MetadataTypes.OPTIONAL_VARINT, OptionalInt.of(CACHE.getPlayerCache().getEntityId())));
            CACHE.getEntityCache().add(e);
        }
    }
    private static final int ROCKET = 4242;

    /** What the server tells and Zenith works out. */
    void see() {
        rocket();
        server.blocks().forEach((cell, name) -> c.block(cell.x(), cell.y(), cell.z(), name));
        CACHE.getPlayerCache().setX(server.x()).setY(server.y()).setZ(server.z()).setYaw(server.yaw()).setPitch(server.pitch());
        BOT.syncFromCache(true);
        c.glide(server.gliding());
        BOT.getVelocity().set(server.vx(), server.vy(), server.vz());
        FakeClient.set(BOT, "onGround", server.onGround());
        FakeClient.set(BOT, "pose", server.gliding() ? Pose.FALL_FLYING : server.sneaks() ? Pose.SNEAKING : Pose.STANDING);
        FakeClient.set(c.fly.ground(), "answered", server.answered());
        FakeClient.set(c.fly.ground(), "silent", 0);
        c.put(37, "obsidian", server.obsidian());
        c.put(38, "netherrack", server.filler());
        lowest = Math.min(lowest, server.y());
        plate |= Bag.chestplate(Bag.worn());
    }

    boolean inPortal() { return at(server.x(), server.y(), server.z()) == Kind.PORTAL; }
    private Kind at(double x, double y, double z) { return c.fly.ground().at(Cell.at(x, y + 0.01, z)); }
}
