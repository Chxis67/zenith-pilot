package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.EntityPlayer;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.ByteEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerState;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundPlayerInputPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerRotPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundPlayerCommandPacket;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;

/**
 * Keeps the glide going. While it may save durability it glides with the chestplate on, and the elytra is only worn while
 * the glide is started, for no tick at all.
 *
 * <p>The server ends such a glide on its next tick and tells us. We glide on, and keep back our answers to its pings from
 * there on, so that an anti-cheat doesn't count the message as seen yet. Every few ticks all of it goes out at once: the
 * answers, elytra on, start, chestplate on.
 *
 * <p>Using an item tells the server where we look, so {@link #tick} gets the direction of the coming movement.
 */
final class Steady {
    private static final byte GLIDING = (byte) 0x80;
    /** Longest wait for the server to say that the glide is over. */
    private static final int ANSWER_MAX = 40;
    /** Jump must be released, and that sent, between two starts. */
    private static final int MIN_ROUND = 2;
    /** Seeing the elytra on for longer than this means that the server refused the chestplate. */
    private static final int REFUSED_TICKS = 8;
    private static final int SHOWN_WRONG_TICKS = 20;
    private static final int FAILED_MAX = 3;
    /** After the elytra is back on, a glide that is lost within this time is started again. */
    private static final int SETTLE_TICKS = 40;
    private static final int CLEAR_BELOW = 12, CLEAR_TICKS = 10;
    /** Asking for a glide during one ends it, so give the server time to answer. */
    private static final int ASK_AGAIN = 5, ANSWER_LATE = 20;
    /** After joining, the inventory and the glide have to arrive first. */
    private static final int JOIN_WAIT = 5;
    /** The message usually comes within three or four ticks. */
    private static final int SILENT_TICKS = 6;
    /**
     * The server kicks after 80 ticks of floating. After this many of them look down, since one move down ends the count, and
     * from the steepest climb that takes about 30. A start is only the last try: while the server is silent, an anti-cheat
     * still sees the glide before and refuses.
     */
    private static final int SINK_AFTER = 20, START_AFTER = 60;

    /**
     * Ticks between looks while standing still. One is enough until the next move, and more are only in case one comes too
     * late. After 20 without a position an anti-cheat finds them odd, and floating ends in a kick after 80 ticks.
     */
    private static final int LOOK_AGAIN = 40;
    /** Degrees, so little that it doesn't matter for the glide. */
    private static final float NUDGE = 0.02f;

    private final Pongs pongs;
    private final SaverWatch watch;
    /** The chestplate is on because of us, or we think so. */
    private volatile boolean plate;
    /** The server pushed us, and an anti-cheat wants to see that from the next answer on. Set on the network thread. */
    private volatile boolean pushed;
    private volatile boolean teleported;
    private final Backs backs = new Backs();
    /** A round was stopped, so the next start may meet messages about the glide before. And whether the last start was that one. */
    private boolean stopped, afterStop;
    /** Whether the time for an answer comes from this connection. */
    private boolean measured;
    /** Whether a "no glide" was passed over since the last start, and what the server said last. */
    private boolean passed;
    private volatile boolean serverGlides;
    /** Whether the last input the server got has jump pressed. */
    private volatile boolean jumpDown;
    /** The glide has been started, and the server still has to hear that jump is down. */
    private boolean jump;
    /** The server's message has been applied here, and undone. */
    private boolean ended;
    /** Started again without that message, so one that still comes is about the glide before. */
    private boolean stale;
    /** The elytra went back on after that message, so nothing old can still come and the chestplate may go on at once. */
    private boolean heard;
    /** The last look the server got, or NaN. Zenith doesn't always send where the bot looks, and never knows about ours. */
    private volatile float sentYaw = Float.NaN, sentPitch = Float.NaN;
    private int sinceLook = LOOK_AGAIN;
    /** The last start came when the server had no glide, so there is no doubt that it counted. */
    private boolean sure = true;
    private final Floating floating = new Floating();
    private int pair = -1;
    private int sinceStart = 100, sinceOut = 100, sinceEdge = 100, clear, settle, answer = 6, failed;
    private int seenBack, joined, rounds, missed;

    Steady(Pongs pongs, SaverWatch watch) {
        this.pongs = pongs;
        this.watch = watch;
    }

    int rounds() { return rounds; }
    int missed() { return missed; }
    boolean plate() { return plate; }
    /** Whether we may click in the inventory: nobody can do that with a movement key down. */
    boolean mayClick() { return !jumpDown && !jump; }

    // ---- packets ----

    void pushed() {
        if (!plate) return;
        pushed = true;
        pongs.open(true);
    }

    void inputSent(boolean jump) { jumpDown = jump; }

    void lookSent(float yaw, float pitch) {
        sentYaw = yaw;
        sentPitch = pitch;
    }

    // ---- each tick ----

    private static EntityPlayer player() { return CACHE.getPlayerCache().getThePlayer(); }

    static boolean gliding() { return player().getMetadata().get(0) instanceof ByteEntityMetadata b && (b.getPrimitiveValue() & GLIDING) != 0; }

    private static void setGliding(boolean on) {
        byte flags = player().getMetadata().get(0) instanceof ByteEntityMetadata b ? b.getPrimitiveValue() : 0;
        player().getMetadata().put(0, new ByteEntityMetadata(0, MetadataTypes.BYTE, (byte) (on ? flags | GLIDING : flags & ~GLIDING)));
    }

    /**
     * Next to land that isn't loaded, the server doesn't tell us about our own glide (Paper only does where entities tick).
     * Starting it again is no use there: an anti-cheat still sees us gliding, and refuses. Once the land is there the
     * message still comes, and would end a glide started in the meantime.
     */
    void atEdge(boolean edge) { sinceEdge = edge ? 0 : sinceEdge + 1; }

    /** The server should have told us by now that the glide is over. */
    boolean silent() { return plate && !ended && sinceOut > SILENT_TICKS; }

    /** For how many ticks the server can have seen us float, that is rise or hover without a glide. */
    static final class Floating {
        /** Moves that go down less than this many blocks count. For the server it is 0.03125. */
        private static final double SINKS = -0.04;
        private boolean floats;
        private int ticks;

        /**
         * @param rise   blocks we went up on this tick, or NaN without a move. The server then still goes by the last one
         * @param looked whether we only looked. It counts that as a move that doesn't go down
         * @param glide  whether it surely had us gliding when that came
         */
        void tick(double rise, boolean looked, boolean glide) {
            if (!Double.isNaN(rise)) floats = rise > SINKS && !glide;
            else if (looked) floats = !glide;
            ticks = floats ? ticks + 1 : 0;
        }

        int ticks() { return ticks; }

        void forget() {
            floats = false;
            ticks = 0;
        }
    }

    int floating() { return floating.ticks(); }

    /** Several move-backs in a row since the last start mean that the server has no glide, whatever it told us. */
    static final class Backs {
        /** The next one comes when the answer to the last one has been there and back, so on a slow line not in every tick. */
        private static final int MOST_BETWEEN = 10, NO_GLIDE = 4;
        private int row, since;

        void tick(boolean back) {
            if (back) {
                row++;
                since = 0;
            } else if (++since > MOST_BETWEEN) row = 0;
        }

        boolean noGlide() { return row >= NO_GLIDE; }
        void forget() { row = 0; }
    }

    /** The answer to a teleport says where we are, and for the server that is a move that doesn't go down. */
    void teleported() { teleported = true; }

    /** On the ground, or before the first tick in the air. The server doesn't count there. */
    void notInAir() {
        teleported = false;
        backs.forget();
        floating.forget();
    }

    /** At the end of every tick in the air. @param rise blocks we went up on it, or NaN when we didn't move */
    void moved(double rise) {
        boolean looked = sinceLook == 0 || teleported;
        floating.tick(teleported ? Double.NaN : rise, looked, surely() && (!plate || sinceStart == 0));
        backs.tick(teleported);
        teleported = false;
    }

    /** Whether there is no doubt that the server had us gliding after the last start. */
    private boolean surely() { return sure && gliding(); }

    /** Whether to look down, because the server doesn't let us start the glide again and would kick us. */
    boolean mustSink() { return joined >= JOIN_WAIT && floating.ticks() >= SINK_AFTER && !ended; }

    private boolean mustStart() { return floating.ticks() >= START_AFTER && sinceStart >= START_AFTER / 2; }

    /** The message got lost. */
    private boolean messageLost() { return !ended && Math.min(sinceOut, sinceEdge) > ANSWER_MAX; }

    /** First of all, so that everything else sees a glide without gaps. */
    void early(boolean airborne) {
        jump = false;
        if (!plate || gliding() || !airborne) return;
        setGliding(true);
        if (!ended) {
            answer = Math.max(1, Math.min(ANSWER_MAX, sinceOut));
            measured = true;
        }
        ended = true;
    }

    /** Someone takes over right now, so the elytra has to be on. */
    void handOver(float yaw, float pitch) {
        if (!plate) return;
        pongs.open(false);
        if (!Bag.elytra(Bag.worn()) && (pair = find(false)) >= 0) Bag.wear(pair, yaw, pitch);
        if (Bag.elytra(Bag.worn())) sendStart();
        plate = false;
    }

    /** For another server, world or player in control. The gate must not stay closed. */
    void reset() {
        if (plate) {
            pongs.open(true);
            sure = false; // the server has ended that glide or is about to, and might not tell us
            forgetGlide();
        }
        plate = ended = stale = heard = pushed = jump = passed = false;
        settle = clear = failed = joined = 0;
        sinceStart = 100;
        pair = -1;
    }

    /**
     * Stopping in the middle of a round. If the server has told us already that the glide is over it won't again, and whoever
     * goes on as if gliding is moved back on every tick. If not, that is still on its way, and has to come before the next
     * start. It can come twice, and the second one must not look as if that start was lost.
     */
    private void forgetGlide() {
        stopped = true;
        if (ended || messageLost()) setGliding(false);
    }

    /** On another connection. What the server saw before doesn't count there. */
    void joined() {
        reset();
        stopped = measured = false;
        sure = true;
        notInAir();
    }

    /**
     * @param save     whether to have the chestplate on; when false the elytra is put back on for good
     * @param interval ticks between starts
     * @param room     blocks of free space below
     * @param fall     blocks per tick we go down
     */
    void tick(boolean save, int interval, boolean airborne, boolean usingItem, double room, double fall, float yaw, float pitch) {
        sinceStart++;
        sinceOut++;
        joined++;
        sinceLook = LOOK_AGAIN;
        if (jumpDown) press(false);
        if (plate) pongs.tick();
        if (airborne) glide(save, interval, usingItem, room, fall, yaw, pitch);
        else landed(yaw, pitch);
        tellJump();
    }

    private void glide(boolean save, int interval, boolean usingItem, double room, double fall, float yaw, float pitch) {
        clear = room > CLEAR_BELOW + Math.max(0, fall) * (answer + 8) ? clear + 1 : 0;
        boolean want = save && !watch.resting() && !usingItem && clear > (plate ? 0 : CLEAR_TICKS);
        if (joined >= JOIN_WAIT && mustStart() && canStart()) start(false, yaw, pitch);
        else if (plate) plate(want, interval, yaw, pitch);
        else if (!gliding() || noGlide()) lost(yaw, pitch);
        else {
            boolean settled = settle == 0 || heard;
            if (settle > 0) settle--;
            if (!settled || !want || !Bag.usable(Bag.worn())) return;
            pair = find(true);
            if (pair >= 0 && canStart()) plateOn(yaw, pitch);
        }
    }

    /**
     * Instead of {@link #tick} while the account stands still in the air and waits for a chunk.
     * @param answer whether the server is only waiting for the answers we keep back
     * @param wear   whether to put the elytra on until it goes on
     * @param round  ticks between starts, also when nothing asks for one, so that no answer is kept back for long
     * @param look   whether to look right behind a start. Then the server sees a glide, and doesn't count it as floating from
     *               there on
     */
    void hold(boolean answer, boolean wear, int round, boolean look, float yaw, float pitch) {
        sinceStart++;
        sinceOut++;
        sinceLook++;
        if (jumpDown) {
            press(false);
            return;
        }
        boolean must = mustStart() || !plate && !gliding() && floating.ticks() >= SINK_AFTER && sinceStart >= ASK_AGAIN;
        if (!plate && !must) return;
        if (answer) pongs.flush();
        else if (plate) pongs.tick();
        if (!must) {
            if (!answer && !wear && !pushed && !pongs.urgent() && sinceStart < round) return;
            if (sinceStart < MIN_ROUND || !ended && !messageLost()) return;
        }
        look = must || look && sinceLook >= LOOK_AGAIN;
        // Using an item has to say the same direction as the look in that tick, or the last one.
        if (look) yaw = aside(yaw);
        else if (!Float.isNaN(sentYaw)) {
            yaw = sentYaw;
            pitch = sentPitch;
        }
        start(!must && !wear && !watch.resting(), yaw, pitch);
        if (tellJump() && look) send(yaw, pitch);
    }

    /** Only during a glide. Without one, the server would take the look for floating and start to count, and else it doesn't. */
    void look(float yaw, float pitch) {
        if (plate || !surely()) return;
        send(aside(yaw), pitch);
    }

    private void send(float yaw, float pitch) {
        sinceLook = 0;
        lookSent(yaw, pitch);
        Bag.send(new ServerboundMovePlayerRotPacket(false, false, yaw, pitch));
    }

    /** Where it looks. Not exactly where it looked before: the game never sends that, and an anti-cheat knows. */
    private float aside(float yaw) { return yaw == sentYaw ? Angles.yaw(yaw + NUDGE, yaw) : yaw; }

    /**
     * The direction for a tick that moves. When the bot doesn't turn, Zenith sends no look, and if the server has another one
     * from standing still, every use of an item would say something else. So turn a little to the other side for that tick.
     */
    float back(float yaw, float pitch) {
        boolean turns = yaw != BOT.getYaw() || pitch != BOT.getPitch(), right = yaw == sentYaw && pitch == sentPitch;
        return turns || right || Float.isNaN(sentYaw) ? yaw : Angles.yaw(yaw - NUDGE, yaw);
    }

    private void press(boolean down) {
        jumpDown = down;
        Bag.send(new ServerboundPlayerInputPacket(false, false, false, false, down, false, false));
    }

    /** The server is about to need the answers we keep back. */
    void answerSoon() {
        if (!plate) return;
        pushed = true;
        if (!ended) pongs.flush();
    }

    /**
     * Not on the ground: there the server refuses, and an anti-cheat moves us back for the jump. In the air it never waits
     * for that, because each move-back can end the glide, and only a start with the next move ends the move-backs.
     */
    private boolean canStart() { return sinceStart >= MIN_ROUND && !jumpDown && !(BOT.isOnGround() && FlyModule.standing()); }

    /**
     * Zenith itself doesn't press jump. After a teleport it takes us to be on the ground until we have moved, also in the air,
     * and there it would be a real jump. A teleport could also come between the start and Zenith's turn, and its answer has
     * to come after the jump.
     */
    private boolean tellJump() {
        if (!jump) return false;
        jump = false;
        press(true);
        return true;
    }

    private void plate(boolean want, int interval, float yaw, float pitch) {
        seenBack = Bag.elytra(Bag.worn()) ? seenBack + 1 : 0;
        if (seenBack > 0) {
            // Mostly it is only shown for a moment: a durability update crossed our swap, or that arrived in two parts.
            boolean refused = !ended && find(true) >= 0;
            if (refused && seenBack > REFUSED_TICKS) {
                failed();
                back();
                return;
            }
            if (!refused && seenBack > SHOWN_WRONG_TICKS && fits(pair, false) && canStart()) {
                // Shown twice and never corrected. A click in the inventory is answered with what the server really has.
                missed++;
                pongs.open(false);
                Bag.click(Bag.CHEST, pair);
                Bag.closeWindow();
                stale = !ended;
                sure = ended;
                sendStart();
                back();
                return;
            }
            if (seenBack <= SHOWN_WRONG_TICKS) return;
        }
        if (!canStart()) return;
        boolean lost = messageLost();
        if (!ended && !lost) return;
        boolean due = pushed || pongs.urgent() || !want || lost || sinceStart >= interval;
        if (!due) return;
        if (lost) failed();
        start(want && !watch.resting(), yaw, pitch);
    }

    /** All in one go: the answers we kept, elytra on, start, and chestplate on again. */
    private void start(boolean again, float yaw, float pitch) {
        if (!Bag.elytra(Bag.worn())) pair = find(false);
        pongs.open(false);
        pushed = false;
        if (!Bag.elytra(Bag.worn())) {
            if (pair < 0) {
                // Used up or thrown away. Nothing to glide with, so don't pretend.
                plate = ended = false;
                setGliding(false);
                return;
            }
            Bag.wear(pair, yaw, pitch);
        }
        boolean told = ended || !gliding();
        // Next to missing land it isn't on its way, so the next one that comes is the answer to this start.
        stale = !told && sinceEdge > sinceOut;
        sure = told;
        sendStart();
        ended = false;
        if (again) {
            failed = 0;
            pair = find(true);
        }
        if (again && pair >= 0) plateOn(yaw, pitch);
        else {
            back();
            heard = told;
        }
    }

    private void plateOn(float yaw, float pitch) {
        Bag.wear(pair, yaw, pitch);
        pongs.close();
        plate = true;
        ended = false;
        sinceOut = seenBack = 0;
    }

    private void back() {
        if (plate) pongs.open(false);
        plate = ended = pushed = heard = false;
        settle = SETTLE_TICKS;
    }

    /** Whether there can't be a glide, although nobody said so: with something else on, or moved back again and again. */
    private boolean noGlide() { return sinceStart >= ASK_AGAIN && (backs.noGlide() || unanswered() || settle == 0 && joined > ANSWER_MAX && !Bag.elytra(Bag.worn())); }

    /** The server says so when a glide starts. If it doesn't, the message we passed over was about this start after all. */
    private boolean unanswered() { return passed && !serverGlides && sinceStart > answer + ANSWER_LATE; }

    /** What the server says about our glide. Comes from the network, before Zenith knows. */
    void told(boolean glides) { serverGlides = glides; }

    /**
     * Whether this comes too soon after a start to be about that one. Never more than two ticks, because the line may have become
     * faster.
     * @param answer ticks until the last answer, or 0 when there was none yet
     */
    static boolean tooSoon(int sinceStart, int answer) { return sinceStart < (answer == 0 ? 2 : Math.min(answer / 2, 3)); }

    /** Falling: put an elytra on if it isn't, and start. */
    private void lost(float yaw, float pitch) {
        if (backs.noGlide()) stale = false;
        // About the glide before: the server has us gliding, and another start would end that.
        if (stale && settle > 0 || afterStop && clear > 0 && tooSoon(sinceStart, measured ? answer : 0)) {
            stale = false;
            passed = afterStop;
            setGliding(true);
            return;
        }
        if (joined < JOIN_WAIT || !canStart() || settle == 0 && sinceStart < ASK_AGAIN) return;
        if (!Bag.usable(Bag.worn())) {
            pair = Bag.elytra(Bag.worn()) ? -1 : Bag.fetch(Bag::usable);
            if (pair < 0) return;
            Bag.wear(pair, yaw, pitch);
        }
        // Not after joining or a take-off, where the glide has never been ours.
        if (sure && sinceOut < 2 * SETTLE_TICKS && settle > 0) watch.failed("The glide was lost");
        stale = heard = false;
        sure = true;
        sendStart();
        afterStop = stopped;
        stopped = false;
        settle = SETTLE_TICKS;
    }

    private void sendStart() {
        setGliding(true);
        Bag.send(new ServerboundPlayerCommandPacket(CACHE.getPlayerCache().getEntityId(), PlayerState.START_ELYTRA_FLYING));
        jump = true; // a glide is started by jumping, so the input sent this tick has to say so too
        rounds++;
        sinceStart = 0;
        afterStop = passed = false;
        backs.forget();
    }

    private void landed(float yaw, float pitch) {
        clear = settle = 0;
        floating.forget();
        if (!plate) return;
        pongs.open(false);
        forgetGlide();
        plate = ended = stale = pushed = false;
        pair = find(false);
        if (!Bag.elytra(Bag.worn()) && pair >= 0) Bag.wear(pair, yaw, pitch);
    }

    private void failed() {
        missed++;
        if (++failed < FAILED_MAX) return;
        failed = 0;
        watch.failed("The server didn't answer the last " + FAILED_MAX + " restarts of the glide");
    }

    // ---- items ----

    /** Slot of the elytra it flies with, worn or not, or -1. */
    int flownWith() {
        if (Bag.elytra(Bag.worn())) return Bag.CHEST;
        return plate && pair >= 0 && Bag.elytra(Bag.item(pair)) ? pair : -1;
    }

    /** Slot of a chestplate or a usable elytra in the hotbar or offhand, or -1. The one from last time first. */
    private int find(boolean chestplate) {
        if (pair >= 0 && fits(pair, chestplate)) return pair;
        return Bag.inReach(chestplate ? Bag::chestplate : Bag::usable);
    }

    private static boolean fits(int slot, boolean chestplate) {
        return slot >= 0 && (chestplate ? Bag.chestplate(Bag.item(slot)) : Bag.usable(Bag.item(slot)));
    }
}
