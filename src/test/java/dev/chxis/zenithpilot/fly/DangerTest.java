package dev.chxis.zenithpilot.fly;

import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Choice;
import com.zenith.mc.block.BlockRegistry;
import dev.chxis.zenithpilot.trip.Trip;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.BooleanEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundInteractPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

import static com.zenith.Globals.BOT;

/** What can kill the account on the ground during a trip. */
class DangerTest {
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
        assertTrue(c.fly.ground().busy(), "it takes a moment until the connection is closed");
        c.joinAgain();
        c.tick(60);
        assertEquals(List.of(5), c.outs, c.doing());
        assertFalse(c.fly.ground().busy(), "it takes off: " + c.doing());
    }

    private List<Integer> hits() {
        return c.sent.stream().filter(p -> p instanceof ServerboundInteractPacket).map(p -> ((ServerboundInteractPacket) p).getEntityId()).toList();
    }

    /** In a low hollow of the nether, on its way through the rock to a wide place. */
    private void digs() {
        c.world(true, 3, (x, y, z) -> BlockRegistry.NETHERRACK.minStateId());
        int up = FakeClient.FLOOR;
        for (int x = 5; x <= 11; x++) for (int y = up; y < up + 4; y++) for (int z = 5; z <= 20; z++) c.block(x, y, z, "air");
        for (int x = 16; x < 64; x++) for (int y = up - 10; y < up + 15; y++) for (int z = -4; z <= 20; z++) c.block(x, y, z, "air");
        c.portal();
        c.put(31, "netherite_sword", 1);
        c.leg(Trip.Leg.IN);
        for (int i = 0; i < 100 && !c.doing().contains("Digging to where"); i++) {
            c.tick(2);
            c.settle();
            // Out of the portal to where the tunnel begins. Nothing moves by itself here.
            if (c.doing().contains("Stepping out") && FakeClient.get(FakeClient.get(c.fly.ground(), "order"), "at") instanceof Cell to) c.at(to.middleX(), up, to.middleZ());
        }
        assertTrue(c.doing().contains("Digging to where"), c.doing());
        c.sent.clear();
    }

    @Test void stopsDiggingWhenAMonsterComes() {
        digs();
        c.monster(EntityType.ZOMBIE, 5, 8.5, FakeClient.FLOOR, 20.5, false);
        c.tick(5);
        assertFalse(c.doing().contains("Digging"), c.doing());
        for (int i = 0; i < 400 && !c.doing().contains("Going back"); i++) c.tick(1);
        assertEquals(List.of(), c.outs, c.doing());
        assertTrue(c.doing().contains("Going back"), "the portal is still beside it: " + c.doing());
    }

    @Test void hitsBackInTheMiddleOfDigging() {
        digs();
        c.monster(EntityType.ZOMBIE, 5, 8.5, FakeClient.FLOOR, 10.5, false);
        c.tick(60);
        assertEquals(List.of(), c.outs, c.doing());
        assertTrue(hits().size() >= 2 && hits().stream().allMatch(i -> i == 5), hits() + c.doing());
        CACHE.getEntityCache().getEntities().remove(5);
        c.tick(100);
        assertEquals(List.of(), c.outs, c.doing());
        assertFalse(c.doing().contains("Fighting"), c.doing());
        assertTrue(c.doing().contains("Digging") || c.doing().contains("Going back"), c.doing());
    }

    /** Whoever starts it again finds it beside the rock, with the way it wanted to dig forgotten. */
    @Test void goesToThePortalFromTwoEndermenAndGoesOnLater() {
        digs();
        for (int i = 5; i < 7; i++) c.monster(EntityType.ENDERMAN, i, 8.5 + (i - 5), FakeClient.FLOOR, 13.5, true);
        c.tick(3);
        // The portal is close by, and it goes back in there.
        assertEquals(List.of(), c.outs, c.doing());
        assertTrue(c.warning().contains("2 angry endermen are near"), c.warning());
        assertTrue(c.doing().contains("the portal"), c.doing());
        CACHE.getEntityCache().getEntities().clear();
        c.outs.clear();
        c.joinAgain();
        for (int i = 0; i < 300; i++) {
            c.tick(3);
            c.settle();
        }
        assertEquals(List.of(), c.outs, c.doing() + c.warning());
        assertTrue(c.doing().contains("Digging") || c.doing().contains("Going back"), c.doing());
        assertTrue(c.saved().hollows <= 1, "one way back at most for that: " + c.saved().hollows);
    }

    /** Where it stands there is no land, as far as the server has told. */
    private void nothingLoads() { CACHE.getChunkCache().getCache().clear(); }

    /** Slow land alone changes nothing, also with little health from before or right after a login. */
    @Test void slowLandIsNoReasonToLeave() {
        c.health = 7;
        c.tick(1);
        nothingLoads();
        c.tick(2000);
        assertEquals(List.of(), c.outs, c.warning());
        c.health = 20;
        c.joinAgain();
        nothingLoads();
        c.tick(5);
        c.health = 7;
        c.tick(2000);
        assertEquals(List.of(), c.outs, c.warning());
    }

    @Test void looksAtItsHealthWhileItsOwnLandIsMissing() {
        nothingLoads();
        c.tick(20);
        c.health = 15;
        c.tick(1000);
        assertEquals(List.of(), c.outs, "in the overworld only at the limit: " + c.warning());
        c.health = 7;
        c.tick(3);
        assertEquals(List.of(0), c.outs, c.warning());
        assertTrue(c.warning().contains("health was 7"), c.warning());
    }

    @Test void leavesTheNetherWhenItIsHitWhereNothingLoads() {
        across();
        nothingLoads();
        c.tick(1000);
        assertEquals(List.of(), c.outs, "nothing hits it: " + c.warning());
        c.joinAgain();
        nothingLoads();
        c.tick(100);
        c.health = 15;
        c.tick(400);
        assertEquals(List.of(), c.outs, c.warning());
        c.tick(120);
        assertEquals(List.of(2), c.outs, c.warning());
    }

    @Test void looksAtTotemsWhileItsOwnLandIsMissing() throws InterruptedException {
        across();
        nothingLoads();
        c.tick(50);
        for (int i = 0; i < 2; i++) {
            c.totem();
            c.tick(5);
        }
        Thread.sleep(700); // what is left is only counted then
        c.tick(3);
        assertEquals(List.of(0), c.outs, c.warning());
    }

    /** On the ground of the nether, at the second portal. */
    private void second() {
        c.world(true);
        c.leg(Trip.Leg.LAST);
        c.saved().x = c.saved().z = 64;
        c.tick(60);
        assertTrue(c.doing().contains("Building a portal"), c.doing());
        c.monster(EntityType.GHAST, 8.5, FakeClient.FLOOR + 12, 45);
        c.tick(20);
        assertTrue(c.doing().contains("Building a portal"), "it hasn't shot yet: " + c.doing());
    }

    @Test void givesAPlaceOnTheGroundUpWhenAGhastShootsAtIt() {
        second();
        c.health = 14;
        c.tick(3);
        assertEquals(List.of(), c.outs, c.warning());
        assertFalse(c.doing().contains("Building a portal"), c.doing());
        assertTrue(c.saved().failed > 0, "it looks somewhere else");
    }

    /** With all of the frame there it is through sooner than it is somewhere else. */
    @Test void finishesAPortalOnTheGroundThatIsNearlyDone() {
        second();
        var frame = (dev.chxis.zenithpilot.ground.Frame) FakeClient.get(FakeClient.get(c.fly.ground(), "order"), "frame");
        for (int i = 0; i < 4; i++) for (int j = 0; j < 5; j++) if ((i == 0 || i == 3) != (j == 0 || j == 4)) c.block(frame.cell(i, j).x(), frame.cell(i, j).y(), frame.cell(i, j).z(), "obsidian");
        c.health = 14;
        c.tick(3);
        assertEquals(List.of(), c.outs, c.warning());
        assertEquals(0, c.saved().failed, c.doing());
    }

    @Test void hitsBackAtAnAngryEnderman() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.ENDERMAN, 5, 8.5, FakeClient.FLOOR, 11, true);
        c.tick(100);
        assertEquals(List.of(), c.outs, c.doing());
        assertTrue(hits().size() >= 3 && hits().size() <= 8, "each with its full force: " + hits());
        assertTrue(hits().stream().allMatch(i -> i == 5));
    }

    @Test void throwsACreeperBack() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.CREEPER, 5, 8.5, FakeClient.FLOOR, 11, false);
        c.tick(60);
        assertEquals(List.of(), c.outs, c.doing());
        assertTrue(hits().size() >= 2, hits().toString());
    }

    @Test void leavesAChargedCreeper() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.CREEPER, 5, 8.5, FakeClient.FLOOR, 13, false);
        CACHE.getEntityCache().get(5).getMetadata().put(17, new BooleanEntityMetadata(17, MetadataTypes.BOOLEAN, true));
        c.tick(3);
        assertEquals(List.of(5), c.outs, c.doing());
        assertEquals(List.of(), hits());
    }

    /** The server tells a moment later that they are after it, and by then it had left. */
    @Test void hitsHoglinsAndPiglinsBeforeTheServerSaysTheyAreAngry() {
        for (var type : new EntityType[]{EntityType.HOGLIN, EntityType.PIGLIN}) {
            c.sent.clear();
            c.put(31, "netherite_sword", 1);
            c.monster(type, 5, 8.5, FakeClient.FLOOR, 60, false);
            c.tick(20); // forgets how long it couldn't hit the one before
            c.monster(type, 5, 8.5, FakeClient.FLOOR, 11, false);
            c.tick(90);
            assertEquals(List.of(), c.outs, c.doing());
            // A hoglin is lower than the eyes, and here the head never turns.
            assertTrue(type == EntityType.HOGLIN ? c.doing().endsWith("Fighting off a monster") : hits().size() >= 2, type + " " + hits() + c.doing());
        }
    }

    @Test void doesNotHitACalmPiglinWithGoldOn() {
        c.put(31, "netherite_sword", 1);
        c.put(8, "golden_boots", 1);
        c.monster(EntityType.PIGLIN, 5, 8.5, FakeClient.FLOOR, 11, false);
        c.tick(60);
        assertEquals(List.of(), hits());
        assertEquals(List.of(), c.outs, "and that is no reason to leave: " + c.doing());
        c.monster(EntityType.PIGLIN, 5, 8.5, FakeClient.FLOOR, 11, true);
        c.outs.clear();
        c.joinAgain();
        c.tick(100);
        assertFalse(hits().isEmpty(), c.doing());
    }

    /** The server sends where it is ten times a second, and it glides there on the screen. Grim counted 3.1 blocks to where it was then. */
    @Test void hitsWhereSomeoneWouldSeeIt() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.ZOMBIE, 5, 8.5, FakeClient.FLOOR, 12.2, false);
        c.tick(1);
        CACHE.getEntityCache().get(5).lerpTo(8.5, FakeClient.FLOOR, 11.2, 0, 0, 3);
        c.tick(60);
        assertEquals(List.of(), hits());
    }

    @Test void leavesWithTheSettingOff() {
        c.config.fightMonsters = false;
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.WITHER_SKELETON, 5, 8.5, FakeClient.FLOOR, 13, false);
        c.tick(5);
        assertEquals(List.of(5), c.outs, c.doing());
        assertEquals(List.of(), hits());
    }

    /** Each login beside two of them costs about 5 health, and in the end it came back with 3. */
    @Test void staysOutAtOnceWithTwoAngryEndermen() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.ENDERMAN, 5, 8.5, FakeClient.FLOOR, 18, true);
        c.monster(EntityType.ENDERMAN, 6, 8.5, FakeClient.FLOOR, 22, false);
        c.tick(20);
        assertEquals(List.of(), c.outs, "one of them it fights: " + c.doing());
        c.health = 17;
        c.tick(1);
        c.monster(EntityType.ENDERMAN, 6, 8.5, FakeClient.FLOOR, 22, true);
        c.tick(5);
        assertEquals(List.of(0), c.outs, c.doing());
        String said = c.warning();
        assertTrue(said.contains("2 angry endermen are beside it") && said.contains("about 17 health") && said.contains("at once"), said);
    }

    /** The same with others that hit hard, but not with as many as it wins against. */
    @Test void staysOutAtOnceWithMoreThanItWinsAgainst() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.HOGLIN, 5, 8.5, FakeClient.FLOOR, 22, false);
        c.monster(EntityType.WITHER_SKELETON, 6, 9.5, FakeClient.FLOOR, 22, false);
        c.tick(20);
        assertEquals(List.of(), c.outs, c.doing());
        c.monster(EntityType.ENDERMAN, 7, 7.5, FakeClient.FLOOR, 22, true);
        c.tick(5);
        assertEquals(List.of(0), c.outs, c.doing());
        assertTrue(c.warning().contains("an angry enderman and a hoglin and a wither skeleton are beside it"), c.warning());
    }

    /** It is as weak when it comes back, and what is there hits it again before it has eaten. */
    @Test void doesNotComeBackToAMonsterWithLittleHealth() {
        c.health = 10;
        c.tick(3);
        c.monster(8.5, FakeClient.FLOOR, 14.5);
        c.tick(3);
        assertEquals(List.of(0), c.outs, c.doing());
        assertTrue(c.warning().contains("a monster came close, and it has about 10 health") && c.warning().contains("at once"), c.warning());
    }

    @Test void staysOutAtOnceWithAnEndermanAndAZombie() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.ENDERMAN, 5, 8.5, FakeClient.FLOOR, 18, true);
        c.monster(EntityType.ZOMBIE, 6, 9.5, FakeClient.FLOOR, 16, false);
        c.tick(5);
        assertEquals(List.of(0), c.outs, c.doing());
        assertTrue(c.warning().contains("an angry enderman and a zombie are beside it"), c.warning());
    }

    @Test void leavesTheCalmOnesAlone() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.ENDERMAN, 5, 8.5, FakeClient.FLOOR, 11, false);
        c.monster(EntityType.ZOMBIFIED_PIGLIN, 6, 9.5, FakeClient.FLOOR, 11, false);
        c.tick(100);
        assertEquals(List.of(), hits());
        assertEquals(List.of(), c.outs, c.doing());
    }

    /** A sword hits what is next to the one it is meant for as well, and that would bring all of them. */
    @Test void doesNotHitWithACalmOneBeside() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.WITHER_SKELETON, 5, 8.5, FakeClient.FLOOR, 11, false);
        c.monster(EntityType.ZOMBIFIED_PIGLIN, 6, 9.5, FakeClient.FLOOR, 11, false);
        c.tick(60);
        assertEquals(List.of(), hits());
    }

    @Test void leavesInsteadOfFightingWithTheLastTotems() {
        c.put(31, "netherite_sword", 1);
        for (int i = 24; i < 27; i++) c.put(i, "totem_of_undying", 0);
        c.monster(EntityType.ENDERMAN, 5, 8.5, FakeClient.FLOOR, 13, true);
        c.tick(5);
        assertEquals(List.of(), hits());
        assertEquals(List.of(5), c.outs, c.doing());
    }

    /** Without a trip too, or it would begin the same step again next to the monster. */
    @Test void givesAPortalUpWhenItComesBackToAMonster() {
        c.fly.stopTrip();
        c.settle();
        c.tick(5);
        assertTrue(c.fly.ground().portal(true).ok());
        c.settle();
        c.tick(60);
        c.monster(8.5, FakeClient.FLOOR, 14.5);
        c.tick(3);
        assertEquals(List.of(5), c.outs, c.doing());
        assertTrue(c.fly.ground().busy(), "it takes a moment until the connection is closed");
        c.joinAgain();
        c.tick(60);
        assertEquals(List.of(5), c.outs, c.doing());
        assertFalse(c.fly.ground().busy(), "it takes off: " + c.doing());
    }

    /** They are still there each time it comes back, so it went in and out for ever. */
    @Test void logsOutForMonstersOnlyTwiceAtOnePlace() {
        c.tick(30);
        for (int i = 0; i < 4; i++) {
            c.monster(BOT.getX(), FakeClient.FLOOR, BOT.getZ() + 2);
            c.tick(3);
            c.joinAgain();
            c.tick(3);
        }
        assertEquals(List.of(5, 5), c.outs, c.doing());
        c.health = 6;
        c.tick(5);
        assertEquals(3, c.outs.size(), "but for low health it still does");
    }

    /** The server tells the health and the ground around a moment after the way through a portal. */
    @Test void waitsForItsHealthBeforeItLeaves() {
        c.put(31, "netherite_sword", 1);
        c.joinAgain();
        c.know(false);
        CACHE.getChunkCache().getCache().clear();
        c.monster(EntityType.SPIDER, 5, 8.5, FakeClient.FLOOR, 13, false);
        c.tick(5);
        assertEquals(List.of(), c.outs, c.doing());
        assertEquals(List.of(), hits());
        c.world(false);
        c.know(true);
        c.tick(60);
        assertEquals(List.of(), c.outs, c.doing());
    }

    /** In a cave, beside the portal it came out of, with two creepers. */
    private void cave() {
        c.world(false);
        c.portal();
        c.leg(dev.chxis.zenithpilot.trip.Trip.Leg.OUT);
        for (int x = -8; x <= 24; x++) for (int z = -8; z <= 24; z++) c.block(x, FakeClient.FLOOR + 6, z, "stone");
        c.joinAgain();
        c.tick(60);
    }

    @Test void goesIntoThePortalWhenItComesBackToCreepers() {
        cave();
        c.monster(EntityType.CREEPER, 5, 8.5, FakeClient.FLOOR, 16, false);
        c.monster(EntityType.CREEPER, 6, 9.5, FakeClient.FLOOR, 16, false);
        c.tick(3);
        assertEquals(List.of(5), c.outs, c.doing());
        c.joinAgain();
        c.monster(EntityType.CREEPER, 5, 8.5, FakeClient.FLOOR, 12, false);
        c.tick(100);
        assertEquals(List.of(5), c.outs, c.doing());
        assertTrue(c.doing().contains("portal") || c.doing().contains("Going back"), c.doing());
        c.swell(5);
        c.tick(3);
        assertEquals(List.of(5, 5), c.outs, "it is about to go off: " + c.doing());
    }

    /** On its way up out of a cave it once stood on its pillar until the end of time, because of the creepers around it. */
    @Test void leavesThoseAloneThatStandFarBelow() throws ReflectiveOperationException {
        across();
        c.at(8.5, FakeClient.FLOOR + 3, 13.5);
        c.monster(EntityType.CREEPER, 5, 9.6, FakeClient.FLOOR, 13.5, false);
        c.monster(EntityType.HOGLIN, 6, 7.2, FakeClient.FLOOR, 13.5, false);
        assertEquals(0, near());
        c.monster(EntityType.SPIDER, 7, 8.5, FakeClient.FLOOR, 14.5, false);
        assertEquals(1, near(), "that one climbs");
        c.at(8.5, FakeClient.FLOOR + 2, 13.5);
        assertEquals(3, near());
    }

    private int near() throws ReflectiveOperationException {
        var m = GroundWork.class.getDeclaredMethod("foes");
        m.setAccessible(true);
        return ((List<?>) m.invoke(c.fly.ground())).size();
    }

    /** While it aimed at a block of the portal, the eyes of one far behind it were in line, and it came. */
    @Test void knowsWhenItLooksIntoTheEyesOfAnEnderman() {
        across();
        c.at(8.5, FakeClient.FLOOR, 13.5);
        c.monster(EntityType.ENDERMAN, 5, 8.5, FakeClient.FLOOR, 22.1, false);
        assertTrue(c.fly.ground().stares(0, -6.2f));
        assertTrue(c.fly.ground().stares(3.5f, -9), "it isn't that exact");
        assertFalse(c.fly.ground().stares(0, 20), "at its feet");
        assertFalse(c.fly.ground().stares(90, -6.2f));
        for (int y = 0; y < 4; y++) c.block(8, FakeClient.FLOOR + y, 18, "netherrack");
        assertFalse(c.fly.ground().stares(0, -6.2f), "behind a wall");
    }

    /** Down there it is always as dark. */
    @Test void doesNotWaitForTheMorningInACave() {
        cave();
        c.thunder();
        c.tick(5);
        assertEquals(List.of(), c.outs, c.doing());
    }

    @Test void waitsForTheMorningUnderTheOpenSky() {
        c.tick(30);
        c.thunder();
        c.tick(5);
        assertEquals(1, c.outs.size(), c.doing());
    }

    @Test void doesNotLeaveForOneSkeleton() {
        c.put(31, "netherite_sword", 1);
        c.monster(EntityType.SKELETON, 5, 8.5, FakeClient.FLOOR, 20, false);
        c.tick(40);
        assertEquals(List.of(), c.outs, c.doing());
        c.monster(EntityType.SKELETON, 6, 10.5, FakeClient.FLOOR, 20, false);
        c.tick(5);
        assertEquals(List.of(5), c.outs, "two are too many: " + c.doing());
    }

    /** Beside the portal in the nether, looking round. */
    private void across() {
        c.world(true);
        c.portal();
        c.tick(60);
        assertTrue(c.fly.inTheNether(), c.doing());
    }

    /** Nothing it did there got it any further, and it has gone back once already. That counts like every other time it leaves. */
    @Test void leavesForAWhileWhenItGoesRoundInCircles() {
        for (int i = 1; i <= 4; i++) {
            c.outs.clear();
            if (i == 1) across();
            else {
                c.joinAgain();
                c.tick(2);
            }
            var t = c.saved();
            assertNull(t.stopped);
            t.leg = Trip.Leg.IN;
            t.circled = true;
            for (int k = 0; k < 12; k++) t.steps.add(t.clock);
            for (int k = 0; k < 1500 && c.outs.isEmpty(); k++) c.tick(1);
            assertEquals(List.of(i <= 3 ? 5 : 0), c.outs, i + ": " + c.doing());
            assertEquals(i <= 3 ? null : Trip.CIRCLES, c.saved().stopped);
        }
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

    /** They leave others alone, so Danger doesn't know them. */
    @Test void leavesWhenAnEndermanHitsItWhileItBurns() {
        for (var type : new EntityType[]{EntityType.ENDERMAN, EntityType.ZOMBIFIED_PIGLIN}) {
            end();
            start();
            c.burn();
            c.monster(type, 8.5, FakeClient.FLOOR, 18.5);
            c.health = 7;
            c.tick(6);
            assertEquals(List.of(), c.outs, "that one is somewhere else");
            c.monster(type, 8.5, FakeClient.FLOOR, 10.5);
            c.tick(2);
            assertEquals(1, c.outs.size(), c.doing());
        }
    }

    @Test void leavesForAWitherAlsoAfterItHasComeBack() {
        across();
        c.monster(EntityType.WITHER, 8.5, FakeClient.FLOOR + 5, 80.5);
        c.tick(2);
        assertEquals(List.of(5), c.outs, "it sees that one");
        c.joinAgain();
        c.monster(EntityType.WITHER, 8.5, FakeClient.FLOOR - 30, 28.5);
        c.tick(50);
        assertEquals(List.of(5, 5), c.outs, "it digs through to it: " + c.doing());
    }

    /** What took it is still there when somebody has put more in the bag. */
    @Test void doesSomethingElseAfterItRanLowOnTotems() throws InterruptedException {
        across();
        for (int i = 23; i < 27; i++) c.put(i, "totem_of_undying", 0);
        c.totem();
        c.tick(1);
        Thread.sleep(700); // what is left is only counted then
        c.tick(3);
        assertEquals(List.of(0), c.outs, c.doing());
        assertTrue(c.saved().fled);
        assertNotNull(c.saved().low);
    }

    /** A carrot does nothing against fire, and wanting an apple isn't having eaten one. */
    @Test void dropsTheCarrotForAnAppleWhenItBurns() {
        across();
        c.put(36, "golden_carrot", 64);
        c.put(37, "enchanted_golden_apple", 64);
        c.put(38, "netherrack", 64);
        Bag.select(38);
        CACHE.getPlayerCache().getThePlayer().setFood(15);
        c.health = 19;
        c.tick(4);
        assertEquals(36, Bag.held(), c.doing());
        c.burn();
        c.tick(2);
        assertEquals(36, Bag.held(), "the fire is out before it matters");
        c.health = 16;
        c.tick(4);
        assertEquals(37, Bag.held(), c.doing());
        assertTrue(c.doing().endsWith("Eating"), c.doing());
        assertEquals(List.of(), c.outs);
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

    private boolean rocket() { return c.sent.stream().anyMatch(p -> p instanceof ServerboundUseItemPacket); }

    /** Too far from any shore to swim. */
    @Test void fliesOutOfLavaAlsoWhileItBuilds() {
        c.world(true);
        for (int x = -40; x < 56; x++) for (int z = -40; z < 56; z++) for (int y = 50; y < FakeClient.FLOOR; y++) c.block(x, y, z, "lava");
        c.at(8.5, 60, 8.5);
        c.lava();
        c.glide(true);
        c.tick(60);
        assertTrue(c.doing().contains("nether blocks to go"), "it flies: " + c.doing());
        assertTrue(rocket(), c.doing());
        assertFalse(c.fly.ground().busy(), "and stays with that");
        assertEquals(List.of(), c.outs);
    }

    @Test void swimsWhenTheShoreIsNear() {
        c.world(true);
        for (int x = 7; x < 11; x++) for (int z = 7; z < 11; z++) for (int y = 60; y < FakeClient.FLOOR; y++) c.block(x, y, z, "lava");
        c.at(8.5, 63, 8.5);
        c.lava();
        c.tick(60);
        assertFalse(rocket());
    }

    private boolean shot(Cell c) { return !Choice.may(c, GroundWork.dangers(), this.c.fly.ground()::sees, false); }

    @Test void doesNotBuildWhereAGhastShoots() {
        c.world(true);
        Cell here = new Cell(8, FakeClient.FLOOR, 8);
        assertFalse(shot(here));
        c.monster(EntityType.GHAST, 8.5, FakeClient.FLOOR + 20, 58.5);
        assertTrue(shot(here));
        for (int x = 0; x < 17; x++) for (int y = 64; y < 80; y++) c.block(x, y, 12, "netherrack");
        assertFalse(shot(here), "behind a wall");
        c.monster(EntityType.BLAZE, 8.5, FakeClient.FLOOR + 1, -45.5);
        assertFalse(shot(here), "too far for a blaze");
        c.monster(EntityType.BLAZE, 8.5, FakeClient.FLOOR + 1, -30.5);
        assertTrue(shot(here));
    }

    @Test void choosesAPlaceWithoutMonstersAround() {
        Cell here = new Cell(8, 64, 8);
        c.monster(EntityType.WITHER_SKELETON, 5, 8.5, FakeClient.FLOOR, 36, false);
        c.monster(EntityType.ENDERMAN, 6, 8.5, FakeClient.FLOOR, 36, false);
        assertFalse(shot(here), "they don't notice it from there");
        c.monster(EntityType.ENDERMAN, 6, 8.5, FakeClient.FLOOR, 28, false);
        assertTrue(shot(here), "one look is enough");
        c.monster(EntityType.ENDERMAN, 6, 8.5, FakeClient.FLOOR, 50, true);
        assertTrue(shot(here), "it is after the account already");
        c.monster(EntityType.ENDERMAN, 6, 8.5, FakeClient.FLOOR, 80, true);
        c.monster(EntityType.WITHER_SKELETON, 5, 8.5, FakeClient.FLOOR, 28, false);
        assertTrue(shot(here));
    }
}
