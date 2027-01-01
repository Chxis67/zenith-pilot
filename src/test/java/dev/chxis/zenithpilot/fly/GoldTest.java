package dev.chxis.zenithpilot.fly;

import com.zenith.cache.data.entity.EntityLiving;
import com.zenith.cache.data.entity.PotionEffect;
import com.zenith.mc.item.ItemRegistry;
import org.geysermc.mcprotocollib.protocol.data.game.entity.Effect;
import org.geysermc.mcprotocollib.protocol.data.game.entity.EquipmentSlot;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.MetadataTypes;
import org.geysermc.mcprotocollib.protocol.data.game.entity.metadata.type.FloatEntityMetadata;
import org.geysermc.mcprotocollib.protocol.data.game.entity.type.EntityType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.zenith.Globals.CACHE;
import static org.junit.jupiter.api.Assertions.*;

/** Golden hearts for the other side of a portal, eaten as the last thing before it steps in. */
class GoldTest {
    private static final int FLOOR = FakeClient.FLOOR, APPLES = 37;
    @TempDir Path folder;
    private FakeClient c;

    /** Beside a portal that burns, and about to go through it. */
    @BeforeEach void beside() {
        c = new FakeClient(folder);
        c.pack();
        c.put(21, "enchanted_golden_apple", 0);
        c.put(APPLES, "enchanted_golden_apple", 30);
        c.world(true);
        c.tick(60);
        c.portal();
        c.at(8.5, FLOOR, 7.5);
        var a = c.fly.ground().portal(true);
        assertTrue(a.ok(), a.text());
        c.settle();
    }

    @AfterEach void end() { c.end(); }

    private void hearts(float extra, int ticks) {
        var me = CACHE.getPlayerCache().getThePlayer();
        me.getMetadata().put(15, new FloatEntityMetadata(15, MetadataTypes.FLOAT, extra));
        if (ticks > 0) me.getPotionEffectMap().put(Effect.ABSORPTION, new PotionEffect(Effect.ABSORPTION, 3, ticks, false, false, false, false));
        else me.getPotionEffectMap().remove(Effect.ABSORPTION);
    }

    /** @return whether it starts on an apple before it steps in */
    private boolean eats() {
        for (int i = 0; i < 40; i++) {
            c.tick(1);
            if (c.doing().contains("enchanted apple before it goes through")) return true;
        }
        return false;
    }

    @Test void eatsOneBeforeItStepsIn() {
        assertTrue(eats(), c.doing());
        // The server takes it, and tells the hearts a moment later. It doesn't wait for that, and doesn't eat another one.
        c.tick(20);
        c.put(APPLES, "enchanted_golden_apple", 29);
        c.tick(3);
        for (int i = 0; i < 90; i++) {
            c.tick(1);
            assertFalse(c.doing().contains("Eating"), i + " " + c.doing());
        }
        assertEquals(List.of(), c.outs, c.warning());
    }

    @Test void notAgainWhileEnoughIsLeft() {
        hearts(8, 1000);
        assertFalse(eats());
    }

    @Test void againWhenItIsAlmostOver() {
        hearts(16, 300);
        assertTrue(eats(), c.doing());
    }

    @Test void againWhenLittleIsLeft() {
        hearts(7, 2000);
        assertTrue(eats(), c.doing());
    }

    @Test void keepsEightForEmergencies() {
        c.put(APPLES, "enchanted_golden_apple", 8);
        assertFalse(eats());
        assertTrue(c.doing().startsWith("Building a portal") || c.doing().startsWith("Waiting in"), c.doing());
    }

    @Test void goesInWithoutAny() {
        c.put(APPLES, "enchanted_golden_apple", 0);
        assertFalse(eats());
        assertTrue(c.doing().startsWith("Building a portal") || c.doing().startsWith("Waiting in"), c.doing());
    }

    /** Nothing is ever taken from the hand, as when the server doesn't hear the click. */
    @Test void goesInWhenEatingDoesNotWork() {
        assertTrue(eats(), c.doing());
        c.tick(300);
        for (int i = 0; i < 50; i++) {
            c.tick(1);
            assertFalse(c.doing().contains("Eating"), c.doing());
        }
    }

    @Test void goesInAtOnceWhenSomethingIsAtIt() {
        c.hit(77, 1);
        assertFalse(eats());
    }

    private void twenty(EntityType type, String weapon, double x) {
        c.put(5, "diamond_helmet", 1);
        c.put(7, "diamond_leggings", 1);
        c.put(8, "diamond_boots", 1);
        c.put(36, "netherite_sword", 1);
        c.fly.ground().land();
        c.settle();
        c.at(20.5, FLOOR, 8.5);
        hearts(12, 2000);
        c.tick(20);
        c.monster(type, 5, x, FLOOR, 8.5, false);
        ((EntityLiving) CACHE.getEntityCache().get(5)).getEquipment().put(EquipmentSlot.MAIN_HAND, new ItemStack(ItemRegistry.REGISTRY.get(weapon).id(), 1));
        c.tick(3);
        c.outs.clear();
    }

    /** They take the golden hearts first, so that is no reason to leave. */
    @Test void staysAfterASwordWithGoldenHearts() {
        twenty(EntityType.PIGLIN, "golden_sword", 22.5);
        c.fly.hit(5);
        hearts(4, 2000);
        c.tick(10);
        assertEquals(List.of(), c.outs, c.warning());
    }

    @Test void anArcherAloneDoesNotEndItWhileTheyLast() {
        c.put(36, "netherite_sword", 0);
        twenty(EntityType.SKELETON, "bow", 30.5);
        c.put(36, "netherite_sword", 0); // and it can't fight
        c.fly.hit(5);
        hearts(8, 2000);
        c.tick(20);
        assertEquals(List.of(), c.outs, c.warning());
        hearts(0, 0);
        c.tick(20);
        assertEquals(1, c.outs.size(), "but without them as before");
    }
}
