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
import java.util.ArrayList;
import java.util.List;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** A tunnel out of a closed place, and a large cave with piglins behind it. */
class TunnelMobsTest {
    private static final int FLOOR = FakeClient.FLOOR, END = 26;
    private static final Cell BESIDE = new Cell(8, FLOOR, 7);
    @TempDir Path folder;
    private FakeClient c;

    @BeforeEach void start() {
        c = new FakeClient(folder);
        c.pack();
        FakeClient.set(com.zenith.Globals.BOT, "pose", org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.Pose.STANDING); // another test may have left it lying
        c.tick(60);
        c.fly.beginTrip(40_000, 0);
        c.settle();
        c.tick(50);
        int rack = BlockRegistry.NETHERRACK.minStateId();
        c.world(true, 4, (x, y, z) -> rack);
        air(6, 11, 6, 10, 5);
        c.portal();
        air(12, END - 1, 7, 7, 2);
        air(END, 60, -6, 24, 16);
        c.leg(Trip.Leg.IN);
        c.saved().beside = BESIDE;
        c.saved().digging = true;
    }

    @AfterEach void end() { c.end(); }

    private void air(int x1, int x2, int z1, int z2, int high) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) for (int y = FLOOR; y < FLOOR + high; y++) c.block(x, y, z, "air");
    }

    private void shooters(int many) {
        for (int i = 0; i < many; i++) {
            c.monster(EntityType.PIGLIN, 5 + i, END + 8.5 + i, FLOOR, 7.5, false);
            ((EntityLiving) CACHE.getEntityCache().get(5 + i)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get("crossbow").id(), 1));
        }
    }

    private void digs() {
        c.at(END - 1.5, FLOOR, 7.5);
        var way = new ArrayList<Cell>();
        for (int x = END - 2; x <= END; x++) way.add(new Cell(x, FLOOR, 7));
        c.fly.ground().tunnel(new Hollow.Way(way, 2, 4));
    }

    private void ground(int ticks) {
        for (int i = 0; i < ticks && c.outs.isEmpty(); i++) {
            c.fly.ground().count();
            c.fly.ground().tick(false);
        }
    }

    private Nook nook() { return (Nook) FakeClient.get(c.fly.ground(), "nook"); }

    private void walled() { for (Cell w : nook().walls()) c.block(w.x(), w.y(), w.z(), "netherrack"); }

    private String foes() {
        try {
            var m = GroundWork.class.getDeclaredMethod("foes");
            m.setAccessible(true);
            return String.valueOf(m.invoke(c.fly.ground()));
        } catch (ReflectiveOperationException e) { return e.toString(); }
    }

    private void noBlocks() {
        for (int slot = 9; slot <= Bag.OFFHAND; slot++) if (Bag.item(slot) != null && GroundWork.filler(Bag.item(slot)) || Bag.item(slot) != null && Bag.item(slot).getId() == ItemRegistry.REGISTRY.get("obsidian").id()) c.put(slot, "obsidian", 0);
        c.put(30, "stone_sword", 1);
        c.put(20, "obsidian", 14);
    }

    @Test void closesTheTunnelInInsteadOfLeavingForGood() {
        digs();
        shooters(2);
        ground(30);
        assertEquals(List.of(), c.outs, c.warning());
        assertNotNull(nook(), c.doing());
        // In front and behind, and nothing else is open there.
        assertEquals(2, nook().walls().size(), nook().walls().toString());
        walled();
        ground(30);
        assertEquals(List.of(), c.outs, c.warning());
        assertEquals(Trip.Work.FAILED, c.fly.ground().work(), c.doing()); // so the trip looks for another way
        assertTrue(c.saved().trapped && c.saved().digging); // and doesn't just walk out again
    }

    /** Out of the tunnel already, with nothing around it. */
    @Test void closesItselfInInTheOpenAsWell() {
        digs();
        c.at(END + 2.5, FLOOR, 7.5);
        shooters(2);
        ground(30);
        assertEquals(List.of(), c.outs, c.warning());
        assertEquals(4, nook().walls().size(), nook().walls().toString());
    }

    /** One step down from where the tunnel comes from, they look in over the wall there. */
    @Test void closesTheStepAboveItAsWell() {
        digs();
        c.block(END - 1, FLOOR - 1, 7, "air");
        c.block(END, FLOOR - 1, 7, "air");
        c.at(END - 0.5, FLOOR - 1, 7.5);
        shooters(2);
        ground(30);
        assertEquals(List.of(), c.outs, c.warning());
        assertNotNull(nook(), () -> c.doing() + " ground " + com.zenith.Globals.BOT.isOnGround() + " at " + com.zenith.Globals.BOT.getX() + " " + com.zenith.Globals.BOT.getY() + " " + c.warning() + " eye " + com.zenith.Globals.BOT.getEyeY() + " foes " + foes() + " mobs " + CACHE.getEntityCache().getEntities().size() + " all " + FakeClient.get(c.fly.ground(), "landing") + FakeClient.get(c.fly.ground(), "burrows"));
        assertTrue(nook().walls().contains(new Cell(END - 2, FLOOR + 1, 7)), nook().walls().toString());
    }

    /** Through the tunnel, and it says that it can't take off there. That counted as flying already. */
    @Test void closesItselfInWhereItCouldNotTakeOff() {
        c.leg(Trip.Leg.FLY);
        c.saved().digging = false;
        c.at(END + 2.5, FLOOR, 7.5);
        c.monster(EntityType.PIGLIN_BRUTE, 5, END + 9.5, FLOOR, 7.5, false);
        ground(30);
        assertEquals(List.of(), c.outs, c.warning());
        assertNotNull(nook(), c.doing());
        assertTrue(c.saved().trapped && c.saved().digging);
        walled();
        // That tunnel is a new one, and nothing stands at the end of it.
        c.fly.ground().tunnel(new Hollow.Way(List.of(new Cell(END + 2, FLOOR, 7), new Cell(END + 2, FLOOR - 1, 8), new Cell(END + 2, FLOOR - 2, 9)), 2, 6));
        ground(25);
        assertNotEquals(Trip.Work.FAILED, c.fly.ground().work(), c.doing());
    }

    /** One alone isn't too many, but it only ever shoots, and there is nothing to hit back at. */
    @Test void closesItselfInWhenASingleOneShootsAtIt() {
        digs();
        shooters(1);
        ground(20);
        assertNull(nook(), c.doing());
        CACHE.getPlayerCache().getThePlayer().setHealth(17f);
        ground(5);
        assertEquals(List.of(), c.outs, c.warning());
        assertNotNull(nook(), c.doing());
    }

    private void skeletons(int many) {
        for (int i = 0; i < many; i++) {
            c.monster(EntityType.SKELETON, 5 + i, END + 8.5 + i, FLOOR, 7.5, false);
            ((EntityLiving) CACHE.getEntityCache().get(5 + i)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get("bow").id(), 1));
        }
    }

    /** Four blocks take longer than the next arrow. One skeleton took it from 20 health to 0 like that. */
    @Test void leavesAtTheFirstArrowWhenThatTakesManyBlocks() {
        digs();
        c.at(END + 2.5, FLOOR, 7.5); // in the open
        skeletons(1);
        c.hit(5, 4);
        ground(5);
        assertNull(nook(), c.doing());
        assertEquals(List.of(5), c.outs, c.warning());
    }

    /** They only see it so far, and the portal is two steps away. On the server it left, and they stood beside it each time it came back. */
    @Test void goesIntoThePortalFromTwoArchersBeforeTheyHitIt() {
        c.saved().digging = false;
        c.at(8.5, FLOOR, 7.5);
        for (int i = 0; i < 2; i++) {
            c.monster(EntityType.SKELETON, 5 + i, 11.5, FLOOR, 6.5 + i, false);
            ((EntityLiving) CACHE.getEntityCache().get(5 + i)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get("bow").id(), 1));
        }
        c.fly.ground().linger("Looking round first");
        ground(20);
        assertEquals(List.of(), c.outs, c.warning());
        assertTrue(c.doing().contains("into the portal") || c.doing().contains("Closing the portal"), c.doing());
    }

    /** On the server the wall behind it came first, and the skeleton went on shooting until the one toward it stood. */
    @Test void putsTheWallTowardTheArcherFirst() {
        digs();
        skeletons(1);
        c.hit(5, 3);
        ground(3);
        assertEquals(END - 1, nook().walls().getFirst().x(), nook().walls().toString());
    }

    /** The second arrow comes before the wall stands. */
    @Test void leavesAtTheSecondArrowWhileItClosesItselfIn() {
        digs();
        skeletons(1);
        c.hit(5, 3);
        ground(5);
        assertNotNull(nook(), c.doing());
        assertEquals(List.of(), c.outs, c.warning());
        c.hit(5, 3);
        ground(2);
        assertEquals(List.of(5), c.outs, c.doing());
    }

    /** The server doesn't take one of the blocks. It doesn't try again and again while it is shot at. */
    @Test void doesNotTryAgainUnderFire() {
        digs();
        skeletons(1);
        c.hit(5, 3);
        ground(3);
        var first = FakeClient.get(c.fly.ground(), "walls");
        assertNotNull(first);
        FakeClient.set(first, "done", true); // and nothing stands there
        ground(3);
        assertEquals(List.of(5), c.outs, c.doing());
    }

    /** The portal is only a few steps away, and takes it out of there. */
    @Test void goesIntoThePortalFromASingleArcher() {
        c.saved().digging = false;
        c.at(8.5, FLOOR, 7.5);
        c.monster(EntityType.SKELETON, 5, 11.5, FLOOR, 9.5, false);
        c.fly.ground().linger("Looking round first");
        ground(20);
        c.hit(5, 3);
        ground(5);
        assertEquals(List.of(), c.outs, c.warning());
        assertTrue(c.doing().contains("into the portal") || c.doing().contains("Closing the portal"), c.doing());
    }

    @Test void closesItselfInAfterALoginInTheTunnel() {
        shooters(3);
        c.at(END - 1.5, FLOOR, 7.5);
        c.joinAgain();
        shooters(3);
        for (int i = 0; i < 60 && nook() == null; i++) {
            c.tick(1);
            assertEquals(List.of(), c.outs, c.warning());
        }
        assertNotNull(nook(), c.doing());
    }

    /** Without blocks it can't. With good health it comes back twice, and then it stays out. */
    @Test void leavesForFiveMinutesWhenItCannotCloseItselfIn() {
        noBlocks();
        for (int i = 0; i < 3; i++) {
            digs();
            shooters(2);
            c.outs.clear();
            c.joinAgain();
            c.know(true);
            digs();
            shooters(2);
            ground(40);
            assertEquals(List.of(i < 2 ? 5 : 0), c.outs, i + c.warning());
        }
    }

    /** With little health beside some it stays out as ever. */
    @Test void staysOutWithLittleHealth() {
        noBlocks();
        digs();
        shooters(2);
        c.health = 9;
        CACHE.getPlayerCache().getThePlayer().setHealth(9f);
        ground(40);
        assertEquals(List.of(0), c.outs, c.warning());
    }

    /** Beside the portal after the first try has failed, with two of them in the room. For that moment it isn't digging. */
    private void looksRound() { looksRound(8.5, 7.5, 11.5, 9.5); }
    private void looksRound(double x, double z, double theirX, double theirZ) {
        c.saved().digging = false;
        c.at(x, FLOOR, z);
        for (int i = 0; i < 2; i++) {
            c.monster(EntityType.PIGLIN, 5 + i, theirX, FLOOR, theirZ + i, false);
            ((EntityLiving) CACHE.getEntityCache().get(5 + i)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get("crossbow").id(), 1));
        }
        c.fly.ground().linger("Looking round first");
    }

    /**
     * Two steps from the portal it came through it goes back in there, and closes that. On the server it closed itself in out
     * there, with its own wall between it and the portal, and that was the end of all three trips.
     */
    private void backThroughThePortal() {
        looksRound();
        backThrough();
    }
    private void backThrough() {
        ground(30);
        assertEquals(List.of(), c.outs, c.warning());
        assertTrue(c.doing().contains("Back into the portal"), c.doing());
        assertEquals(4, nook().walls().size(), nook().walls().toString()); // as in the portal itself, and nothing out here
        c.at(8.5, FLOOR, 8.5);
        ground(3);
        assertTrue(c.doing().contains("Closing the portal"), c.doing());
        walled();
        ground(60);
        assertTrue(c.fly.ground().closed(), c.doing());
        assertEquals(List.of(), c.outs, c.warning());
        // The portal takes it along. What is on the other side leads back to them, so it goes on to another place.
        c.world(false);
        c.portal();
        c.settle();
        c.tick(100);
        assertEquals(Trip.Leg.GOING, c.saved().leg);
        assertEquals(1, c.saved().badArrivals);
        assertFalse(c.saved().spoiledHere.isEmpty());
        assertEquals(List.of(), c.outs, c.warning());
        assertNull(c.saved().stopped);
    }

    @Test void goesBackThroughThePortalWhileItLooksRoundBesideIt() { backThroughThePortal(); }

    /** The second hit of a sword comes a second after the first, and with what is left then it stays out for good. */
    @Test void leavesForFiveMinutesAfterTheFirstHitOnTheWayIn() {
        looksRound(6.5, 7.5, 11.5, 6.5);
        ground(20);
        assertTrue(c.doing().contains("Back into the portal"), c.doing());
        c.monster(EntityType.PIGLIN, 9, 6.5, FLOOR, 10.4, false); // only this one is beside it
        c.health = 12;
        CACHE.getPlayerCache().getThePlayer().setHealth(12f);
        ground(4);
        assertEquals(List.of(5), c.outs, c.doing() + c.warning());
    }

    /** A tunnel often begins beside the frame, and from there the portal is around the corner. */
    @Test void goesBackThroughThePortalAroundItsFrame() {
        looksRound(11.5, 7.5, 6.5, 6.3);
        backThrough();
    }

    /** An arrow pushes it a block aside, and from there the frame is in between. On the server it ran against that for six seconds. */
    @Test void findsTheWayIntoThePortalAgainWhenItIsPushedOffIt() {
        looksRound(11.5, 7.5, 6.5, 6.3);
        ground(20);
        assertTrue(c.doing().contains("Back into the portal"), c.doing());
        c.at(11.5, FLOOR, 8.6);
        ground(5);
        assertTrue(c.doing().contains("Back into the portal"), c.doing());
        var way = (dev.chxis.zenithpilot.ground.Tunnel) FakeClient.get(c.fly.ground(), "toPortal");
        assertEquals(dev.chxis.zenithpilot.ground.Tunnel.State.WORKING, way.state(), way.why());
    }

    /** That takes four blocks. */
    @Test void goesBackThroughThePortalWithFewBlocks() {
        c.put(30, "netherrack", 5);
        c.put(20, "obsidian", 64);
        backThroughThePortal();
    }

    /** Around a corner it can't go straight back. Then its own wall goes first. */
    @Test void getsBackThroughItsOwnWall() {
        digs();
        shooters(2);
        ground(30);
        walled();
        ground(5);
        assertTrue(c.fly.ground().closed(), c.doing());
        c.fly.ground().back(BESIDE);
        ground(20);
        assertNotNull(FakeClient.get(c.fly.ground(), "tunnel"), c.doing());
        assertNotEquals(Trip.Work.FAILED, c.fly.ground().work(), c.doing());
        assertTrue(c.doing().contains("Going back through the portal"), c.doing());
    }

    /** Obsidian is used when there is nothing else, as long as enough for the portals is left. */
    @Test void goesBackThroughThePortalWithObsidianOnly() {
        noBlocks();
        c.put(20, "obsidian", 64);
        backThroughThePortal();
    }

    /** Without any block for that it leaves twice for a while, and then it stays out. */
    @Test void leavesTwiceWithNoBlocksToSpare() {
        noBlocks();
        for (int i = 0; i < 3; i++) {
            looksRound();
            c.outs.clear();
            c.joinAgain();
            c.know(true);
            looksRound();
            ground(40);
            assertEquals(List.of(i < 2 ? 5 : 0), c.outs, i + c.warning());
            assertNull(nook(), c.doing());
        }
    }

    /** That it closed itself in on the way back counted as not getting back, and the trip was over. */
    @Test void goesOnBackAfterClosingInOnTheWay() {
        digs();
        c.fly.ground().comeBack(BESIDE);
        shooters(2);
        ground(3);
        assertNotNull(nook(), c.doing());
        walled();
        ground(40);
        assertNotEquals(Trip.Work.FAILED, c.fly.ground().work(), c.doing());
        assertTrue(c.doing().contains("Going back to the portal"), c.doing());
    }

    /** In a jump it took the air for the place to begin from, and after landing there was no way to that. */
    @Test void looksForTheWayBackOnlyOnceItHasLanded() {
        digs();
        c.at(END - 1.5, FLOOR + 1.1, 7.5);
        FakeClient.set(com.zenith.Globals.BOT, "onGround", false);
        c.fly.ground().comeBack(BESIDE);
        ground(2);
        c.at(END - 1.5, FLOOR, 7.5);
        ground(40);
        assertNotEquals(Trip.Work.FAILED, c.fly.ground().work(), c.doing());
        assertNotNull(FakeClient.get(c.fly.ground(), "tunnel"), c.doing());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** From where the next tunnel has led it, the first walls are further off, and they counted as rock. */
    @Test void knowsTheWayBackThroughItsFirstWalls() {
        digs();
        shooters(2);
        ground(30);
        walled();
        c.at(END + 1.5, FLOOR, 7.5);
        c.fly.ground().comeBack(BESIDE);
        assertNotNull(FakeClient.get(c.fly.ground(), "tunnel"));
    }

    /** In the series it stood closed in like this and didn't know the way back to the portal any more. */
    @Test void knowsTheWayBackThroughItsOwnWall() {
        c.at(END - 1.5, FLOOR, 7.5);
        for (int x : new int[]{END - 3, END - 1}) c.block(x, FLOOR + 1, 7, "netherrack");
        c.fly.ground().comeBack(BESIDE);
        assertNotNull(FakeClient.get(c.fly.ground(), "tunnel"));
        ground(5);
        assertNotEquals(Trip.Work.FAILED, c.fly.ground().work(), c.doing());
    }
}
