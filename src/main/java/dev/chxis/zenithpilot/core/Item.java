package dev.chxis.zenithpilot.core;

import java.util.List;

/**
 * Something the account has with it.
 * @param slot  5-8 armor, 9-35 backpack, 36-44 hotbar, 45 offhand
 * @param name  Minecraft's own, such as diamond_pickaxe
 * @param left  durability left, or 0 for what doesn't wear
 * @param most  durability of a new one, or 0
 */
public record Item(int slot, String name, int count, int left, int most, Look look) {
    public Item(int slot, String name, int count, int left, int most) { this(slot, name, count, left, most, Look.PLAIN); }

    public record Enchantment(String name, int level) { }

    /**
     * What else can be seen of it.
     * @param called  the name someone gave it, or null
     * @param glint   whether it shines
     * @param rarity  0 common, 1 uncommon, 2 rare, 3 epic. The color of its name.
     * @param potion  such as long_swiftness, or null
     * @param color   its own color as RGB, for dyed armor, some potions and maps, or -1
     * @param trim    what its armor trim is made of, such as gold, or null
     * @param flight  how long a rocket flies, or 0
     * @param inside  what is in a shulker box, with its places from 0 to 26
     * @param stars   whether a rocket explodes, which hurts whoever flies with it
     */
    public record Look(String called, boolean glint, int rarity, List<Enchantment> enchantments, String potion, int color, String trim, int flight, List<Item> inside, boolean stars) {
        public Look(String called, boolean glint, int rarity, List<Enchantment> enchantments, String potion, int color, String trim, int flight, List<Item> inside) {
            this(called, glint, rarity, enchantments, potion, color, trim, flight, inside, false);
        }

        public static final Look PLAIN = new Look(null, false, 0, List.of(), null, -1, null, 0, List.of());
    }
}
