package dev.chxis.zenithpilot.fly;

import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** What can kill the account on the ground during a trip. */
class DangerTest {
    @TempDir Path folder;
    private FakeClient c;

    @BeforeEach void start() {
        c = new FakeClient(folder);
        c.pack();
        c.tick(60);
        c.fly.beginTrip(100_000, 0);
        c.settle();
        c.tick(50);
    }

    @AfterEach void end() { c.end(); }

    @Test void looksRoundBeforeTheWorldIsThere() {
        c.joinAgain();
        c.monster(EntityType.CREEPER, 8.5, FakeClient.FLOOR, 14.5);
        c.tick(5);
        assertEquals(1, c.outs.size(), c.doing());
    }

    /** Nothing moves there while it is gone. */
    @Test void doesSomethingElseWhenItComesBackToAMonster() {
        c.tick(30);
        c.monster(8.5, FakeClient.FLOOR, 14.5);
        c.tick(3);
        assertEquals(List.of(5), c.outs, c.doing());
        c.joinAgain();
        c.tick(60);
        assertEquals(List.of(5), c.outs, c.doing());
        assertFalse(c.fly.ground().busy(), "it takes off: " + c.doing());
    }

    /** Beside the portal in the nether, looking round. */
    private void across() {
        c.world(true);
        c.portal();
        c.tick(60);
        assertTrue(c.fly.inTheNether(), c.doing());
    }

    @Test void leavesInTheMiddleOfAStep() {
        c.tick(30);
        assertTrue(c.doing().contains("Building a portal"), c.doing());
        c.health = 6;
        c.tick(4);
        assertEquals(List.of(0), c.outs, c.doing());
    }

    @Test void goesOnAfterATotemUnlessItIsHitAgain() {
        across();
        c.totem();
        c.health = 9;
        c.tick(30);
        assertEquals(List.of(), c.outs, "it has time to heal");
        c.health = 6;
        c.tick(4);
        assertEquals(List.of(0), c.outs, c.doing());
    }

    /** They are nearly everywhere, and still there after the next login. */
    @Test void staysWithAGhastFarAway() {
        across();
        c.monster(EntityType.GHAST, 8.5, FakeClient.FLOOR + 3, 50.5);
        c.tick(3);
        assertEquals(List.of(), c.outs);
    }

    /** The fire is still there at the next login. */
    @Test void eatsInsteadOfLeavingWhenItOnlyBurns() {
        c.burn();
        c.health = 7;
        c.tick(6);
        assertEquals(List.of(), c.outs, c.doing());
        assertTrue(c.doing().endsWith("Eating"), c.doing());
        c.monster(8.5, FakeClient.FLOOR, 14.5);
        c.tick(2);
        assertEquals(1, c.outs.size(), "unless something is there");
    }

    @Test void eatsRightAfterTheLoginWhenItBurns() {
        c.joinAgain();
        c.burn();
        c.health = 5;
        c.tick(3);
        c.health = 4;
        c.tick(3);
        assertTrue(c.doing().endsWith("Eating"), c.doing());
        assertEquals(List.of(), c.outs);
    }
}
