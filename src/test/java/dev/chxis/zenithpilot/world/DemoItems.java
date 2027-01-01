package dev.chxis.zenithpilot.world;

import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Item.Enchantment;
import dev.chxis.zenithpilot.core.Item.Look;

import java.util.ArrayList;
import java.util.List;

/** A made-up inventory with a bit of everything. */
public final class DemoItems {
    private static final List<Enchantment> WINGS = List.of(new Enchantment("mending", 1), new Enchantment("unbreaking", 3));
    private static final List<Enchantment> ARMOR = List.of(new Enchantment("mending", 1), new Enchantment("protection", 4), new Enchantment("unbreaking", 3));

    private static Item plain(int slot, String name, int count) { return new Item(slot, name, count, 0, 0); }
    private static Item rocket(int slot, int count) { return new Item(slot, "firework_rocket", count, 0, 0, new Look(null, false, 0, List.of(), null, -1, null, 3, List.of())); }
    private static Item rare(int slot, String name, int count, boolean glint, int rarity) { return new Item(slot, name, count, 0, 0, new Look(null, glint, rarity, List.of(), null, -1, null, 0, List.of())); }
    private static Item potion(int slot, String name, int count, String potion) { return new Item(slot, name, count, 0, 0, new Look(null, false, 0, List.of(), potion, -1, null, 0, List.of())); }

    private static Item enchanted(int slot, String name, String called, int rarity, int left, int most, String trim, int color, List<Enchantment> with) {
        return new Item(slot, name, 1, left, most, new Look(called, true, rarity, with, null, color, trim, 0, List.of()));
    }

    private static Item box(int slot, String name, String called, List<Item> inside) { return new Item(slot, name, 1, 0, 0, new Look(called, false, 0, List.of(), null, -1, null, 0, inside)); }

    static final List<Item> ALL = List.of(
        enchanted(5, "netherite_helmet", null, 2, 300, 407, "gold", -1, ARMOR), enchanted(6, "elytra", null, 3, 1, 432, null, -1, WINGS),
        enchanted(7, "netherite_leggings", null, 2, 55, 555, null, -1, ARMOR), enchanted(8, "leather_boots", null, 2, 40, 65, null, 0x3C44AA, ARMOR),
        enchanted(9, "elytra", null, 3, 432, 432, null, -1, WINGS), enchanted(10, "elytra", null, 3, 253, 432, null, -1, WINGS), enchanted(11, "elytra", null, 3, 97, 432, null, -1, WINGS),
        new Item(12, "elytra", 1, 17, 432), enchanted(13, "netherite_chestplate", null, 2, 560, 592, null, -1, ARMOR), rocket(14, 64), rocket(15, 64), rocket(16, 64), rocket(17, 23),
        box(18, "light_blue_shulker_box", "Rockets & wings", inside()), plain(19, "shulker_box", 1), plain(20, "red_shulker_box", 1), box(21, "black_shulker_box", null, List.of(plain(0, "obsidian", 64))),
        plain(22, "ender_chest", 12), plain(23, "obsidian", 64), plain(24, "chest", 7), potion(25, "potion", 1, "long_swiftness"), potion(26, "splash_potion", 1, "strong_healing"),
        potion(27, "tipped_arrow", 40, "slow_falling"), rare(28, "experience_bottle", 40, true, 1), plain(29, "zombie_spawn_egg", 3), plain(30, "red_bed", 1), plain(31, "skeleton_skull", 2), plain(32, "grass_block", 5),
        plain(33, "unknown", 1), plain(34, "strange_new_thing", 2), new Item(35, "shield", 1, 200, 336),
        enchanted(36, "diamond_sword", null, 2, 1200, 1561, null, -1, List.of(new Enchantment("sharpness", 5), new Enchantment("vanishing_curse", 1), new Enchantment("looting", 3))),
        enchanted(37, "netherite_pickaxe", "Gravemaker æøå", 2, 1999, 2031, null, -1, List.of(new Enchantment("mending", 1), new Enchantment("efficiency", 5), new Enchantment("fortune", 3), new Enchantment("unbreaking", 3))),
        rare(38, "enchanted_golden_apple", 8, true, 3), rare(39, "golden_apple", 31, false, 0), rocket(40, 55), plain(41, "golden_carrot", 48), plain(42, "ender_pearl", 16), rare(43, "end_crystal", 22, true, 2),
        rare(44, "totem_of_undying", 1, false, 1), rare(45, "totem_of_undying", 1, false, 1));

    /** Enough for a trip through the nether. */
    public static List<Item> kit() {
        var all = new java.util.ArrayList<Item>();
        for (int i = 9; i < 14; i++) all.add(enchanted(i, "elytra", null, 3, 432, 432, null, -1, WINGS));
        for (int i = 14; i < 24; i++) all.add(rocket(i, 64));
        all.addAll(List.of(plain(24, "obsidian", 64), plain(25, "cobblestone", 64), new Item(26, "flint_and_steel", 1, 64, 64), new Item(27, "netherite_pickaxe", 1, 2000, 2031), new Item(28, "netherite_chestplate", 1, 560, 592),
            plain(29, "golden_apple", 64), plain(30, "enchanted_golden_apple", 16), plain(31, "golden_carrot", 64)));
        for (int i = 32; i < 37; i++) all.add(plain(i, "totem_of_undying", 1));
        return all;
    }

    private static List<Item> inside() {
        var all = new ArrayList<Item>();
        for (int i = 0; i < 14; i++) all.add(rocket(i, 64));
        for (int i = 18; i < 25; i++) all.add(enchanted(i, "elytra", null, 3, 432 - 30 * (i - 18), 432, null, -1, WINGS));
        return List.copyOf(all);
    }

    private DemoItems() { }
}
