package dev.chxis.stashfinder.saver;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps back our answers to the server's pings from the moment it says the glide is over. An anti-cheat pings right
 * before such a message and only counts it as seen by us once that ping is answered. Pings come in on the network
 * thread and answers go out from the game's own, so everything here is locked.
 */
final class PongHold {
    static final int NONE = Integer.MIN_VALUE;
    private static final int REMEMBER = 256;

    private final ArrayDeque<Integer> kept = new ArrayDeque<>(), answered = new ArrayDeque<>();
    private int lastPing = NONE, from = NONE;
    private boolean holding, reached, late;

    synchronized void ping(int id) { lastPing = id; }

    /** The server's "not gliding" came in. Answers from the ping right before it on are kept. */
    synchronized void glideEnded() {
        if (holding || late) return;
        from = lastPing;
        if (from == NONE) return;
        if (answered.contains(from)) late = true;
        else holding = true;
    }

    /** @return whether to keep this answer back */
    synchronized boolean pong(int id) {
        if (holding && (reached || id == from)) {
            reached = true;
            kept.add(id);
            return true;
        }
        answered.add(id);
        if (answered.size() > REMEMBER) answered.remove();
        return false;
    }

    /** The answer was already out when the message came, so the glide has to be started again at once. */
    synchronized boolean late() { return late; }

    synchronized int size() { return kept.size(); }

    /** Stops holding. @return the answers to send now, oldest first */
    synchronized List<Integer> release() {
        List<Integer> out = new ArrayList<>(kept);
        kept.clear();
        holding = reached = late = false;
        from = NONE;
        return out;
    }

    /** For another server or world: nothing kept belongs there. */
    synchronized void forget() {
        release();
        answered.clear();
        lastPing = NONE;
    }
}
