package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.follow.TrailBrain;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Another trail flies across ours. We stay on ours. */
class CrossingTest {
    /** In chunks, all through 0,0 or from there. */
    private final Set<Long> old = new HashSet<>();
    private final Set<Long> map = new HashSet<>();
    /** Ticks of circling after which the program starts again, or 0. */
    private int restart;
    private final List<Flight.Kind> kinds = new ArrayList<>();
    private Sim sim;
    private TrailFlight flight;
    private long time;

    private static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }

    /** Seven chunks wide, from one distance to another in some direction. */
    private void trail(double degrees, double from, double to) { trail(0, 0, degrees, from, to); }

    /** The same through another place. */
    private void trail(double atX, double atZ, double degrees, double from, double to) {
        double dx = Math.cos(Math.toRadians(degrees)), dz = Math.sin(Math.toRadians(degrees));
        for (int x = -230; x <= 230; x++) for (int z = -230; z <= 230; z++) {
            double along = (x + .5 - atX) * dx + (z + .5 - atZ) * dz, beside = Math.abs((x + .5 - atX) * dz - (z + .5 - atZ) * dx);
            if (along >= from - 3 && along <= to && beside <= 3.5) old.add(key(x, z));
        }
    }

    private void start(TrailBrain.Memory memory) {
        sim.course = flight = new TrailFlight(memory, (float) sim.yaw, (x, z) -> {
            // The map keeps what we have seen.
            if (Math.hypot(x - sim.x / 16, z - sim.z / 16) <= 9) map.add(key(x, z));
            return !map.contains(key(x, z)) ? Age.UNKNOWN : old.contains(key(x, z)) ? Age.OLD : Age.NEW;
        }, (x, z) -> Math.hypot(x - sim.x / 16, z - sim.z / 16) <= 9, () -> time, () -> false);
    }

    /** Flies in from the west until it is far out. Returns the direction from the middle in which it ended up. */
    private double fly() {
        sim = new Sim(-150 * 16, 0, -90);
        start(null);
        boolean in = false;
        int circling = 0;
        for (int i = 0; i < 6000; i++) {
            time += 50;
            sim.tick();
            if (flight.describe().contains("crossing") && ++circling == restart) {
                SavedTask saved = new SavedTask();
                flight.store(saved);
                kinds.addAll(flight.events().stream().map(Flight.Event::kind).toList());
                start(saved.memory);
            }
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

    /** It must look at the crossing again, because it had not decided yet. */
    @ParameterizedTest
    @CsvSource({"30, 90", "30, 120", "-30, -90", "60, 120", "60, 140", "-60, -120"})
    void followsItsOwnBendAfterARestartWhileCircling(int bend, int other) {
        restart = 200;
        followsItsOwnBendAndNotTheOther(bend, other);
    }

    /** The second one must not make it think that ours turned at the first. */
    @ParameterizedTest
    @CsvSource({"60, 120, 10", "60, -60, 14", "90, 45, 12", "45, 90, 18", "120, 50, 22", "50, 130, 8"})
    void goesStraightOnWhereTwoCross(int one, int two, int apart) {
        trail(180, 0, 220);
        trail(0, 0, 220);
        trail(one, -220, 220);
        trail(apart, 0, two, -220, 220);
        assertEquals(0, fly(), 6, kinds.toString());
        assertEquals(0, turnedBack(), kinds.toString());
    }

    @ParameterizedTest
    @CsvSource({"40, 75, 130", "-50, 60, -90", "70, 110, 30", "30, 90, 60"})
    void followsItsOwnBendWhereTwoCross(int bend, int one, int two) {
        trail(180, 0, 220);
        trail(bend, 0, 220);
        trail(one, -220, 220);
        trail(two, -220, 220);
        assertEquals(bend, fly(), 6, kinds.toString());
    }

    /** Ours stops shortly before or behind the other one, and goes on straight ahead. */
    @ParameterizedTest
    @CsvSource({"60, -4, 9", "90, 0, 10", "120, 2, 11", "-60, -9, 5", "50, 3, 12", "-110, -6, 8"})
    void goesOnBehindAGapAtACrossing(int other, int from, int to) {
        trail(180, -from + 3, 220);
        trail(0, to + 3, 220);
        trail(other, -220, 220);
        assertEquals(0, fly(), 6, kinds.toString());
    }

    /** Where a trail ends at another one there is nothing behind it, so it takes one side and doesn't circle again and again. */
    @ParameterizedTest
    @ValueSource(ints = {60, 90, 120})
    void takesOneSideWhereItsOwnEndsAtAnother(int other) {
        trail(180, 0, 220);
        trail(other, -220, 220);
        fly();
        assertEquals(0, turnedBack(), kinds.toString());
    }

    /** Random crossings of all kinds, always the same ones. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16})
    void staysOnItsOwnAtRandomCrossings(int seed) {
        Random r = new Random(seed);
        trail(180, 0, 220);
        trail(0, 0, 220);
        for (int i = 1 + r.nextInt(3); i > 0; i--) trail(r.nextInt(40), 0, 40 + r.nextInt(101), -220, 220);
        assertEquals(0, fly(), 6, kinds.toString());
    }
}
