package dev.chxis.zenithpilot.ground;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Portals the game puts where there is nothing beside them to stand on. */
class WayOutTest {
    private static final int RUNS = 300 * Integer.getInteger("many", 1);

    /** What is beside the portal: x is 1 on one side and -1 on the other, y counts from the feet. */
    private static World portal(int seed, Function<Cell, Kind> beside) {
        Flat land = new Flat() {
            @Override public Kind at(int x, int y, int z) {
                if (x != 0) return y < 60 ? Kind.LAVA : beside.apply(new Cell(x, y - 64, z));
                if (z < -1 || z > 2 || y < 63 || y > 67) return beside.apply(new Cell(1, y - 64, z));
                return z == -1 || z == 2 || y == 63 || y == 67 ? Kind.OBSIDIAN : Kind.PORTAL;
            }
        };
        World w = new World(land, new Random(seed));
        w.quick = 2; // blocks in the air are fine there
        w.delay = seed % 4 * 7;
        w.frame = new Frame(new Cell(0, 63, -1), false);
        w.stand(0.5, 64, 0.5);
        assertEquals(Kind.PORTAL, w.at(0, 64, 0));
        assertTrue(Walk.exits(w, Walk.feet(w)).isEmpty());
        return w;
    }

    private static WayOut run(World w) {
        WayOut o = new WayOut(6);
        for (int i = 0; i < 20; i++) w.run(Act.still(w));
        for (int t = 0; t < 2000 && o.state() == WayOut.State.WORKING; t++) w.run(o.tick(w));
        for (int i = 0; i < 60; i++) w.run(Act.still(w));
        assertEquals(new Cell(0, 64, 0), Walk.feet(w), "it stays in the portal");
        return o;
    }

    private static void opens(World w) {
        WayOut o = run(w);
        assertEquals(WayOut.State.DONE, o.state(), o.why());
        var exits = Walk.exits(w, Walk.feet(w));
        assertFalse(exits.isEmpty());
        for (Cell c : exits) for (Side s : Side.values()) if (s != Side.DOWN) assertNotEquals(Kind.LAVA, w.real(c.to(s)));
        assertTrue(w.frame.lit(w));
    }

    @Test void onALedge() {
        for (int i = 0; i < RUNS; i++) opens(portal(i, c -> Kind.AIR));
    }

    @Test void inRock() {
        for (int i = 0; i < RUNS; i++) opens(portal(i, c -> Kind.GROUND));
    }

    /** As it was found on the test server: a pool of lava on one side, and nothing on the other. */
    @Test void awayFromThePool() {
        for (int i = 0; i < RUNS; i++) {
            World w = portal(i, c -> c.x() < 0 && c.y() < 0 ? Kind.LAVA : c.y() < -1 ? Kind.HARM : Kind.AIR);
            opens(w);
            assertEquals(Kind.LAVA, w.real(new Cell(-1, 63, 0)));
        }
    }

    @Test void notIntoLavaOnBothSides() {
        assertEquals(WayOut.State.FAILED, run(portal(0, c -> c.y() < 0 ? Kind.LAVA : Kind.AIR)).state());
    }

    @Test void neverLetsLavaIn() {
        for (int i = 0; i < 40; i++) {
            World w = portal(i, c -> Math.abs(c.x()) > 1 ? Kind.LAVA : Kind.GROUND);
            WayOut o = run(w);
            assertEquals(WayOut.State.FAILED, o.state());
            assertEquals(Kind.GROUND, w.real(new Cell(1, 65, 0)));
        }
    }

    @Test void givesUpWhenNothingStaysInTheAir() {
        for (int i = 0; i < 40; i++) {
            World w = portal(i, c -> Kind.AIR);
            w.noAir = true;
            assertEquals(WayOut.State.FAILED, run(w).state());
        }
    }
}
