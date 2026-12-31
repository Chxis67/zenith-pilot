package dev.chxis.zenithpilot.ground;

import java.util.Random;
import java.util.function.Consumer;

/** Does what the plugin does with the classes for the air, tick by tick: down, the platform, the portal, and up again after a fall. */
final class SkyRun {
    private static final int JOIN_WAIT = 40;
    final SkySim w;
    final boolean nether;
    final int pace;
    /** Puts it at the start of another try in the nether, where the flyer takes it. */
    private final Consumer<SkyRun> wings;

    SkyDown down;
    /** Whether it puts the bottom of the portal into the air, too. */
    boolean quickBase = true;
    SkyBase base;
    Builder builder;
    Frame frame;
    boolean landed, failed;
    /** How often it flew on because of a ghast, and how often it had to log out for a while. */
    int flownOn, outs;
    boolean covers = Boolean.parseBoolean(System.getProperty("covers", "true"));
    private boolean watched;
    private Cover cover;
    /** Ticks between two blocks of the frame from one place, and whether that didn't work here. */
    static final int QUICK = Integer.getInteger("quick", 2);
    private boolean slow = QUICK == 0;
    int slowed;
    private int beside;
    private int quicks;
    int places, falls, joined = 1000, downTicks, baseTicks, frameTicks, stood = -1, builders;
    double off, cut, startY = Double.NaN, lowest = Double.POSITIVE_INFINITY;
    String why = "";
    /** Blocks lost from one click in the air to the next. */
    final java.util.List<Double> lost = new java.util.ArrayList<>();
    private int clicks;
    private double clickedAt;

    SkyRun(SkySim w, boolean nether, int pace, Consumer<SkyRun> wings) {
        this.w = w;
        this.nether = nether;
        this.pace = pace;
        this.wings = wings;
        fly();
    }

    private void fly() {
        landed = false;
        frame = w.frame = null;
        base = null;
        builder = null;
        cover = null;
        watched = false;
        slow = QUICK == 0;
        quicks = 0;
        down = new SkyDown(nether, places, pace, new Chute(new Random(w.random.nextLong())));
    }

    /** Four seconds in it, and it is on the other side. */
    boolean done() { return inside >= INSIDE; }
    private boolean through() { return frame != null && frame.lit(w.truth) && w.truth.at(Walk.feet(w)) == Kind.PORTAL; }
    private static final int INSIDE = 80;
    private int inside;
    /** How often the portal went out while it waited in it. */
    int wentOut;

    /** @return whether it goes on */
    boolean tick() {
        joined++;
        if (w.random.nextInt(600) == 0) w.save();
        if (cut > 0 && w.random.nextDouble() < cut) {
            if (down.trying()) places++;
            cut(w.random.nextInt(4) == 0, w.random.nextInt(3) == 0);
        }
        if (!landed) air();
        else ground();
        if (inside > 0 && !through()) wentOut++;
        inside = through() ? inside + 1 : 0;
        lowest = Math.min(lowest, w.y());
        return !failed && !done() && w.damage < 20 && !w.lava;
    }

    private void cut(boolean rollback, boolean crash) {
        w.cut(rollback, crash);
        fly();
        landed = true;
        joined = 0;
    }

    private void air() {
        downTicks++;
        if (w.onGround()) {
            landed = true;
            places = 0;
            stood = w.tick;
            Cell on = Walk.feet(w);
            off = Math.max(Math.abs(on.middleX() - w.x()), Math.abs(on.middleZ() - w.z()));
            ground();
            return;
        }
        boolean ghast = w.ghasts > 0 && w.ghast(64);
        if (ghast) down.leave();
        var look = down.tick(w, w.gliding() && joined > JOIN_WAIT && !(ghast && down.state() != SkyDown.State.COMING), c -> true);
        places = Math.max(places, down.places());
        if (down.clicks() != clicks) {
            if (clicks > 0 && down.clicks() > clicks && down.trying()) lost.add(clickedAt - w.y());
            clicks = down.clicks();
            clickedAt = w.y();
        }
        if (down.state() == SkyDown.State.FAILED) {
            failed = true;
            why = down.why();
        }
        if (look == null && nether && !failed) {
            // The flyer circles around, and that is a chance every now and then.
            if (joined > JOIN_WAIT && down.rounds() > 0 && w.tick % 10 == 0 || !w.gliding() || w.y() < 80) wings.accept(this);
            w.pass();
        } else w.run(look != null ? look : new Lander.Look(w.yaw(), 0));
    }

    private void ground() {
        if (SkyBase.falls(w, frame != null && SkyBase.hangs(w, frame) ? SkyBase.OFF : SkyBase.DEEP)) {
            falls++;
            fly();
            air();
            return;
        }
        if (joined < JOIN_WAIT) {
            w.run(Act.still(w));
            return;
        }
        // The usual rules on the ground: too near, or not healthy any more.
        if (w.ghasts > 0 && (w.ghast(20) || w.health <= 8)) {
            outs++;
            cut(false, false);
            return;
        }
        if (Walk.inTrouble(w)) {
            Act out = Walk.out(w);
            if (builder != null) builder.again();
            if (out == null) {
                outs++;
                cut(false, false);
            } else w.run(new Act(out.yaw(), out.pitch(), out.forward(), false, true, null));
            return;
        }
        if (frame == null) {
            // Off the edge by less than what counts as a fall.
            if (!w.onGround()) {
                w.run(Act.still(w));
                return;
            }
            frame = w.frame = SkyBase.at(w, Walk.feet(w));
            if (frame == null) {
                failed = true;
                why = "there is nothing to stand on";
                return;
            }
        }
        if (base != null || builder == null && !SkyBase.ready(w, frame, slow)) {
            baseTicks++;
            if (w.ghasts > 0 && w.ghast(64)) {
                flownOn++;
                fly();
                wings.accept(this);
                return;
            }
            if (base == null) base = new SkyBase(frame, 6, slow, slow || !quickBase ? 0 : 2, down != null && down.side());
            w.run(base.tick(w, w.alive()));
            if (base.state() == SkyBase.State.FAILED) {
                failed = true;
                why = base.why();
            }
            if (base.state() == SkyBase.State.DONE) base = null;
            return;
        }
        if (w.ghasts > 0 && !frame.lit(w) && frame.done(w) < Frame.PIECES && w.ghast(64) && w.tick - w.lastHurt < 60) {
            flownOn++;
            fly();
            wings.accept(this);
            return;
        }
        frameTicks++;
        if (builder == null) builder = new Builder(frame, true, 6, slow ? 0 : SkyBase.pace(QUICK, quicks));
        watched |= w.ghasts > 0 && w.ghast(64);
        if (watched && covers && builder.lights()) {
            if (builder.quick()) {
                builder = new Builder(frame, true, 6, 0);
                return;
            }
            if (cover == null) cover = new Cover(frame, Cover.CELLS, 6, pace);
            if (!cover.done()) {
                w.run(cover.tick(w));
                return;
            }
        }
        if (builder.state() == Builder.State.DONE) {
            // Put back beside it in the last step, it goes in again like the plugin.
            beside = w.at(Walk.feet(w)) != Kind.PORTAL && w.onGround() ? beside + 1 : 0;
            if (frame.lit(w) && beside <= 20) {
                w.run(Act.still(w));
                return;
            }
            builder = new Builder(frame, true, 6, slow ? 0 : SkyBase.pace(QUICK, quicks));
        }
        boolean quick = builder.quick();
        w.run(builder.tick(w, w.alive()));
        if (quick && !builder.quick()) {
            slowed++;
            slow = SkyBase.slowly(w, frame, ++quicks);
            builder = null;
            return;
        }
        if (builder.state() != Builder.State.FAILED) return;
        why = builder.why();
        builder = null;
        if (++builders >= 3) failed = true;
    }
}
