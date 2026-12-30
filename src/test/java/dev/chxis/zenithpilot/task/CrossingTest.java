package dev.chxis.zenithpilot.task;

import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Another trail flies across ours. We stay on ours. */
class CrossingTest {
    /** In chunks, all through 0,0 or from there. */
    private final Set<Long> old = new HashSet<>();
    private final List<Flight.Kind> kinds = new ArrayList<>();
    private Sim sim;
    private TrailFlight flight;
    private long time;

    private static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }

    /** Seven chunks wide, from one distance to another in some direction. */
    private void trail(double degrees, double from, double to) {
        double dx = Math.cos(Math.toRadians(degrees)), dz = Math.sin(Math.toRadians(degrees));
        for (int x = -230; x <= 230; x++) for (int z = -230; z <= 230; z++) {
            double along = (x + .5) * dx + (z + .5) * dz, beside = Math.abs((x + .5) * dz - (z + .5) * dx);
            if (along >= from - 3 && along <= to && beside <= 3.5) old.add(key(x, z));
        }
    }

    /** Flies in from the west until it is far out. Returns the direction from the middle in which it ended up. */
    private double fly() {
        sim = new Sim(-150 * 16, 0, -90);
        sim.course = flight = new TrailFlight(null, -90, (x, z) -> {
            if (Math.hypot(x - sim.x / 16, z - sim.z / 16) > 9) return Age.UNKNOWN;
            return old.contains(key(x, z)) ? Age.OLD : Age.NEW;
        }, (x, z) -> Math.hypot(x - sim.x / 16, z - sim.z / 16) <= 9, () -> time, () -> false);
        boolean in = false;
        for (int i = 0; i < 6000; i++) {
            time += 50;
            sim.tick();
            for (Flight.Event e : flight.events()) kinds.add(e.kind());
            double far = Math.hypot(sim.x, sim.z) / 16;
            in |= far < 20;
            if (in && far > 100) return Math.toDegrees(Math.atan2(sim.z, sim.x));
        }
        return fail("It never got away from the crossing: " + kinds);
    }

    private int turnedBack() { return (int) kinds.stream().filter(k -> k == Flight.Kind.CORRECTED).count(); }

    @ParameterizedTest
    @ValueSource(ints = {40, 60, 90, 120, 140})
    void goesStraightOnWhereAnotherCrosses(int other) {
        trail(180, 0, 220);
        trail(0, 0, 220);
        trail(other, -220, 220);
        assertEquals(0, fly(), 6, kinds.toString());
    }

    /** Ours turns right where another one goes straight through. */
    @ParameterizedTest
    @CsvSource({"30, 90", "30, 120", "-30, -90", "60, 120", "60, 140", "-60, -120"})
    void followsItsOwnBendAndNotTheOther(int bend, int other) {
        trail(180, 0, 220);
        trail(bend, 0, 220);
        trail(other, -220, 220);
        assertEquals(bend, fly(), 6, kinds.toString());
    }

    @Test
    void savesTheOtherTrailForLater() {
        trail(180, 0, 220);
        trail(30, 0, 220);
        trail(90, -220, 220);
        fly();
        assertTrue(kinds.contains(Flight.Kind.BRANCH_SAVED), kinds.toString());
    }

    /** Only one trail here, so there is no wrong way to come back from. */
    @ParameterizedTest
    @ValueSource(ints = {60, 90, 120, 135, 145, -135})
    void neverTurnsBackAtACorner(int bend) {
        trail(180, 0, 220);
        trail(bend, 0, 220);
        assertEquals(bend, fly(), 6, kinds.toString());
        assertEquals(0, turnedBack(), kinds.toString());
    }

    @ParameterizedTest
    @CsvSource({"30, -30", "0, 60", "45, -90"})
    void neverTurnsBackWhereItOnlySplits(int one, int two) {
        trail(180, 0, 220);
        trail(one, 0, 220);
        trail(two, 0, 220);
        fly();
        assertEquals(0, turnedBack(), kinds.toString());
    }
}
