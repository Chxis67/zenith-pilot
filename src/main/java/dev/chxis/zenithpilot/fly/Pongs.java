package dev.chxis.zenithpilot.fly;

import com.zenith.Proxy;
import com.zenith.cache.data.PlayerCache.PingRequest;
import com.zenith.network.client.ClientSession;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundPongPacket;

import java.util.List;
import java.util.function.Consumer;

import static com.zenith.Globals.CACHE;

/**
 * Puts the {@link PongGate} between Zenith and the server. Zenith sends every ping still in its queue again after 50 ms, so
 * the ones we keep back are taken out of there and put back when they may go.
 */
final class Pongs {
    private final PongGate gate = new PongGate();
    private ClientSession session;

    boolean urgent() { return gate.urgent(); }

    void close() { onNetwork(s -> gate.close()); }
    void open(boolean early) { onNetwork(s -> send(s, gate.open(early))); }
    void flush() { onNetwork(s -> send(s, gate.flush())); }
    void tick() { onNetwork(s -> send(s, gate.tick())); }

    // ---- on the network thread ----

    /** After Zenith's own handler. */
    void ping(int id, ClientSession s) {
        if (s != session) {
            session = s;
            gate.forget();
        }
        var queue = CACHE.getPlayerCache().getPingQueue();
        PingRequest ping = null;
        for (var p : queue) if (p.id() == id) ping = p;
        if (ping != null && gate.ping(ping)) queue.remove(ping);
        if (gate.full()) send(s, gate.open(true));
    }

    /**
     * A teleport came in. The server wants the answers from before it first, then the one to the teleport, and only then
     * those from after it.
     */
    void teleport(ClientSession s) { send(s, gate.teleport()); }
    void teleportAnswered() { onNetwork(s -> gate.teleportAnswered()); }

    boolean keepsBack(int id) { return gate.holds(id); }
    void glideEnded() { gate.glideEnded(); }

    private void send(ClientSession s, List<PingRequest> answers) {
        if (answers.isEmpty()) return;
        var queue = CACHE.getPlayerCache().getPingQueue();
        queue.addAll(answers);
        for (var p : queue.toArray(new PingRequest[0])) s.send(new ServerboundPongPacket(p.id()));
    }

    private void onNetwork(Consumer<ClientSession> task) {
        var s = Proxy.getInstance().getClient();
        if (s == null || s.getChannel() == null || !s.getChannel().isActive()) return;
        s.getChannel().eventLoop().execute(() -> task.accept(s));
    }
}
