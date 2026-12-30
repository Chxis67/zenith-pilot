package dev.chxis.zenithpilot.fly;

import com.zenith.mc.enchantment.EnchantmentRegistry;
import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Item.Enchantment;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.kyori.adventure.text.Component;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DyedItemColor;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.ItemEnchantments;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.PotionContents;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LooksTest {
    private static ItemStack stack(int id, int count, Consumer<DataComponents> with) {
        var components = new DataComponents(new HashMap<>());
        with.accept(components);
        return new ItemStack(id, count, components);
    }

    private static ItemEnchantments mending() {
        var all = new Int2IntOpenHashMap();
        all.put(EnchantmentRegistry.MENDING.get().id(), 1);
        return ItemEnchantments.builder().enchantments(all).showInTooltip(true).build();
    }

    @Test void plainOnesStayPlain() {
        Item item = Looks.item(12, new ItemStack(ItemRegistry.OBSIDIAN.id(), 64));
        assertEquals(new Item(12, "obsidian", 64, 0, 0), item);
    }

    @Test void wornNamedAndEnchanted() {
        Item item = Looks.item(6, stack(ItemRegistry.NETHERITE_PICKAXE.id(), 1, c -> {
            c.put(DataComponentTypes.DAMAGE, 31);
            c.put(DataComponentTypes.CUSTOM_NAME, Component.text("My ").append(Component.text("pick")));
            c.put(DataComponentTypes.ENCHANTMENTS, mending());
        }));
        assertEquals(2000, item.left());
        assertEquals(2031, item.most());
        assertEquals("My pick", item.look().called());
        assertEquals(List.of(new Enchantment("mending", 1)), item.look().enchantments());
        assertTrue(item.look().glint());
        assertEquals(2, item.look().rarity());
    }

    @Test void someShineByThemselves() {
        Item apple = Looks.item(9, new ItemStack(ItemRegistry.ENCHANTED_GOLDEN_APPLE.id(), 1));
        assertTrue(apple.look().glint());
        assertTrue(apple.look().enchantments().isEmpty());
        assertFalse(Looks.item(9, new ItemStack(ItemRegistry.GOLDEN_APPLE.id(), 1)).look().glint());
        Item book = Looks.item(9, stack(ItemRegistry.ENCHANTED_BOOK.id(), 1, c -> c.put(DataComponentTypes.STORED_ENCHANTMENTS, mending())));
        assertTrue(book.look().glint());
        assertEquals("mending", book.look().enchantments().getFirst().name());
    }

    @Test void colors() {
        Item potion = Looks.item(9, stack(ItemRegistry.POTION.id(), 1, c -> c.put(DataComponentTypes.POTION_CONTENTS, PotionContents.builder().potionId(14).customColor(-1).customEffects(List.of()).build())));
        assertEquals("long_swiftness", potion.look().potion());
        assertEquals(-1, potion.look().color());
        Item odd = Looks.item(9, stack(ItemRegistry.POTION.id(), 1, c -> c.put(DataComponentTypes.POTION_CONTENTS, PotionContents.builder().potionId(999).customColor(0x123456).customEffects(List.of()).build())));
        assertNull(odd.look().potion());
        assertEquals(0x123456, odd.look().color());
        assertEquals(0xABCDEF, Looks.item(9, stack(ItemRegistry.LEATHER_BOOTS.id(), 1, c -> c.put(DataComponentTypes.DYED_COLOR, DyedItemColor.builder().rgb(0xABCDEF).build()))).look().color());
    }

    @Test void whatIsInABox() {
        ItemStack rockets = new ItemStack(ItemRegistry.FIREWORK_ROCKET.id(), 64);
        ItemStack inner = stack(ItemRegistry.SHULKER_BOX.id(), 1, c -> c.put(DataComponentTypes.CONTAINER, List.of(rockets)));
        Item box = Looks.item(9, stack(ItemRegistry.RED_SHULKER_BOX.id(), 1, c -> c.put(DataComponentTypes.CONTAINER, Arrays.asList(rockets, null, inner))));
        assertEquals(List.of(0, 2), box.look().inside().stream().map(Item::slot).toList());
        assertTrue(box.look().inside().get(1).look().inside().isEmpty());
    }

    @Test void strangeOnesDoNoHarm() {
        assertEquals("unknown", Looks.item(9, new ItemStack(999_999, 1)).name());
        Item item = Looks.item(9, stack(ItemRegistry.STICK.id(), 1, c -> c.put(DataComponentTypes.ENCHANTMENTS, ItemEnchantments.builder().enchantments(new Int2IntOpenHashMap(new int[]{9999}, new int[]{1})).build())));
        assertTrue(item.look().glint());
        assertTrue(item.look().enchantments().isEmpty());
        assertEquals(100, Looks.item(9, stack(ItemRegistry.STICK.id(), 1, c -> c.put(DataComponentTypes.CUSTOM_NAME, Component.text("x".repeat(5000))))).look().called().length());
    }
}
