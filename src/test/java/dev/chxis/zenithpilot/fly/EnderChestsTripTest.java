package dev.chxis.zenithpilot.fly;

import com.zenith.mc.block.BlockRegistry;
import com.zenith.mc.enchantment.EnchantmentRegistry;
import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.core.Tasks;
import dev.chxis.zenithpilot.core.WorldMap;
import dev.chxis.zenithpilot.ground.Cell;
import dev.chxis.zenithpilot.ground.ChestMine;
import dev.chxis.zenithpilot.task.Disk;
import dev.chxis.zenithpilot.task.FlightTasks;
import dev.chxis.zenithpilot.task.Link;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.ItemEnchantments;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** A trip that needs obsidian out of ender chests first, in Zenith's real caches. The test does what the server would do. */
class EnderChestsTripTest {
    private static final int FAR = 40_000;
    private static final WorldMap NOTHING_SEEN = new WorldMap() {
        @Override public Age age(String dimension, int x, int z) { return Age.UNKNOWN; }
        @Override public byte[] picture(String dimension, int x, int z, int across, int pixels) { return null; }
    };
    @TempDir Path folder;
    private FakeClient c;
    private FlightTasks tasks;

    @BeforeEach void start() throws java.io.IOException {
        c = new FakeClient(folder);
        c.pack();
        c.put(20, "obsidian", 24);
        c.put(31, "ender_chest", 60);
        c.config.enderChests = true;
        c.tick(60);
        tasks = new FlightTasks(folder, c.fly, NOTHING_SEEN, new Link() {
            @Override public void logOut() { }
            @Override public void logIn() { }
            @Override public boolean chunkLoaded(int x, int z) { return true; }
        }, (ping, tone, title, text, dim, x, z) -> { }, f -> { }, new Disk((text, e) -> { throw new AssertionError(text, e); }));
        c.fly.ground().onObsidian(tasks::goThroughNether);
    }

    @AfterEach void end() { c.end(); }

    private void pickaxe(String name, int damage, String enchantment) {
        var parts = new DataComponents(new HashMap<>());
        parts.put(DataComponentTypes.DAMAGE, damage);
        if (enchantment != null) parts.put(DataComponentTypes.ENCHANTMENTS, ItemEnchantments.builder().enchantments(new Int2IntOpenHashMap(Map.of(EnchantmentRegistry.REGISTRY.get(enchantment).id(), 1))).showInTooltip(true).build());
        CACHE.getPlayerCache().setInventorySlot(0, new ItemStack(ItemRegistry.REGISTRY.get(name).id(), 1, parts), 28);
        c.tick(25);
    }

    private Object order() { return FakeClient.get(c.fly.ground(), "order"); }
    private ChestMine.Kept kept() { return (ChestMine.Kept) FakeClient.get(order(), "chests"); }
    private void go() {
        var a = tasks.goThroughNether(FAR, 0, new Tasks.There(Tasks.After.SPIRAL));
        assertTrue(a.ok(), a.text());
        c.settle();
        for (int i = 0; i < 100 && !c.doing().startsWith("Mining"); i++) c.tick(1);
    }

    /** Until it has asked for the trip and heard the answer, which is for the bot's own thread. */
    private void asks() {
        c.atOnce = false;
        for (int i = 0; i < 10; i++) {
            c.tick(10);
            c.settle();
            while (!c.waiting.isEmpty()) c.waiting.poll().run();
        }
        c.atOnce = true;
    }

    /** Until it is about to put one, and then it stands there. */
    private Cell placed() {
        for (int i = 0; i < 200 && kept().chest == null; i++) c.tick(1);
        Cell at = kept().chest;
        assertNotNull(at, c.doing());
        CACHE.getChunkCache().updateBlock(at.x(), at.y(), at.z(), dry());
        chests(59 - kept().put);
        looksAgain();
        return at;
    }

    /** It may have them in its hand by now. */
    private void chests(int count) {
        for (int i = 9; i < 45; i++) if (CACHE.getPlayerCache().getPlayerInventory().get(i) instanceof ItemStack s && s.getId() == ItemRegistry.ENDER_CHEST.id()) c.put(i, "ender_chest", 0);
        c.put(31, "ender_chest", count);
    }

    /** As after a fight. Nothing turns its head or answers a click here, so it would wait for that. */
    private void looksAgain() { FakeClient.set(c.fly.ground(), "mine", null); }

    private static int dry() {
        var b = BlockRegistry.ENDER_CHEST;
        for (int s = b.minStateId(); s <= b.maxStateId(); s++) if (com.zenith.Globals.BLOCK_DATA.getFluidState(s) == null) return s;
        throw new AssertionError("always wet");
    }

    @Test void minesAndThenBeginsTheTrip() {
        go();
        assertNull(c.fly.trip(), "not yet");
        assertTrue(c.doing().startsWith("Mining its ender chests for the trip, 24 of 36"), c.doing());
        for (int n = 1; n <= 2; n++) {
            Cell at = placed();
            c.tick(20);
            assertEquals(at, kept().chest, "it still stands there");
            c.block(at.x(), at.y(), at.z(), "air");
            c.put(20, "obsidian", 24 + 8 * n);
            looksAgain();
            c.tick(40);
            assertEquals(n, kept().put, c.doing());
        }
        asks();
        assertEquals("to the first portal", c.fly.trip(), c.doing());
        assertFalse(c.fly.ground().mines());
        assertEquals(1, c.saved().spoiledHere.size(), "it flies on before it builds there");
    }

    /** Zenith takes the first state of it for water, and then it would look for a way out. */
    @Test void oneThatItPutsIsNotWater() {
        go();
        Cell at = placed();
        assertTrue(c.fly.ground().enderChest(at));
        assertEquals(dev.chxis.zenithpilot.ground.Kind.PART, c.fly.ground().at(at));
    }

    @Test void refusesBeforeItLands() {
        assertNull(c.fly.refuseTrip(FAR, 0));
        pickaxe("netherite_pickaxe", 0, "silk_touch");
        assertTrue(c.fly.refuseTrip(FAR, 0).contains("without Silk Touch"), c.fly.refuseTrip(FAR, 0));
        pickaxe("netherite_pickaxe", 2031 - 205, null);
        assertTrue(c.fly.refuseTrip(FAR, 0).contains("durability left"));
        pickaxe("netherite_pickaxe", 0, "fortune");
        assertNull(c.fly.refuseTrip(FAR, 0));
        c.put(31, "ender_chest", 3);
        c.tick(25);
        assertTrue(c.fly.refuseTrip(FAR, 0).contains("keeps 2"));
        c.put(31, "ender_chest", 60);
        c.put(20, "obsidian", 24);
        c.put(32, "obsidian", 0);
        for (int i = 9; i < 45; i++) if (CACHE.getPlayerCache().getPlayerInventory().get(i) == null || CACHE.getPlayerCache().getPlayerInventory().get(i).getAmount() == 0) c.put(i, "netherrack", 64);
        c.put(20, "netherrack", 64);
        c.tick(25);
        assertTrue(c.fly.refuseTrip(FAR, 0).contains("no room in its bag"), c.fly.refuseTrip(FAR, 0));
        assertNull(order());
    }

    /** The same words and numbers as before, and one sentence. */
    @Test void offItOnlySaysSo() {
        c.config.enderChests = false;
        assertEquals("Something is missing: 6 x obsidian. It carries 60 ender chests that it could mine for obsidian, but that is turned off (fly.enderChests in the config file).", c.fly.refuseTrip(FAR, 0));
        assertFalse(tasks.goThroughNether(FAR, 0, new Tasks.There(Tasks.After.SPIRAL)).ok());
        assertNull(order());
        c.put(31, "ender_chest", 0);
        c.tick(25);
        assertEquals("Something is missing: 6 x obsidian.", c.fly.refuseTrip(FAR, 0));
        c.put(20, "obsidian", 64);
        c.tick(25);
        assertNull(c.fly.mineFirst(FAR, 0, new Tasks.There(Tasks.After.SPIRAL)));
    }

    @Test void enoughObsidianMinesNothing() {
        c.put(20, "obsidian", 64);
        c.tick(25);
        go();
        assertEquals("to the first portal", c.fly.trip());
    }

    @Test void aMonsterEndsIt() {
        go();
        Cell at = placed();
        c.monster(8.5, FakeClient.FLOOR, 14.5);
        c.tick(3);
        assertEquals(java.util.List.of(5), c.outs, c.doing());
        assertEquals(true, FakeClient.get(order(), "fled"));
        CACHE.getEntityCache().getEntities().clear();
        c.joinAgain();
        c.tick(200);
        assertFalse(c.fly.ground().mines(), c.doing());
        assertNull(c.fly.trip(), "no trip half prepared");
        assertTrue(c.fly.ground().enderChest(at));
    }

    /** What it has put is known in the next program too, and mined there. */
    @Test void aRestartGoesOn() {
        go();
        Cell at = placed();
        c.tick(5);
        c.end();
        var old = c;
        c = new FakeClient(folder);
        c.pack();
        c.put(20, "obsidian", 24);
        c.put(31, "ender_chest", 59);
        c.config.enderChests = true;
        CACHE.getChunkCache().updateBlock(at.x(), at.y(), at.z(), dry());
        c.tick(60);
        assertNotSame(old, c);
        assertTrue(c.fly.ground().mines());
        assertEquals(at, kept().chest);
        c.block(at.x(), at.y(), at.z(), "air");
        c.put(20, "obsidian", 32);
        c.tick(30);
        assertEquals(1, kept().put);
    }

    /** As for all work on the ground. */
    @Test void aStrangerMakesItLeave() {
        go();
        Cell at = placed();
        var e = new com.zenith.cache.data.entity.EntityPlayer();
        e.setEntityId(5).setEntityType(org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType.PLAYER).setUuid(new java.util.UUID(2, 2)).setX(40).setY(FakeClient.FLOOR).setZ(8.5);
        CACHE.getEntityCache().add(e);
        c.tick(3);
        assertEquals(1, c.outs.size(), c.doing());
        assertEquals(at, kept().chest, "it goes on with that later");
    }

    @Test void itCanBeStopped() {
        go();
        assertTrue(c.fly.stopTrip().ok());
        c.settle();
        assertFalse(c.fly.ground().mines());
        assertFalse(c.fly.stopTrip().ok(), "nothing left to stop");
    }

    @Test void theTripIsRefusedInTheEnd() {
        c.fly.ground().onObsidian((x, z, there) -> new Tasks.Answer(false, "Something is missing: 1 x food."));
        go();
        c.put(20, "obsidian", 40);
        asks();
        assertFalse(c.fly.ground().mines());
        assertNull(c.fly.trip());
    }

    @Test void thePickaxeIsGone() {
        go();
        c.put(28, "netherite_pickaxe", 0);
        c.tick(60);
        assertFalse(c.fly.ground().mines(), c.doing());
        assertNull(c.fly.trip());
    }
}
