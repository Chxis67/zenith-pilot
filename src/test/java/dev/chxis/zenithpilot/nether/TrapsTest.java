package dev.chxis.zenithpilot.nether;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Tight places: what is remembered of them, and that it doesn't go down to the monsters there again and again. */
class TrapsTest {
    /** A slot 3 wide and 15 high under the roof. A gap one block wide leads from its end into a hall. */
    private static Terrain slot() {
        return Terrain.made(16, 24, TrapsTest::slot);
    }

    private static int slot(int x, int y, int z) {
        boolean slot = x >= 127 && x < 130 && y >= 105 && y < 120 && z >= 20 && z < 46, gap = x == 128 && y >= 108 && y < 110 && z >= 46 && z < 52;
        boolean hall = x > 90 && x < 170 && y > 50 && y < 110 && z >= 52 && z < 370;
        return slot || gap || hall ? Terrain.AIR : Terrain.SOLID;
    }

    private static FakeGame inSlot(long seed, double y, boolean login) {
        var faults = NetherSim.faults("normal");
        faults.crowd = true;
        faults.startFalling = login;
        var g = new FakeGame(slot(), faults, seed, new RouteSearch(), 128.5, y, 32.5, 128, 340, 30);
        g.ping = 4;
        if (login) {
            g.health = 3;
            g.flight.justJoined();
        }
        return g;
    }

    private static void untilItEnds(FakeGame g) {
        for (int i = 0; i < 400 && g.tick(); i++) { }
        assertFalse(g.dead, g.end);
    }

    @Test void staysInTheAirWhereItIsTooTightAndMonstersStandBelow() {
        for (long seed = 1; seed <= 6; seed++) {
            var g = inSlot(seed, 114, false);
            untilItEnds(g);
            assertTrue(g.end != null && g.end.startsWith(NetherFlight.TIGHT) && g.end.contains("stays in the air"), g.end);
            assertFalse(g.onGround);
            assertEquals(0, g.crowdHits);
            assertTrue(g.traps.near(128, 32), "forgot it");
        }
    }

    @Test void sinksAndEatsFirstAfterALoginWithLittleHealth() {
        for (long seed = 1; seed <= 6; seed++) {
            var g = inSlot(seed, 116, true);
            untilItEnds(g);
            assertEquals(0, g.hardWalls + g.pops);
            assertEquals(0, g.crowdHits);
        }
    }

    @Test void remembersPlacesOnceAndGivesThemToBeSaved() {
        var traps = new Traps();
        traps.add(10, 110, 20);
        traps.add(12, 111, 21);
        assertEquals(1, traps.all().size());
        assertTrue(traps.near(30, 20) && !traps.near(60, 20));
        var again = new Traps();
        again.set(traps.all());
        assertTrue(again.near(10, 20));
        assertEquals(1, again.around(100, 20, 100).size());
    }

    @Test void knowsTheWayBackToWhereItWasWide() {
        var land = RouteSearchTest.seen(slot(), -2, 26);
        var traps = new Traps();
        for (double z = 70; z >= 52; z -= 4) traps.came(land, 128.5, 80, z);
        for (double z = 48; z >= 30; z -= 4) traps.came(land, 128.5, 80, z);
        double[][] back = traps.back(128.5, 80, 30);
        assertNotNull(back);
        assertTrue(back[0][2] < 34 && back[back.length - 1][2] > 52, back[0][2] + " to " + back[back.length - 1][2]);
        assertNull(traps.back(128.5, 80, 30), "only once");
    }

    @Test void aLongJumpIsNoWayItCame() {
        var land = RouteSearchTest.seen(slot(), -2, 26);
        var traps = new Traps();
        traps.came(land, 128.5, 80, 100);
        traps.came(land, 128.5, 112, 32);
        assertNull(traps.back(128.5, 112, 32));
    }

    /** The way seems to go on where nothing is known yet, and it is a dead end. */
    @Test void waitsForLateLandBeforeItTakesOffBetweenWalls() {
        for (long seed = 1; seed <= 4; seed++) {
            var faults = NetherSim.faults("normal");
            faults.notYet = z -> z >= 3;
            faults.notUntil = 120;
            var g = new FakeGame(slot(), faults, seed, new RouteSearch(), 128.5, 105, 32.5, 128, 340, 30);
            g.gliding = false;
            g.onGround = true;
            while (g.t < 119 && g.tick()) assertEquals(0, g.usedRockets, "took off at " + g.t);
            assertTrue(g.flight.doing().startsWith("Waiting for"), g.flight.doing());
        }
    }

    /** A spring in the wall of the slot runs down to where it would wait. */
    @Test void doesNotWaitWhereLavaRunsTo() {
        for (long seed = 1; seed <= 4; seed++) {
            var faults = NetherSim.faults("normal");
            faults.oldLand = 0;
            faults.notYet = z -> z >= 3;
            faults.notUntil = 300;
            var spring = slot().with(126, 26, 126, 26, (x, y, z) -> x == 126 && y == 108 && z == 26 ? Terrain.LAVA : slot(x, y, z));
            var g = new FakeGame(spring, faults, seed, new RouteSearch(), 128.5, 105, 32.5, 128, 340, 30);
            g.gliding = false;
            g.onGround = true;
            while (g.t < 300 && g.tick()) assertEquals(0, g.lavaTicks, "in lava at " + g.t + " " + g.flight.doing());
        }
    }
}
