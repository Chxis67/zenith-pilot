package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.PlayerCache.PingRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PongGateTest {
    private final PongGate gate = new PongGate();

    private static PingRequest ping(int id) { return new PingRequest(0, id); }
    private static List<Integer> ids(List<PingRequest> l) { return l.stream().map(PingRequest::id).toList(); }

    @Test void letsEverythingThroughWhileOpen() {
        assertFalse(gate.ping(ping(1)));
        assertFalse(gate.holds(1));
        gate.glideEnded();
        assertFalse(gate.urgent());
    }

    @Test void answersATickOrTwoLateUntilTheGlideEnds() {
        gate.ping(ping(1));
        gate.close();
        assertTrue(gate.ping(ping(2)));
        assertEquals(List.of(), gate.tick());
        gate.ping(ping(3));
        assertEquals(List.of(2), ids(gate.tick()));
        assertFalse(gate.holds(2));
        gate.glideEnded();
        gate.ping(ping(4));
        assertEquals(List.of(), gate.tick());
        assertEquals(List.of(), gate.tick());
        assertEquals(List.of(3, 4), ids(gate.open(false)));
        assertFalse(gate.urgent());
        assertEquals(0, gate.size());
    }

    @Test void urgentWhenThePingBeforeTheMessageWasAnswered() {
        gate.ping(ping(1));
        gate.close();
        gate.glideEnded();
        assertTrue(gate.urgent());
        gate.close();
        assertFalse(gate.urgent());
    }

    @Test void notUrgentWithoutAnyPings() {
        gate.close();
        gate.glideEnded();
        assertFalse(gate.urgent());
    }

    @Test void openedEarlyNeedsANewStart() {
        gate.close();
        gate.ping(ping(1));
        assertEquals(List.of(1), ids(gate.open(true)));
        assertTrue(gate.urgent());
        // The message for the glide that was ended still comes, and changes nothing.
        gate.glideEnded();
        assertFalse(gate.ping(ping(2)));
    }

    @Test void sameIdTwiceStaysInOrder() {
        gate.close();
        gate.ping(ping(7));
        gate.ping(ping(7));
        assertEquals(List.of(7, 7), ids(gate.open(false)));
    }
}
