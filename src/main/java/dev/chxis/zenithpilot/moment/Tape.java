package dev.chxis.zenithpilot.moment;

import dev.chxis.zenithpilot.core.Moment.Kind;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the last {@link #KEEP} ticks in memory and notices when something bad happens. What comes within a few seconds of
 * each other belongs to the same moment. Knows nothing about the game, so it can be tested.
 */
public final class Tape {
    /** Ticks kept before it, after the last bad thing in it, and after the first one at most. */
    static final int KEEP = 900, AFTER = 100, LONGEST = 600;
    /** Health lost within so many ticks that is more than a little. 2 is one heart. */
    static final float MUCH = 4;
    static final int WITHIN = 100;
    /** Ticks it has to have glided for a while, and then not any more. With the chestplate on the server ends it all the time, and then it is mostly back within a few. */
    static final int GLIDED = 20, GONE = 10;
    /** What isn't worse than that is still about the same for so long after a recording. */
    static final long SAME_MS = 30_000;
    /** Ticks in which the health comes after the server said that something hurt it. */
    private static final int COMES = 5;
    private static final int EVENTS = 20;

    /** @param doing what it was trying to do right before */
    public record Event(long time, Kind kind, String text, String doing) { }
    /** @param skipped like these, and not recorded since the last one */
    public record Stretch(List<Tick> ticks, List<Event> events, int skipped) { }

    private final ArrayDeque<Tick> ticks = new ArrayDeque<>();
    private final List<Event> events = new ArrayList<>();
    private final Often often = new Often();
    private int left, longest, sinceLoss, glided, gone;
    private String glidedDoing = "";
    private long ended = -SAME_MS;
    private Kind worst = Kind.DAMAGE;

    /** @return a moment that is over now, or null */
    public synchronized Stretch tick(Tick t) {
        Tick before = ticks.peekLast();
        ticks.add(t);
        if (before != null && !before.world().equals(t.world())) before = null;
        health(before, t);
        glide(before, t);
        if (events.isEmpty()) {
            while (ticks.size() > KEEP) ticks.poll();
            return null;
        }
        return --left <= 0 || --longest <= 0 ? cut() : null;
    }

    /** Something that can't be seen from the ticks. Comes before the tick it happened in. */
    public synchronized void happened(Kind kind, String text, long now) { happened(kind, text, ticks.isEmpty() ? "" : ticks.peekLast().doingAll(), now); }

    private void happened(Kind kind, String text, String doing, long now) {
        if (ticks.isEmpty()) return; // someone else plays, or it isn't in the world
        if (events.isEmpty()) {
            if (now - ended < SAME_MS && kind.compareTo(worst) <= 0 || !often.may(kind, text, now)) return;
            longest = LONGEST;
        }
        left = AFTER;
        String what = Often.what(kind, text);
        if (events.size() < EVENTS && events.stream().noneMatch(e -> Often.what(e.kind(), e.text()).equals(what))) events.add(new Event(now, kind, text, doing));
    }

    /** The connection or the turn of the bot is over. @return the moment it was in, or null */
    public synchronized Stretch leave() {
        var last = events.isEmpty() ? null : cut();
        ticks.clear();
        sinceLoss = glided = gone = 0;
        return last;
    }

    private Stretch cut() {
        var all = new Stretch(List.copyOf(ticks), List.copyOf(events), often.skipped());
        ended = ticks.peekLast().time();
        worst = events.stream().map(Event::kind).max(Kind::compareTo).orElseThrow();
        events.clear();
        while (ticks.size() > KEEP) ticks.poll();
        return all;
    }

    private void health(Tick before, Tick t) {
        sinceLoss++;
        if (before == null || !before.known() || !t.known()) {
            sinceLoss = 0;
            return;
        }
        float now = t.health() + t.extra(), most = now;
        if (now >= before.health() + before.extra()) return;
        if (t.health() <= 0) {
            happened(Kind.DIED, "It died" + by(t), before.doingAll(), t.time());
            sinceLoss = 0;
            return;
        }
        int back = 0, hurts = t.hurts();
        for (var all = ticks.descendingIterator(); all.hasNext() && back <= Math.min(sinceLoss, WITHIN); back++) {
            Tick then = all.next();
            most = Math.max(most, then.health() + then.extra());
            if (back <= COMES) hurts = then.hurts();
        }
        // Golden hearts all go at once when their time is over.
        if (t.health() >= before.health() && hurts == t.hurts()) sinceLoss = 0;
        else if (most - now >= MUCH) {
            happened(Kind.DAMAGE, "Lost " + Math.round(most - now) + " health" + by(t), before.doingAll(), t.time());
            sinceLoss = 0;
        }
    }

    private static String by(Tick t) { return t.by().isEmpty() ? "" : " " + t.by(); }

    private void glide(Tick before, Tick t) {
        if (before == null || t.lands()) {
            glided = gone = 0;
            return;
        }
        if (t.waits() > 0) return;
        if (t.gliding() && !t.stands()) {
            glided++;
            gone = 0;
            glidedDoing = t.doingAll();
        } else if (glided < GLIDED) glided = 0;
        else if (++gone >= GONE) {
            happened(Kind.GLIDE, t.stands() ? "The glide ended on the ground" : "The glide ended in the air", glidedDoing, t.time());
            glided = gone = 0;
        }
    }
}
