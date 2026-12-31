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
    SkyBase base;
    Builder builder;
    Frame frame;
    boolean landed, failed;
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
        down = new SkyDown(nether, places, pace, new Chute(new Random(w.random.nextLong())));
    }

    boolean done() { return frame != null && frame.lit(w.truth) && builder != null && builder.state() == Builder.State.DONE; }

    /** @return whether it goes on */
    boolean tick() {
        joined++;
        if (w.random.nextInt(600) == 0) w.save();
        if (cut > 0 && w.random.nextDouble() < cut) {
            if (down.trying()) places++;
            w.cut(w.random.nextInt(4) == 0);
            fly();
            landed = w.onGround();
            joined = 0;
        }
        if (!landed) air();
        else ground();
        lowest = Math.min(lowest, w.y());
        return !failed && !done() && w.damage < 20 && !w.lava;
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
        var look = down.tick(w, w.gliding() && joined > JOIN_WAIT, c -> true);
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
        if (SkyBase.falls(w)) {
            falls++;
            fly();
            air();
            return;
        }
        if (joined < JOIN_WAIT) {
            w.run(Act.still(w));
            return;
        }
        if (frame == null) {
            frame = w.frame = SkyBase.at(w, Walk.feet(w));
            if (frame == null) {
                failed = true;
                why = "there is nothing to stand on";
                return;
            }
        }
        if (base != null || builder == null && !SkyBase.ready(w, frame)) {
            baseTicks++;
            if (base == null) base = new SkyBase(frame, 6);
            w.run(base.tick(w, w.alive()));
            if (base.state() == SkyBase.State.FAILED) {
                failed = true;
                why = base.why();
            }
            if (base.state() == SkyBase.State.DONE) base = null;
            return;
        }
        frameTicks++;
        if (builder == null) builder = new Builder(frame, true, 6);
        w.run(builder.tick(w, w.alive()));
        if (builder.state() != Builder.State.FAILED) return;
        why = builder.why();
        builder = null;
        if (++builders >= 3) failed = true;
    }
}
