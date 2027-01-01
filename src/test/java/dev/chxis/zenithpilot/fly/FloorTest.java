package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.EntityLiving;
import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.Hollow;
import dev.chxis.zenithpilot.trip.Trip;
import org.geysermc.mcprotocollib.protocol.data.game.entity.EquipmentSlot;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundPlayerPositionPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Something takes 3 to 4 health every second, while it does each of the things there are. A skeleton in a tunnel took it from
 * 20 to 0 once: whatever closed the walls came back before anybody asked for the health.
 */
class FloorTest {
    private static final int FLOOR = FakeClient.FLOOR, END = 26, BY = 5;
    private static final Cell BESIDE = new Cell(8, FLOOR, 7);
    @TempDir Path folder;
    private FakeClient c;
    private int folders;

    @AfterEach void end() { if (c != null) c.end(); }

    private interface Keeps { void tick(); }
    private record Scene(Runnable begins, Keeps keeps) { }

    private void fresh() {
        if (c != null) c.end();
        c = new FakeClient(folder.resolve("" + folders++));
        c.pack();
        c.tick(60);
    }

    private void air(int x1, int x2, int z1, int z2, int high) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) for (int y = FLOOR; y < FLOOR + high; y++) c.block(x, y, z, "air");
    }

    /** In the nether, in a cave with a portal, a tunnel to the east and a large cave behind that. */
    private void nether(Trip.Leg leg) {
        fresh();
        c.fly.beginTrip(40_000, 0);
        c.settle();
        c.tick(50);
        int rack = BlockRegistry.NETHERRACK.minStateId();
        c.world(true, 4, (x, y, z) -> rack);
        air(6, 11, 6, 10, 5);
        c.portal();
        air(12, END - 1, 7, 7, 2);
        air(END, 60, -6, 24, 16);
        c.leg(leg);
        c.saved().beside = BESIDE;
    }

    private void archer(EntityType type, double x, double z) {
        c.monster(type, BY, x, FLOOR, z, false);
        ((EntityLiving) CACHE.getEntityCache().get(BY)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get("bow").id(), 1));
    }

    private void inTheTunnel() {
        nether(Trip.Leg.IN);
        c.saved().digging = true;
        c.at(END - 1.5, FLOOR, 7.5);
        archer(EntityType.SKELETON, END + 6.5, 7.5);
    }

    private void way() {
        var way = new ArrayList<Cell>();
        for (int x = END - 2; x <= END; x++) way.add(new Cell(x, FLOOR, 7));
        c.fly.ground().tunnel(new Hollow.Way(way, 2, 4));
    }

    private void inTheAir(Trip.Leg leg) {
        nether(leg);
        c.world(true);
        c.at(8.5, FLOOR + 20.3, 8.5);
        c.glide(true);
        archer(EntityType.SKELETON, 18.5, 8.5);
    }

    private void order(GroundWork.What what) {
        fresh();
        c.world(true);
        archer(EntityType.SKELETON, 16.5, 8.5);
        try {
            var job = GroundWork.class.getDeclaredMethod("job", GroundWork.What.class, Cell.class, String.class);
            job.setAccessible(true);
            job.invoke(c.fly.ground(), what, new Cell(10, FLOOR, 8), "test");
            Object order = FakeClient.get(c.fly.ground(), "order");
            FakeClient.set(order, "trip", false);
            FakeClient.set(order, "landed", true);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static final Keeps NOTHING = () -> { };

    private Map<String, Scene> scenes() {
        var all = new LinkedHashMap<String, Scene>();
        for (var what : GroundWork.What.values()) all.put("on foot, " + what, new Scene(() -> order(what), NOTHING));
        for (var leg : Trip.Leg.values()) {
            all.put("trip on foot, " + leg, new Scene(() -> { nether(leg); c.at(8.5, FLOOR, 7.5); archer(EntityType.SKELETON, 11.5, 6.5); }, NOTHING));
            all.put("trip in the portal, " + leg, new Scene(() -> { nether(leg); archer(EntityType.SKELETON, 8.5, 6.5); }, NOTHING));
            all.put("trip in the air, " + leg, new Scene(() -> inTheAir(leg), NOTHING));
        }
        all.put("digging", new Scene(() -> { inTheTunnel(); way(); }, NOTHING));
        all.put("closing the tunnel in", new Scene(() -> {
            inTheTunnel();
            way();
            for (int i = 0; i < 3; i++) c.monster(EntityType.PIGLIN, 20 + i, END + 5.5 + i, FLOOR, 7.5, false);
            for (int i = 0; i < 30 && FakeClient.get(c.fly.ground(), "nook") == null; i++) { c.fly.ground().count(); c.fly.ground().tick(false); }
            assertNotNull(FakeClient.get(c.fly.ground(), "nook"));
        }, NOTHING));
        all.put("walking back into the portal", new Scene(() -> {
            nether(Trip.Leg.IN);
            c.at(8.5, FLOOR, 7.5);
            c.fly.ground().linger("Looking round first");
            for (int i = 0; i < 2; i++) c.monster(EntityType.PIGLIN, 20 + i, 11.5, FLOOR, 9.5 + i, false);
            archer(EntityType.SKELETON, 11.5, 6.5);
        }, NOTHING));
        all.put("eating", new Scene(() -> { inTheTunnel(); CACHE.getPlayerCache().getThePlayer().setFood(10); }, NOTHING));
        all.put("without its own land", new Scene(() -> { inTheTunnel(); way(); CACHE.getChunkCache().getCache().clear(); }, NOTHING));
        all.put("in the air without land", new Scene(() -> { inTheAir(Trip.Leg.FLY); CACHE.getChunkCache().getCache().clear(); }, NOTHING));
        all.put("with unknown health", new Scene(() -> { inTheTunnel(); way(); }, () -> c.know(false)));
        all.put("right after a login", new Scene(() -> { inTheTunnel(); c.joinAgain(); archer(EntityType.SKELETON, END + 6.5, 7.5); }, NOTHING));
        all.put("moved back all the time", new Scene(() -> { inTheTunnel(); way(); }, () -> { if (CACHE.getPlayerCache().getTeleportQueue().isEmpty()) CACHE.getPlayerCache().getTeleportQueue().add(new ClientboundPlayerPositionPacket(1, BOT.getX(), BOT.getY(), BOT.getZ(), 0, 0, 0, 0, 0)); }));
        all.put("on fire as well", new Scene(() -> { inTheTunnel(); way(); }, () -> c.burn()));
        all.put("hit by something that isn't told", new Scene(() -> { inTheTunnel(); way(); CACHE.getEntityCache().getEntities().clear(); }, NOTHING));
        return all;
    }

    /** @return the least health it had, or -1 when it never left */
    private float lowest(Scene s, boolean seen) {
        s.begins.run();
        c.outs.clear();
        did.clear();
        for (int i = 0; i < 200; i++) {
            if (i % 20 == 0) c.hit(BY, i % 40 == 0 ? 3 : 4);
            if (c.health <= 0) return 0;
            s.keeps.tick();
            if (!seen) CACHE.getEntityCache().getEntities().clear();
            c.tick(1);
            if (FakeClient.get(c.fly.tripWork(), "now") instanceof Trip.Do now) did.add(now.what().name());
            if (FakeClient.get(c.fly.ground(), "order") instanceof Object o) did.add("ground " + FakeClient.get(o, "what"));
            if (FakeClient.get(FakeClient.get(c.fly, "wings"), "flight") != null) did.add("WINGS");
            if (!c.outs.isEmpty()) return c.health;
        }
        return -1;
    }

    /** What it was doing when it was hit, as the trip and the work on foot call it. */
    private final Set<String> did = new TreeSet<>();

    @TestFactory Stream<DynamicTest> leavesInTime() { return leaves(true); }
    /** Shot at from where it sees nothing, so that no other rule is quicker. */
    @TestFactory Stream<DynamicTest> leavesInTimeWithoutSeeingWho() { return leaves(false); }

    private Stream<DynamicTest> leaves(boolean seen) {
        return scenes().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
            float left = lowest(e.getValue(), seen);
            CACHE.getPlayerCache().getTeleportQueue().clear();
            System.out.println("LOWEST " + (seen ? "" : "unseen ") + e.getKey() + ": " + left + " " + c.outs + " " + did + " " + c.warning());
            assertTrue(left >= 8, e.getKey() + ": " + left + ", " + c.doing());
        }));
    }

    /** A sword takes 8, so after the first one with 20 the second would leave it with 4. */
    @Test void leavesAfterTheFirstSword() {
        inTheTunnel();
        c.hit(BY, 7.9f);
        c.tick(1);
        assertEquals(List.of(5), c.outs, c.warning());
    }

    /** A fall and fire are over or go on, and leaving changes neither. */
    @Test void staysAfterAFall() {
        order(GroundWork.What.STAND);
        CACHE.getEntityCache().getEntities().clear();
        c.hit(-1, 9);
        c.tick(20);
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** Golden hearts go first, and they count. */
    @Test void countsGoldenHearts() {
        order(GroundWork.What.STAND);
        CACHE.getEntityCache().getEntities().clear();
        CACHE.getPlayerCache().getThePlayer().getMetadata().put(15, new org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.FloatEntityMetadata(15, org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes.FLOAT, 8));
        c.hit(BY, 4);
        c.tick(3);
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** What the totem has saved it from doesn't count again, but the next one does. */
    @Test void leavesAtTheFirstHitAfterATotem() {
        nether(Trip.Leg.IN);
        c.at(8.5, FLOOR, 7.5);
        c.tick(5);
        c.health = 1;
        CACHE.getPlayerCache().getThePlayer().setHealth(1f);
        c.totem();
        c.fly.hit(BY);
        c.tick(15);
        assertEquals(List.of(), c.outs, c.warning());
        c.health = 9;
        c.tick(1);
        c.hit(BY, 3);
        c.tick(1);
        assertEquals(List.of(0), c.outs, c.warning());
    }

    private void backAfterAMonster(float health) {
        inTheTunnel();
        CACHE.getEntityCache().getEntities().clear();
        c.fly.tripWork().fled();
        c.health = health;
        CACHE.getPlayerCache().getThePlayer().setHealth(health);
        c.joinAgain();
    }

    /** It is still there, so it doesn't wait until the health is low. */
    @Test void leavesAtOnceWhenItIsHitRightAfterComingBack() {
        backAfterAMonster(15);
        c.tick(5);
        c.hit(BY, 2);
        c.tick(1);
        assertEquals(List.of(5), c.outs, c.warning());
    }

    /** With full health it can do something about it. On the server it left three times with more than 20, and then for good. */
    @Test void staysWhenItIsHitAfterComingBackHealthy() {
        backAfterAMonster(20);
        c.tick(5);
        c.hit(BY, 2);
        c.tick(1);
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** They stand where they stood, and the first hit comes before it has eaten. */
    @Test void staysOutWhenItComesBackHurtRightBesideOne() {
        backAfterAMonster(12);
        c.put(21, "enchanted_golden_apple", 0);
        c.monster(EntityType.PIGLIN, BY, END - 3.5, FLOOR, 7.5, false);
        c.tick(1);
        assertEquals(List.of(0), c.outs, c.warning());
        assertTrue(c.warning().contains("a piglin is still beside it there, and it has about 12 health"), c.warning());
    }

    /** The apple is quicker than their first hit, which comes a second or two after the login. */
    @Test void eatsBeforeTheFirstHitWhenItComesBackHurtBesideOne() {
        backAfterAMonster(12);
        c.monster(EntityType.PIGLIN, BY, END - 3.5, FLOOR, 7.5, false);
        c.tick(5);
        assertEquals(List.of(), c.outs, c.warning());
        assertTrue(c.doing().contains("Eating"), c.doing());
    }

    /** Two steps from the portal, that takes it away from them. */
    @Test void goesIntoThePortalWhenItComesBackHurtBesideOne() {
        nether(Trip.Leg.IN);
        c.at(8.5, FLOOR, 7.5);
        c.fly.tripWork().fled();
        c.health = 12;
        CACHE.getPlayerCache().getThePlayer().setHealth(12f);
        c.joinAgain();
        c.monster(EntityType.PIGLIN, BY, 11.5, FLOOR, 6.5, false);
        for (int i = 0; i < 30 && !c.doing().contains("into the portal"); i++) c.tick(1);
        assertEquals(List.of(), c.outs, c.warning());
        assertTrue(c.doing().contains("into the portal"), c.doing());
    }

    /** One that it wins against. It eats in between, and leaving would only bring it back beside them with less. */
    private void swords(int many, String more) {
        order(GroundWork.What.STAND);
        CACHE.getEntityCache().getEntities().clear();
        c.put(5, "diamond_helmet", 1);
        c.put(7, "diamond_leggings", 1);
        c.put(8, "diamond_boots", 1);
        c.put(36, "netherite_sword", 1);
        if (more.equals("no boots")) c.put(8, "diamond_boots", 0);
        c.tick(50);
        for (int i = 0; i < many; i++) {
            c.monster(EntityType.PIGLIN, BY + i, 11.5, FLOOR, 8.5 + i, false);
            ((EntityLiving) CACHE.getEntityCache().get(BY + i)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get("golden_sword").id(), 1));
        }
        if (more.equals("archer")) {
            c.monster(EntityType.SKELETON, 30, 20.5, FLOOR, 8.5, false);
            c.hit(30, 0.5f);
        }
        c.tick(3);
        c.hit(BY, 7.9f);
        c.tick(1);
    }

    @Test void fightsOnAfterTheFirstSword() {
        swords(2, "");
        assertEquals(List.of(), c.outs, c.warning());
        c.hit(BY, 3);
        c.tick(1);
        assertEquals(1, c.outs.size(), c.warning()); // that is 9 now
    }

    @Test void leavesAfterTheFirstSwordWithoutAllItsArmour() {
        swords(2, "no boots");
        assertEquals(1, c.outs.size(), c.warning());
    }

    @Test void leavesAfterTheFirstSwordWhenSomethingShootsAsWell() {
        swords(1, "archer");
        assertEquals(1, c.outs.size(), c.warning());
    }

    /** Healthy first, and then whatever there is to do. */
    @Test void healsBeforeAnythingElseAfterComingBack() {
        backAfterAMonster(12);
        c.tick(70);
        for (int i = 0; i < 100; i++) {
            c.tick(1);
            assertTrue(c.doing().contains("Healing") || c.doing().contains("Eating"), c.doing());
        }
        c.health = 20;
        c.tick(60);
        assertFalse(c.doing().contains("Healing"), c.doing());
        assertEquals(List.of(), c.outs, c.warning());
    }

    /** Whoever puts something in front of it has a state in which nobody asks. */
    @Test void asksBeforeEverythingElse() throws Exception {
        String code = Files.readString(Path.of("src/main/java/dev/chxis/zenithpilot/fly/FlyModule.java")).replace("\r", "");
        assertTrue(code.contains("of(ClientBotTick.class, TICK, e -> tick())"));
        assertTrue(code.contains("    private void tick() {\n        if (struck() || "), "the health comes first");
    }
}
