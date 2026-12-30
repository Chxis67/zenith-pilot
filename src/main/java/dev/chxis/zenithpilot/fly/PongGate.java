package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.PlayerCache.PingRequest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps back answers to the server's pings while the chestplate is on. An anti-cheat pings right before it tells us that
 * the glide is over, and only counts that as seen once the ping is answered.
 *
 * <p>While closed, every answer waits for a tick or two, in case the message comes right behind its ping. From that
 * ping on they wait until the gate opens. Everything here runs on the network thread.
 */
final class PongGate {
    /** Never keep back more than this, whatever happens. */
    private static final int MOST = 400;

    private final ArrayDeque<PingRequest> held = new ArrayDeque<>();
    private boolean closed, ended, pinged;
    /** Teleports we haven't answered. The gate stays open until then. */
    private int teleports;
    private int old;
    /** The answer was already out when the message came, or had to go, so the glide has to be started again at once. */
    private volatile boolean urgent;

    boolean urgent() { return urgent; }
    boolean closed() { return closed; }
    int size() { return held.size(); }

    void close() {
        closed = teleports == 0;
        ended = false;
        urgent = !closed;
        old = 0;
    }

    /** @return all answers, which have to go out before the one to the teleport */
    List<PingRequest> teleport() {
        teleports++;
        return open(true);
    }

    void teleportAnswered() { if (teleports > 0) teleports--; }

    /** @return whether to keep this one back */
    boolean ping(PingRequest ping) {
        pinged = true;
        if (!closed) return false;
        held.add(ping);
        return true;
    }

    boolean holds(int id) {
        for (var p : held) if (p.id() == id) return true;
        return false;
    }

    boolean full() { return held.size() > MOST; }

    /** The server's "not gliding" came in. */
    void glideEnded() {
        if (!closed || ended) return;
        ended = true;
        if (held.isEmpty() && pinged) urgent = true;
    }

    /** Once per tick. @return the answers to send now, oldest first */
    List<PingRequest> tick() {
        List<PingRequest> out = new ArrayList<>();
        if (!ended) while (old-- > 0 && !held.isEmpty()) out.add(held.poll());
        old = held.size();
        return out;
    }

    /** Stays closed. @return all answers that aren't kept back for the next start, oldest first */
    List<PingRequest> flush() {
        List<PingRequest> out = new ArrayList<>();
        if (ended) return out;
        out.addAll(held);
        held.clear();
        old = 0;
        return out;
    }

    /** @param early the glide isn't started again right behind it. @return all answers, oldest first */
    List<PingRequest> open(boolean early) {
        List<PingRequest> out = new ArrayList<>(held);
        held.clear();
        urgent = early && (closed || urgent);
        closed = ended = false;
        return out;
    }

    void forget() {
        held.clear();
        closed = ended = pinged = urgent = false;
        teleports = 0;
    }
}
