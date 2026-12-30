package dev.chxis.zenithpilot.task;

import dev.chxis.stashfinder.core.Vec2;
import dev.chxis.zenithpilot.core.WorldMap.Age;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TrailJudgeTest {
    /** Trails in chunks, 7 wide. */
    private final Set<Long> old = new HashSet<>();
    private final List<Flight.Event> events = new ArrayList<>();
    private boolean leave = true;
    private Sim sim;
    private TrailFlight flight;
    private long time;

    private void line(int x1, int z1, int x2, int z2) {
        int n = Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1));
        for (int i = 0; i <= n; i++) for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++)
            old.add(key(x1 + (x2 - x1) * i / Math.max(1, n) + dx, z1 + (z2 - z1) * i / Math.max(1, n) + dz));
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }

    /** Legs of 120 chunks across, 40 apart, going east from x. */
    private int zigzag(int x, int z, int legs) {
        for (int i = 0; i < legs; i++, x += 40) {
            int from = i % 2 == 0 ? z : z + 120, to = i % 2 == 0 ? z + 120 : z;
            line(x, from, x, to);
            line(x, to, x + 40, to);
        }
        return x;
    }

    private TrailFlight fly(dev.chxis.stashfinder.follow.TrailBrain.Memory memory) {
        return new TrailFlight(memory, (float) sim.yaw, (x, z) -> {
            if (Math.max(Math.abs(x - sim.x / 16), Math.abs(z - sim.z / 16)) > 9) return Age.UNKNOWN;
            return old.contains(key(x, z)) ? Age.OLD : Age.NEW;
        }, (x, z) -> Math.max(Math.abs(x - sim.x / 16), Math.abs(z - sim.z / 16)) <= 9, () -> time, () -> leave);
    }

    private void minutes(double m) {
        for (int i = 0; i < m * 1200; i++) {
            time += 50;
            sim.tick();
            events.addAll(flight.events());
        }
    }

    private void start(double x, double z, double yaw) {
        sim = new Sim(x * 16, z * 16, yaw);
        sim.course = flight = fly(null);
    }

    private List<Flight.Kind> kinds() { return events.stream().map(Flight.Event::kind).collect(Collectors.toList()); }

    /** A straight trail crosses the way into a zigzag, all far out in the world. */
    private void crossing() {
        line(1000, 1000, 1200, 1000);
        line(1100, 400, 1100, 1700);
        zigzag(1200, 1000, 30);
    }

    @Test void leavesAZigzagForATrailItCrossed() {
        crossing();
        start(1002, 1000, -90);
        minutes(25);
        assertTrue(kinds().contains(Flight.Kind.ZIGZAG_LEFT), events.toString());
        assertEquals(Flight.Kind.BRANCH_TAKEN, kinds().get(kinds().indexOf(Flight.Kind.ZIGZAG_LEFT) + 1), "leaving isn't an end: " + events);
        Vec2 taken = events.stream().filter(e -> e.kind() == Flight.Kind.BRANCH_TAKEN).findFirst().orElseThrow().at();
        assertTrue(Math.abs(taken.x() / 16 - 1100) < 12, taken.toString());
        assertTrue(taken.z() / 16 > 1000, "rather away from the middle of the world: " + taken);
    }

    @Test void staysWhenItIsToldTo() {
        crossing();
        leave = false;
        start(1002, 1000, -90);
        minutes(25);
        assertFalse(kinds().contains(Flight.Kind.ZIGZAG_LEFT), events.toString());
        assertTrue(sim.x / 16 > 1500, "further along the zigzag");
    }

    @Test void saysOnceThatItZigzagsWhenThereIsNothingBetter() {
        line(1000, 1000, 1200, 1000);
        zigzag(1200, 1000, 30);
        start(1002, 1000, -90);
        minutes(30);
        assertEquals(1, kinds().stream().filter(k -> k == Flight.Kind.ZIGZAG).count(), events.toString());
        assertFalse(kinds().contains(Flight.Kind.TRAIL_LOST), events.toString());
        assertTrue(sim.x / 16 > 1500);
    }

    @Test void comesBackToTheZigzagAlsoAfterARestart() {
        line(1000, 1000, 1200, 1000);
        line(1100, 930, 1100, 1070);
        zigzag(1200, 1000, 30);
        start(1002, 1000, -90);
        while (!kinds().contains(Flight.Kind.ZIGZAG_LEFT) && time < 40 * 60_000) minutes(.1);
        double reached = sim.x / 16;
        SavedTask saved = new SavedTask();
        flight.store(saved);
        saved = SavedTask.GSON.fromJson(SavedTask.GSON.toJson(saved), SavedTask.class);
        assertTrue(TrailFlight.valid(saved.memory));
        sim.course = flight = fly(saved.memory);
        minutes(45);
        assertTrue(sim.x / 16 > reached + 150, "went on with the zigzag from " + reached + ", now at " + sim.x / 16 + " " + events);
    }

    @Test void aLongStraightTrailWithABendIsLeftAlone() {
        line(1000, 1000, 1700, 1000);
        line(1100, 400, 1100, 1700);
        line(1700, 1000, 1700, 1900);
        start(1002, 1000, -90);
        minutes(12);
        assertFalse(kinds().contains(Flight.Kind.ZIGZAG_LEFT) || kinds().contains(Flight.Kind.ZIGZAG), events.toString());
        assertTrue(sim.z / 16 > 1200);
    }
}
