package dev.chxis.zenithpilot.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EnderChestsTest {
    private static Item pickaxe(String name, int left, String enchantment) {
        return new Item(10, name, 1, left, 2031, new Item.Look(null, true, 0, List.of(new Item.Enchantment(enchantment, 3)), null, -1, null, 0, List.of()));
    }
    private static Item some(int slot, String name, int count) { return new Item(slot, name, count, 0, 0); }

    private static EnderChests with(Item pickaxe) { return EnderChests.of(List.of(pickaxe, some(11, "ender_chest", 60), some(12, "obsidian", 24))); }

    @Test void countsWhatItMayUse() {
        var c = with(pickaxe("netherite_pickaxe", 2000, "fortune"));
        assertNull(c.wrong());
        assertEquals(58, c.usable(), "two stay with the owner");
        assertEquals(2, c.needed());
        assertTrue(EnderChests.of(List.of(pickaxe("netherite_pickaxe", 2000, "fortune"), some(11, "ender_chest", 3), some(12, "obsidian", 24))).wrong().contains("takes 2"), "one that it may use is too few");
        assertEquals(5, EnderChests.of(List.of()).needed());
        assertEquals(0, EnderChests.of(List.of(some(9, "obsidian", 36))).needed());
    }

    @Test void onlyWithTheRightPickaxe() {
        assertEquals(0, with(pickaxe("netherite_pickaxe", 2000, "silk_touch")).usable());
        assertEquals(0, with(pickaxe("iron_pickaxe", 250, "fortune")).usable());
        assertEquals(0, with(pickaxe("netherite_pickaxe", 205, "fortune")).usable(), "the trip needs 200 after that");
        assertEquals(58, with(pickaxe("diamond_pickaxe", 300, "efficiency")).usable());
        assertTrue(with(pickaxe("netherite_pickaxe", 2000, "silk_touch")).wrong().contains("without Silk Touch"));
    }

    @Test void onlyWithRoomForIt() {
        var items = new ArrayList<Item>(List.of(pickaxe("netherite_pickaxe", 2000, "fortune"), some(11, "ender_chest", 60)));
        for (int slot = 9; slot <= 44; slot++) if (slot != 10 && slot != 11) items.add(some(slot, "netherrack", 64));
        var full = EnderChests.of(items);
        assertEquals(0, full.room());
        assertTrue(full.wrong().contains("no room in its bag for 40"), full.wrong());
        items.set(2, some(9, "obsidian", 24));
        assertNull(EnderChests.of(items).wrong(), "on top of what is there");
        items.set(2, some(9, "obsidian", 64));
        assertNull(EnderChests.of(items).wrong(), "it needs none");
    }

    @Test void nothingFromAnOffhandOrABox() {
        assertEquals(0, EnderChests.of(List.of(some(45, "ender_chest", 60))).carried());
    }
}
