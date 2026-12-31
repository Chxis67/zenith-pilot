package dev.chxis.zenithpilot.fly;

import com.zenith.Proxy;
import com.zenith.util.math.MathHelper;
import dev.chxis.stashfinder.pitch.Pitch40Logic;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;

import java.util.OptionalInt;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;

/** Flies with {@link Pitch40Logic}: where to look up or down, when to use a rocket, and how far it may turn. */
final class Glider {
    enum Status {
        FLYING,
        /** Can't get back up by itself, and a rocket is on its way. */
        ROCKET,
        /** Can't get back up by itself, and there is no rocket to use. */
        NO_ROCKET,
        /** Fell out of the glide and it hasn't been started again. FALLING is when the ground is close. */
        LOST, FALLING
    }

    private static final int LOST_TICKS = 40, GROUND_IN_TICKS = 50;
    /** A rocket that pushes gives at least this speed the way we look, almost at once. */
    private static final double PUSHED = 1.0;
    private static final int PUSH_TICKS = 2, PUSH_WAIT = 40;
    /** With an elytra on for less than this the server may ignore a rocket, so look sooner whether it is there. */
    private static final int FRESH = 10, FRESH_WAIT = 10;
    /** Every rocket burns for at least 20 ticks, unless it bursts early. */
    private static final int SHORTEST_BURN = 15, BURSTS_MAX = 3;
    /** Headings between these, in degrees past a multiple of 90, make rockets burst. */
    private static final float CLEAR_FROM = 60, CLEAR_TO = 88, SWITCH_BELOW = 66, SWITCH_ABOVE = 82, TURN_STEP = 4;
    /** One that worked made us climb this fast. */
    private static final double PROVEN = 0.5;
    private static final int USELESS_MAX = 5;
    /** After flying this long without trouble, rockets that failed get another chance. */
    private static final int CALM_TICKS = 600;

    private final Pitch40Logic logic = new Pitch40Logic();
    private final Ground ground = new Ground();
    private boolean started;
    private Pitch40Logic.Output last;
    private int lost, used, worn, calm;
    /** Ticks since a rocket was used that hasn't pushed yet, or -1. */
    private int unproven = -1;
    /** Whether that one was used with an elytra just put on. */
    private boolean fresh;
    /** Rockets in a row that did nothing. */
    private int useless;
    private int rocketSeen, bursts, sinceFired, burnTicks;
    /** Degrees turned away from where we want to go, and whether to the lower end of the headings to avoid. */
    private float turned;
    private boolean less;
    private boolean launching;
    private int launchWait;

    boolean started() { return started; }
    boolean climbingBack() { return started && logic.climbingBack(); }
    /** Rockets push or are about to, and the server ignores them without an elytra on. */
    boolean needsElytra() { return started && (logic.rocketClimbing() || last != null && last.phase() == Pitch40Logic.Phase.ROCKET); }
    void rocketClimb(boolean on) { logic.rocketClimb(on); }
    /** Straight from the ground: steeply up with one rocket after the other, whatever is below. */
    void launch(boolean on) {
        launching = on;
        launchWait = 0;
        if (!on) logic.start(BOT.getPitch());
    }
    boolean rocketClimbing() { return logic.rocketClimbing(); }
    int used() { return used; }
    /** A rocket is there, or one was used just now. */
    boolean pushed() { return rocketSeen > 0 || unproven >= 0; }
    double turnLimit() { return last == null ? 3 : last.turnLimit(); }
    float turned() { return turned; }
    float pitch() { return (float) last.pitch(); }
    /** Blocks of free space below. */
    double room() { return ground.room(); }

    void start() {
        logic.start(BOT.getPitch());
        started = true;
    }

    void stop() {
        started = launching = false;
        last = null;
        lost = worn = calm = useless = rocketSeen = bursts = 0;
        unproven = -1;
        turned = 0;
        logic.rocketClimb(false);
    }

    /**
     * Once per tick in the air, before the account moves.
     * @param lower      height to pull up at
     * @param useRockets whether it may use one
     * @param gliding    whether we glide
     * @param elytraOn   whether the server sees the elytra on us
     */
    Status tick(double lower, boolean useRockets, boolean gliding, boolean elytraOn) {
        var v = BOT.getVelocity();
        double speed = v.horizontalDistance();
        ground.read(BOT.getX(), BOT.getY(), BOT.getZ(), v.getX(), v.getZ(), BOT.getYaw());
        boolean boosted = boosted();
        if (launching) {
            boolean next = gliding && rocketSeen == 0 && --launchWait <= 0;
            if (next) launchWait = PUSH_WAIT;
            last = new Pitch40Logic.Output(Runway.PITCH, Pitch40Logic.Phase.ROCKET, next, false, 0);
        } else last = logic.tick(lower, new Pitch40Logic.State(BOT.getY(), speed, v.getY(), BOT.getPitch(), gliding, boosted), ground::top);
        turnForRockets();
        worn = elytraOn ? worn + 1 : 0;
        lost = gliding ? 0 : lost + 1;
        sinceFired++;
        if (!gliding) {
            boolean soon = BOT.getY() + v.getY() * GROUND_IN_TICKS < ground.top(0);
            return lost <= LOST_TICKS ? Status.FLYING : soon ? Status.FALLING : Status.LOST;
        }
        boolean danger = last.danger();
        if (danger) {
            calm = 0;
            if (!useRockets || Bag.count(Bag::rocket) == 0) return Status.NO_ROCKET;
        } else if (++calm > CALM_TICKS) useless = 0;
        return !danger ? Status.FLYING : useless >= USELESS_MAX ? Status.NO_ROCKET : Status.ROCKET;
    }

    private void again() {
        logic.rocketNotUsed();
        launchWait = 0;
    }

    /** Uses a rocket if one was asked for, once the direction of this tick is known. */
    void fire(boolean mayUse, boolean mayClick, float yaw, float pitch) {
        if (last == null || !last.rocket()) return;
        // Never two at once, also when the first doesn't seem to push.
        if (rocketSeen > 0 || !last.danger() && bursts >= BURSTS_MAX && sinceFired < burnTicks) {
            again();
            return;
        }
        if (unproven >= 0) {
            useless++;
            unproven = -1;
        }
        if (useless >= USELESS_MAX) return;
        int slot = !mayUse || worn == 0 ? -1 : mayClick ? Bag.fetch(Bag::rocket) : Bag.inReach(Bag::rocket);
        if (slot < 0) {
            again();
            return;
        }
        burnTicks = Bag.burnTicks(Bag.item(slot));
        Bag.use(slot, yaw, pitch);
        used++;
        unproven = sinceFired = 0;
        fresh = worn < FRESH;
    }

    /** Whether a rocket is pushing us. One that is there but doesn't make us fast doesn't count. */
    private boolean boosted() {
        int self = CACHE.getPlayerCache().getEntityId();
        boolean seen = false;
        for (var e : CACHE.getEntityCache().getEntities().values()) {
            if (e.getEntityType() != EntityType.FIREWORK_ROCKET) continue;
            var owner = e.getMetadataValue(9, MetadataTypes.OPTIONAL_VARINT, OptionalInt.class);
            if (owner != null && owner.isPresent() && owner.getAsInt() == self) seen = true;
        }
        if (!seen && rocketSeen > 0) bursts = rocketSeen < SHORTEST_BURN ? bursts + 1 : Math.min(bursts, 1);
        rocketSeen = seen ? rocketSeen + 1 : 0;
        var v = BOT.getVelocity();
        var look = MathHelper.calculateViewVector(BOT.getYaw(), BOT.getPitch());
        double speed = v.getX() * look.getX() + v.getY() * look.getY() + v.getZ() * look.getZ();
        if (seen && v.getY() >= PROVEN) {
            useless = 0;
            unproven = -1;
        } else if (unproven >= 0 && ++unproven > FRESH_WAIT + 2 * (listed() / 50) && fresh && !seen) {
            // The server ignored that one, so it wasn't used up. Try again right away.
            used--;
            useless++;
            unproven = -1;
            again();
        } else if (unproven > PUSH_WAIT) {
            useless++;
            unproven = -1;
        }
        return rocketSeen > PUSH_TICKS && speed >= PUSHED || seen && rocketSeen <= PUSH_TICKS;
    }

    private static final Pings PINGS = new Pings();
    static int pingTicks() { return PINGS.ticks(listed(), measured(), System.currentTimeMillis()); }

    private static long listed() {
        return CACHE.getTabListCache().get(CACHE.getPlayerCache().getThePlayer().getUuid()).map(e -> Math.max(0L, e.getLatency())).orElse(0L);
    }

    private static long measured() {
        var client = Proxy.getInstance().getClient();
        return client == null ? 0 : client.getPing();
    }

    /** Ticks from using a rocket until the server showed it, the last time, or -1. What the ping really is for us. */
    static int answered = -1;
    static String pings() { return pingTicks() + " list=" + listed() + "ms proxy=" + measured() + "ms rocket=" + answered; }

    /**
     * The server keeps a rocket half a block beside us, 80 degrees from the way we look. When we move fast it takes the
     * rocket for one that left us, and then our own hitbox can be in its way after a few ticks, so it bursts.
     * That only happens with headings 64 to 84 degrees past a multiple of 90, mirrored with the rocket on the left.
     * So once one has burst, turn away from those while rockets are used, and back afterwards.
     */
    private void turnForRockets() {
        float own = BOT.getYaw() - turned, want = 0;
        if (bursts > 0 && last.phase() == Pitch40Logic.Phase.ROCKET) {
            int side = Bag.rocket(Bag.item(Bag.OFFHAND)) ? -1 : 1;
            float past = ((side * own) % 90 + 90) % 90;
            if (turned == 0) less = past < 74;
            else if (past > SWITCH_ABOVE) less = false;
            else if (past < SWITCH_BELOW) less = true;
            if (past > CLEAR_FROM && past < CLEAR_TO) want = side * ((less ? CLEAR_FROM : CLEAR_TO) - past);
        }
        turned += Math.max(-TURN_STEP, Math.min(TURN_STEP, want - turned));
    }
}
