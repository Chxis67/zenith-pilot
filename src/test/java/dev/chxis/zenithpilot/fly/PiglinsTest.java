package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.EntityLiving;
import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Hollow;
import dev.chxis.zenithpilot.ground.Nook;
import dev.chxis.zenithpilot.trip.Trip;
import org.geysermc.mcprotocollib.protocol.data.game.entity.EquipmentSlot;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** What waits for it where it comes out in the nether, and what hits it when it takes off there. */
class PiglinsTest {
    private static final int FLOOR = FakeClient.FLOOR;
    @TempDir Path folder;
    private FakeClient c;

    @BeforeEach void start() {
        c = new FakeClient(folder);
        c.pack();
        c.tick(60);
        c.fly.beginTrip(40_000, 0);
        c.settle();
        c.tick(50);
    }

    @AfterEach void end() { c.end(); }

    /** A long cave, five wide and ten high, with a pocket off to the side. It comes out at one end of it. */
    private void cave() {
        int rack = BlockRegistry.NETHERRACK.minStateId();
        c.world(true, 4, (x, y, z) -> rack);
        air(2, 79, 6, 10); // goes on where nothing is loaded
        air(20, 24, 6, 26);
        c.portal();
    }

    private void air(int x1, int x2, int z1, int z2) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) for (int y = FLOOR; y < FLOOR + 10; y++) c.block(x, y, z, "air");
    }

    private void piglin(int id, double x, double y, double z, String hand) {
        c.monster(EntityType.PIGLIN, id, x, y, z, false);
        ((EntityLiving) CACHE.getEntityCache().get(id)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get(hand).id(), 1));
    }

    private boolean until(int most, BooleanSupplier what) {
        for (int i = 0; i < most; i++) {
            if (what.getAsBoolean()) return true;
            c.tick(1);
            if (FakeClient.get(c.fly.tripWork(), "looking") instanceof java.util.concurrent.CompletableFuture<?> f) f.join(); // on another thread
        }
        return false;
    }

    private String see() {
        try {
            var m = GroundWork.class.getDeclaredMethod("foes");
            m.setAccessible(true);
            return m.invoke(c.fly.ground()) + " " + c.fly.ground().ready() + c.fly.ground().seen() + FakeClient.get(c.fly.tripWork(), "hollow") + FakeClient.get(c.fly.tripWork(), "verdict");
        } catch (ReflectiveOperationException e) { return e.toString(); }
    }

    private boolean flies() { return c.doing().contains("Stepping out") || c.doing().contains("Flying"); }

    @Test void fliesOutOfACaveWithNobodyInIt() {
        cave();
        assertFalse(until(600, () -> c.doing().contains("Going back") || flies() && c.doing().contains("Stepping out") && FakeClient.get(c.fly.tripWork(), "now") instanceof Trip.Do d && d.what() != Trip.What.STEP_OUT), c.doing());
        assertTrue(until(1, () -> FakeClient.get(c.fly.tripWork(), "hollow") instanceof Hollow.View v && v.narrow() && !v.shut()), this::see);
    }

    @Test void doesNotFlyInACaveWithPiglinsRoundTheCorner() {
        cave();
        piglin(5, 22.5, FLOOR, 24.5, "golden_sword");
        piglin(6, 21.5, FLOOR, 24.5, "golden_sword");
        assertFalse(until(100, this::flies), c.doing());
        assertTrue(until(600, () -> c.doing().contains("Digging") || c.doing().contains("Going back")), () -> c.doing() + see());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** Away from them, when that leads to where there is room. */
    @Test void digsAwayFromThemWhenItCan() {
        cave();
        piglin(5, 22.5, FLOOR, 24.5, "golden_sword");
        assertTrue(until(100, () -> c.saved().leg == Trip.Leg.IN), c.doing());
        c.joinAgain();
        piglin(5, 22.5, FLOOR, 24.5, "golden_sword");
        FakeClient.set(c.fly.tripWork(), "hollow", new Hollow.View(10, -1, false, new Hollow.Way(List.of(new Cell(8, FLOOR, 7), new Cell(8, FLOOR, 6), new Cell(8, FLOOR, 5)), 1, 2), new Cell(8, FLOOR, 7)));
        assertTrue(until(100, () -> FakeClient.get(c.fly.tripWork(), "now") instanceof Trip.Do d && d.what() == Trip.What.TUNNEL), () -> c.doing() + see());
        // When that doesn't work it has to find back to the portal.
        assertEquals(new Cell(8, FLOOR, 7), c.saved().beside);
    }

    /** As soon as they are there, and before it looks round for long. */
    @Test void closesItselfInAtOnce() {
        cave();
        piglin(5, 14.5, FLOOR, 8.5, "golden_sword");
        assertTrue(until(20, () -> c.doing().contains("Closing")), c.doing());
    }

    @Test void goesUpBeforeItFliesAwayFromThem() {
        c.world(true, 4, (x, y, z) -> BlockRegistry.NETHERRACK.minStateId());
        air(2, 79, 2, 14);
        c.portal();
        piglin(5, 14.5, FLOOR, 8.5, "golden_sword");
        assertTrue(until(20, () -> c.doing().contains("Closing")), c.doing());
        var nook = (dev.chxis.zenithpilot.ground.Nook) FakeClient.get(c.fly.ground(), "nook");
        for (Cell w : nook.walls()) c.block(w.x(), w.y(), w.z(), "netherrack");
        assertTrue(until(400, () -> c.doing().contains("Stepping out")), c.doing());
        c.at(nook.front().middleX(), FLOOR, nook.front().middleZ());
        for (int id = 6; id < 9; id++) piglin(id, 9 + id, FLOOR + 1, 7.5, "golden_sword"); // it sees them over the wall
        c.monster(EntityType.GHAST, 20, 18.5, FLOOR + 5, 8.5, false);
        assertTrue(until(400, () -> c.doing().contains("up out of reach") || c.doing().contains("back")), () -> c.doing() + see());
        assertTrue(c.doing().contains("up out of reach"), () -> c.doing() + see());
        // Up there the flight finds no way, so it has to get down again and back into the portal.
        c.tick(1);
        c.fly.ground().cancel();
        c.at(nook.front().middleX(), FLOOR + 4, nook.front().middleZ());
        for (int y = 0; y < 4; y++) c.block(nook.front().x(), FLOOR + y, nook.front().z(), "netherrack");
        c.fly.ground().back(nook.front());
        for (int i = 0; i < 80 && !c.doing().contains("down again"); i++) {
            c.fly.ground().count();
            c.fly.ground().tick(false);
        }
        assertTrue(c.doing().contains("down again"), c.doing());
        assertEquals(0, c.outs.size(), c.warning());
    }

    /** One of them can stand where a block belongs. */
    @Test void triesAMissingWallAgain() {
        cave();
        piglin(5, 14.5, FLOOR, 8.5, "golden_sword");
        assertTrue(until(20, () -> c.doing().contains("Closing")), c.doing());
        var nook = (dev.chxis.zenithpilot.ground.Nook) FakeClient.get(c.fly.ground(), "nook");
        for (Cell w : nook.walls().subList(1, nook.walls().size())) c.block(w.x(), w.y(), w.z(), "netherrack");
        c.tick(60);
        assertTrue(until(100, () -> c.doing().contains("Closing")), () -> c.doing() + see());
        Cell w = nook.walls().getFirst();
        c.block(w.x(), w.y(), w.z(), "netherrack");
        assertTrue(until(100, () -> !c.doing().contains("Closing")), c.doing());
        assertTrue(c.fly.ground().closed());
        assertEquals(0, c.outs.size(), c.warning());
    }

    /** It would take off against its own walls. */
    @Test void doesNotFlyFromInThereUnderALowRoof() {
        c.world(true, 4, (x, y, z) -> BlockRegistry.NETHERRACK.minStateId());
        for (int x = 2; x < 80; x++) for (int z = 2; z < 15; z++) for (int y = FLOOR; y < FLOOR + (Math.abs(x - 8) < 3 ? 5 : 12); y++) c.block(x, y, z, "air");
        c.portal();
        piglin(5, 14.5, FLOOR, 8.5, "golden_sword");
        assertTrue(until(20, () -> c.doing().contains("Closing")), c.doing());
        var nook = (dev.chxis.zenithpilot.ground.Nook) FakeClient.get(c.fly.ground(), "nook");
        for (Cell w : nook.walls()) c.block(w.x(), w.y(), w.z(), "netherrack");
        assertFalse(until(100, () -> FakeClient.get(c.fly.tripWork(), "now") instanceof Trip.Do d && (d.what() == Trip.What.STEP_OUT || d.what() == Trip.What.FLY)), () -> c.doing() + see());
    }

    /** Behind rock they don't matter. */
    @Test void fliesWhenTheyAreInAnotherCave() {
        cave();
        for (int x = 20; x <= 24; x++) for (int y = FLOOR; y < FLOOR + 10; y++) c.block(x, y, 14, "netherrack");
        piglin(5, 22.5, FLOOR, 24.5, "golden_sword");
        assertTrue(until(600, this::flies), c.doing());
    }

    /** One hit of a brute takes 14 health with the elytra on. */
    @Test void leavesABruteBeforeItIsThere() {
        cave();
        c.monster(EntityType.PIGLIN_BRUTE, 5, 13.5, FLOOR, 10.5, false);
        until(400, () -> !c.outs.isEmpty()); // no wall ever gets there
        assertEquals(List.of(5), c.outs, () -> c.warning() + c.doing() + see());
        assertTrue(c.warning().contains("a piglin brute"), c.warning());
    }

    @Test void leavesTwoWithCrossbows() {
        cave();
        piglin(5, 13.5, FLOOR, 10.5, "crossbow");
        piglin(6, 12.5, FLOOR, 10.5, "crossbow");
        until(400, () -> !c.outs.isEmpty()); // no wall ever gets there
        assertEquals(List.of(5), c.outs, () -> c.warning() + c.doing() + see());
    }

    /** Once it has left because of one and is back in the portal, it doesn't walk out to it. */
    @Test void goesBackThroughThePortalWhenTheyAreStillThere() {
        cave();
        c.leg(Trip.Leg.IN);
        c.saved().fled = true;
        c.joinAgain();
        c.monster(EntityType.HOGLIN, 5, 13.5, FLOOR, 10.5, false);
        assertTrue(until(400, () -> c.doing().contains("Going back")), () -> c.doing() + see());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** In the air over the floor of the nether, on the way. */
    private void glides(double speed) {
        c.world(true);
        c.leg(Trip.Leg.FLY);
        c.at(8.5, FLOOR + 6, 8.5);
        c.glide(true);
        com.zenith.Globals.BOT.getVelocity().set(speed, 0, 0);
        c.tick(60);
        assertEquals(List.of(), c.outs, c.warning());
    }

    @Test void leavesWhenAPiglinHitsItInTheAirAndItIsStillThere() {
        glides(0.6);
        c.at(8.5, FLOOR + 6, 8.5);
        piglin(5, 10.5, FLOOR + 5, 8.5, "golden_sword");
        c.tick(3);
        assertEquals(List.of(), c.outs, "nothing has hit it: " + c.warning());
        c.health = 12;
        c.tick(8);
        assertEquals(List.of(5), c.outs, c.warning());
        assertTrue(c.warning().contains("piglin"), c.warning());
        // Nothing moves there while it is gone.
        c.joinAgain();
        piglin(5, 10.5, FLOOR + 5, 8.5, "golden_sword");
        c.tick(5);
        assertEquals(List.of(5, 0), c.outs, c.warning());
    }

    @Test void fliesOnWhenItIsAwayFromThatAtOnce() {
        glides(1.5);
        c.at(8.5, FLOOR + 6, 8.5);
        piglin(5, 10.5, FLOOR + 5, 8.5, "golden_sword");
        c.tick(1);
        c.health = 12;
        c.tick(1);
        CACHE.getEntityCache().getEntities().clear();
        piglin(5, 30.5, FLOOR, 8.5, "golden_sword");
        c.tick(60);
        assertEquals(List.of(), c.outs, c.warning());
    }

    @Test void leavesWithLittleHealthAndAPiglinBesideAlsoAfterATotem() {
        glides(0.6);
        c.at(8.5, FLOOR + 6, 8.5);
        c.health = 7;
        c.tick(1);
        piglin(5, 10.5, FLOOR + 5, 8.5, "golden_sword");
        c.totem();
        c.health = 5;
        c.tick(3);
        assertEquals(1, c.outs.size(), c.warning());
        assertTrue(c.warning().contains("piglin"), c.warning());
    }

    @Test void leavesOnTheGroundAfterATotemWithThatStillBesideIt() {
        cave();
        c.leg(Trip.Leg.IN);
        c.tick(60);
        c.monster(EntityType.HOGLIN, 5, 10.5, FLOOR, 8.5, false);
        c.health = 3;
        c.totem();
        c.tick(4);
        assertEquals(1, c.outs.size(), c.doing());
    }

    /** It doesn't get better while it is gone, so it doesn't come back to that by itself. */
    @Test void leavesForGoodWithLittleHealthBesideOneAlsoRightAfterALogin() {
        cave();
        c.leg(Trip.Leg.IN);
        c.health = 6;
        c.joinAgain();
        c.monster(EntityType.HOGLIN, 5, 12.5, FLOOR, 8.5, false);
        c.tick(5);
        assertEquals(List.of(0), c.outs, c.warning() + c.doing());
        assertTrue(c.warning().contains("hoglin"), c.warning());
    }

    @Test void staysWithLittleHealthWhenNoneIsNear() {
        cave();
        c.leg(Trip.Leg.IN);
        c.health = 6; // the login tells that, it isn't a hit
        CACHE.getPlayerCache().getThePlayer().setHealth(6f);
        c.joinAgain();
        c.monster(EntityType.HOGLIN, 5, 60.5, FLOOR, 8.5, false);
        c.tick(60);
        assertEquals(List.of(), c.outs, c.warning());
    }

    @Test void leavesTheAirNearOneWhenItCameBackWithLittleHealth() {
        glides(0.2);
        c.health = 6;
        c.joinAgain();
        for (int i = 0; i < 60; i++) {
            c.at(8.5, FLOOR + 6, 8.5);
            c.tick(1);
        }
        int before = c.outs.size();
        assertEquals(0, before, c.warning());
        piglin(5, 10.5, FLOOR + 5, 8.5, "golden_sword");
        for (int i = 0; i < 12; i++) {
            c.at(8.5, FLOOR + 6, 8.5);
            c.tick(1);
        }
        assertEquals(1, c.outs.size(), c.warning());
        assertTrue(c.warning().contains("piglin"), c.warning());
    }

    private void threeBeside() {
        piglin(5, 8.5, FLOOR, 6.3, "golden_sword");
        piglin(6, 9.6, FLOOR, 6.2, "golden_sword");
        piglin(7, 8.5, FLOOR, 10.6, "golden_sword");
    }

    /** They stand there when it comes through, and nothing has hit it yet. */
    @Test void closesItselfInWithThreeBesideItInTheFirstTick() {
        cave();
        threeBeside();
        c.leg(Trip.Leg.GOING);
        c.joinAgain();
        threeBeside();
        for (int i = 0; i < 20 && !c.doing().contains("Closing"); i++) {
            c.tick(1);
            assertEquals(List.of(), c.outs, c.warning());
        }
        assertTrue(c.doing().contains("Closing"), c.doing());
    }

    /** One hit pushes it out of the portal, and the walls are what helps against the next one. */
    @Test void stepsBackIntoThePortalWhenAHitPushesItOut() {
        cave();
        threeBeside();
        assertTrue(until(60, () -> c.doing().contains("Closing")), c.doing() + c.outs);
        c.at(8.5, FLOOR, 7.4);
        for (int i = 0; i < 10; i++) {
            c.fly.ground().count();
            c.fly.ground().tick(false);
        }
        assertTrue(c.fly.ground().closes(), c.doing() + c.outs);
        assertTrue(c.doing().contains("Back into the portal"), c.doing());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** Two hits come within a second, and the four blocks take two. After one it is still well enough for coming back. */
    @Test void leavesForFiveMinutesAfterTheFirstHitWhenSeveralStandThere() {
        cave();
        threeBeside();
        assertTrue(until(60, () -> c.doing().contains("Closing")), c.doing() + c.outs);
        c.health = 12;
        assertTrue(until(4, () -> !c.outs.isEmpty()), c.doing());
        assertEquals(List.of(5), c.outs, c.warning());
    }

    /** The fake client puts nothing itself. */
    private void walled() {
        assertTrue(until(60, () -> c.doing().contains("Closing")), c.doing() + c.outs);
        for (Cell w : ((Nook) FakeClient.get(c.fly.ground(), "nook")).walls()) c.block(w.x(), w.y(), w.z(), "netherrack");
    }

    /** They have the only two steps there are, so it waits in the portal alone, and closes the step in when one goes. */
    @Test void waitsInThePortalAloneAndOpensItWhenOneSideIsFree() {
        cave();
        threeBeside();
        walled();
        assertTrue(until(100, () -> c.fly.ground().closed()), c.doing() + c.outs);
        Nook alone = (Nook) FakeClient.get(c.fly.ground(), "nook");
        assertTrue(alone.shell(c.fly.ground()), alone.walls().toString());
        c.tick(100);
        assertEquals(List.of(), c.outs, c.warning());
        assertTrue(alone.closed(c.fly.ground()), c.doing());
        assertTrue(until(700, () -> !c.outs.isEmpty()), c.doing());
        assertEquals(List.of(5), c.outs, c.warning());
    }

    @Test void closesTheStepInBeforeItOpensThePortal() {
        cave();
        threeBeside();
        walled();
        assertTrue(until(100, () -> c.fly.ground().closed()), c.doing() + c.outs);
        piglin(7, 20.5, FLOOR, 8.5, "golden_sword"); // that side is free now
        Nook alone = (Nook) FakeClient.get(c.fly.ground(), "nook");
        assertTrue(until(100, () -> FakeClient.get(c.fly.ground(), "nook") != alone), c.doing() + c.outs);
        assertFalse(c.doing().contains("Opening"), c.doing());
        walled();
        assertTrue(until(100, () -> c.doing().contains("Opening")), c.doing() + c.outs);
        Nook now = (Nook) FakeClient.get(c.fly.ground(), "nook");
        assertFalse(now.shell(c.fly.ground()));
        assertTrue(now.closed(c.fly.ground()), now.walls().toString());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** Another one can walk to where the walls of the step belong. The block in between is still there then. */
    @Test void staysInTheClosedPortalWhenTheStepCannotBeClosed() {
        cave();
        threeBeside();
        walled();
        assertTrue(until(100, () -> c.fly.ground().closed()), c.doing() + c.outs);
        piglin(7, 20.5, FLOOR, 8.5, "golden_sword");
        Nook alone = (Nook) FakeClient.get(c.fly.ground(), "nook");
        assertTrue(until(100, () -> FakeClient.get(c.fly.ground(), "nook") != alone), c.doing() + c.outs);
        assertTrue(until(1000, () -> FakeClient.get(c.fly.ground(), "nook") == alone), c.doing() + c.outs); // the fake client puts none
        assertTrue(alone.closed(c.fly.ground()), c.doing());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** Trying the step again and again counts as well, or the trip gives up for good before that. */
    @Test void leavesForFiveMinutesWhenTheStepNeverGetsClosed() {
        cave();
        threeBeside();
        walled();
        assertTrue(until(100, () -> c.fly.ground().closed()), c.doing() + c.outs);
        piglin(7, 20.5, FLOOR, 8.5, "golden_sword");
        assertTrue(until(700, () -> !c.outs.isEmpty()), c.doing());
        assertEquals(List.of(5), c.outs, c.warning());
    }

    @Test void staysInTheClosedPortalWhenOneStepsInFrontOfIt() {
        cave();
        threeBeside();
        walled();
        assertTrue(until(100, () -> c.fly.ground().closed()), c.doing() + c.outs);
        piglin(7, 20.5, FLOOR, 8.5, "golden_sword");
        Nook alone = (Nook) FakeClient.get(c.fly.ground(), "nook");
        assertTrue(until(100, () -> FakeClient.get(c.fly.ground(), "nook") != alone), c.doing() + c.outs);
        Cell front = ((Nook) FakeClient.get(c.fly.ground(), "nook")).front();
        piglin(7, front.x() + 0.5, FLOOR, front.z() + 0.5, "golden_sword");
        c.tick(2);
        assertSame(alone, FakeClient.get(c.fly.ground(), "nook"), c.doing());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** With good health it may look again once they have calmed down. */
    @Test void comesBackByItselfWhenItCouldNotCloseItselfInWithGoodHealth() {
        cave();
        for (int slot = 9; slot < 45; slot++) if (slot == 30) c.put(slot, "stone_sword", 1); // nothing to build with
        c.put(20, "obsidian", 14);
        threeBeside();
        until(400, () -> !c.outs.isEmpty());
        assertEquals(List.of(5), c.outs, c.warning() + c.doing());
    }
}
