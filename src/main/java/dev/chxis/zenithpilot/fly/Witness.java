package dev.chxis.zenithpilot.fly;

import com.zenith.Proxy;
import com.zenith.cache.data.chunk.Chunk;
import com.zenith.cache.data.entity.Entity;
import com.zenith.cache.data.entity.EntityLiving;
import com.zenith.cache.data.entity.EntityPlayer;
import com.zenith.feature.player.World;
import com.zenith.mc.block.BlockRegistry;
import dev.chxis.zenithpilot.Config;
import dev.chxis.zenithpilot.core.Moment;
import dev.chxis.zenithpilot.core.Moment.Kind;
import dev.chxis.zenithpilot.core.PilotState;
import dev.chxis.zenithpilot.moment.Moments;
import dev.chxis.zenithpilot.moment.Plain;
import dev.chxis.zenithpilot.moment.Tape;
import dev.chxis.zenithpilot.moment.Tick;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static com.zenith.Globals.*;

/**
 * Looks on, once per tick, for the recordings of bad moments. Nothing here decides anything or changes anything in the game,
 * and whatever goes wrong here stays here and is told once.
 */
final class Witness {
    /** Ticks between two looks at the monsters, at the blocks, and at who is there. */
    private static final int MONSTERS_EVERY = 4, BLOCKS_EVERY = 10, NAMES_EVERY = 200;
    private static final int NEAR = 64, MOST = 12;
    private static final Set<Integer> BEDROCK = IntStream.rangeClosed(BlockRegistry.BEDROCK.minStateId(), BlockRegistry.BEDROCK.maxStateId()).boxed().collect(Collectors.toSet());
    /** Someone wanted these, or Zenith stops. */
    private static final Set<String> ASKED = Set.of("Manual Disconnect", "System Disconnect", "Max Playtime Disconnect", "Login Failed", "Server closed.", "Proxy shutting down");

    private final Config.Fly config;
    private final Tape tape = new Tape();
    private final Moments moments;
    private final Moments.Once problem;
    private volatile Set<String> names = Set.of();
    private List<Tick.Near> monsters = List.of();
    private String by = "";
    private int ticks, hurts;
    private double tps = 20;

    Witness(Config.Fly config, Path folder) {
        this.config = config;
        problem = new Moments.Once((text, e) -> MODULE_LOG.warn("{}. The flight goes on as always", text, e));
        moments = new Moments(folder, problem, m -> MODULE_LOG.info("Recorded a bad moment: {}", m.words()));
    }

    List<Moment> all() { return moments.all(); }

    private void safely(Runnable look) {
        try {
            look.run();
        } catch (Throwable e) {
            problem.accept("Looking on for the recordings failed", e);
        }
    }

    /**
     * Once per tick, while nobody plays.
     * @param off   see {@link Tick}, and the ones after it too
     */
    void tick(PilotState s, String doing, String leg, Float off, boolean lands, int waits, Steady steady, int backs, boolean known) {
        safely(() -> {
            // In the queue nothing can happen that says anything about the flight.
            if (!config.recordBadMoments || Proxy.getInstance().isInQueue()) {
                tape.leave();
                return;
            }
            if (ticks % NAMES_EVERY == 0) names();
            if (ticks % MONSTERS_EVERY == 0) {
                monsters = monsters();
                tps = TPS.getTPSValue();
            }
            var v = BOT.getVelocity();
            var me = CACHE.getPlayerCache().getThePlayer();
            save(tape.tick(new Tick(System.currentTimeMillis(), World.getCurrentDimension().name(), BOT.getX(), BOT.getY(), BOT.getZ(), v.getX(), v.getY(), v.getZ(), BOT.getYaw(), BOT.getPitch(), off,
                BOT.isOnGround() && FlyModule.standing(), s.gliding(), steady.plate(), lands, waits, steady.rounds(), backs, known, me.getHealth(), golden(me), s.food(), hurts, by,
                s.elytraDurability(), wears(), s.rockets(), s.totems(), s.goodElytras(), leg, doing, tps, monsters, ticks % BLOCKS_EVERY == 0 ? around() : null)));
            ticks++;
        });
    }

    /** Something that can't be seen from the ticks. Only the first sentence of the text, as the others tell people what to do. */
    void happened(Kind kind, String text) {
        if (config.recordBadMoments) safely(() -> tape.happened(kind, Plain.text(text.split("\\. (?=[A-Z])", 2)[0], names()), System.currentTimeMillis()));
    }

    /** @param type the kind of damage, and who did it or null */
    void hurt(String type, Entity who) {
        safely(() -> {
            hurts++;
            by = who == null ? "by " + type.substring(type.indexOf(':') + 1).replace('_', ' ') : (GroundWork.name(who).matches("[aeiou].*") ? "from an " : "from a ") + GroundWork.name(who);
        });
    }

    /** Nothing comes after this, so what is there is written now. */
    void left(String text, boolean asked) {
        safely(() -> {
            String reason = text == null ? "" : text;
            if (config.recordBadMoments && !asked && !ASKED.contains(reason)) {
                if (reason.startsWith(HEALTH)) tape.happened(Kind.LOGGED_OUT, Plain.text("Logged out by Zenith: " + reason.substring(HEALTH.length()).strip(), names()), System.currentTimeMillis());
                else tape.happened(Kind.DISCONNECTED, Plain.text(reason.isBlank() ? "Lost the connection" : "Lost the connection: " + reason, names()), System.currentTimeMillis());
            }
            stop();
        });
    }
    private static final String HEALTH = "[AutoDisconnect]";

    /** A player goes on from here, or it isn't in the world any more. */
    void stop() { safely(() -> save(tape.leave())); }

    private void save(Tape.Stretch s) { if (s != null) moments.save(s, names(), BEDROCK, BlockRegistry.OBSIDIAN.minStateId()); }

    /** Everyone on the server, and the account. At the end of a connection nobody is in the list any more, and then it is who was there before. */
    private Set<String> names() {
        var all = new HashSet<String>();
        for (var e : CACHE.getTabListCache().getEntries()) if (e.getName() != null) all.add(e.getName());
        if (all.isEmpty()) all.addAll(names);
        if (CONFIG.authentication.username != null) all.add(CONFIG.authentication.username);
        return names = all;
    }

    private static float golden(EntityLiving me) {
        Float extra = me.getMetadataValue(15, MetadataTypes.FLOAT, Float.class);
        return extra == null ? 0 : extra;
    }

    private static List<Integer> wears() { return List.of(id(Bag.HEAD), id(Bag.CHEST), id(Bag.LEGS), id(Bag.FEET), id(Bag.OFFHAND), id(Bag.held())); }
    private static int id(int slot) {
        ItemStack s = Bag.item(slot);
        return s == null ? 0 : s.getId();
    }

    /** What could hurt it, and players, the nearest first. */
    private static List<Tick.Near> monsters() {
        var all = new ArrayList<Tick.Near>();
        var me = CACHE.getPlayerCache().getThePlayer();
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (e == me) continue;
            double x = e.getX() - BOT.getX(), y = e.getY() - BOT.getY(), z = e.getZ() - BOT.getZ(), d = Math.sqrt(x * x + y * y + z * z);
            boolean player = e instanceof EntityPlayer;
            if (d < NEAR && (player || GroundWork.monster(e))) all.add(new Tick.Near(player ? "a player" : GroundWork.name(e), d, Math.toDegrees(Math.atan2(-x, z)), y, e instanceof EntityLiving l && !player && GroundWork.angry(l)));
        }
        all.sort(Comparator.comparingDouble(Tick.Near::blocks));
        return all.size() > MOST ? List.copyOf(all.subList(0, MOST)) : all;
    }

    private static Tick.Cube around() {
        int side = Tick.Cube.SIDE, high = Tick.Cube.HIGH, fromX = (int) Math.floor(BOT.getX()) - side / 2, fromY = (int) Math.floor(BOT.getY()) - Tick.Cube.BELOW, fromZ = (int) Math.floor(BOT.getZ()) - side / 2;
        var states = new short[side * side * high];
        for (int z = 0; z < side; z++) for (int x = 0; x < side; x++) {
            Chunk c = CACHE.getChunkCache().get(fromX + x >> 4, fromZ + z >> 4);
            for (int y = 0; y < high; y++) states[(y * side + z) * side + x] = c == null ? -1 : (short) c.getBlockStateId(fromX + x, fromY + y, fromZ + z);
        }
        return new Tick.Cube(fromX, fromY, fromZ, states);
    }
}
