package dev.chxis.zenithpilot.core;

import java.util.List;

/**
 * The obsidian in the ender chests it carries: each gives eight when it is mined without Silk Touch. It only counts, nothing is mined here.
 *
 * @param carried  all of them
 * @param obsidian in the bag already
 * @param room     obsidian that still fits in
 * @param pickaxe  whether there is one that can do it
 */
public record EnderChests(int carried, int obsidian, int room, boolean pickaxe) {
    /** What one gives, and how many always stay with the owner. */
    public static final int EACH = 8, KEPT = 2;
    /** Obsidian it mines up to: for three portals, and a little more. */
    public static final int GOAL = 36;
    /** Durability a pickaxe has to have. A trip needs 200 of it after that. */
    private static final int LEFT = 210;
    private static final int STACK = 64, FIRST = 9, LAST = 44;

    public static EnderChests of(List<Item> items) {
        int carried = 0, obsidian = 0, room = (LAST - FIRST + 1) * STACK;
        boolean pickaxe = false;
        for (Item i : items) {
            if (i.name().equals("obsidian")) obsidian += i.count();
            if (i.slot() < FIRST || i.slot() > LAST) continue;
            room -= i.name().equals("obsidian") ? Math.min(STACK, i.count()) : STACK;
            if (i.name().equals("ender_chest")) carried += i.count();
            pickaxe |= (i.name().equals("diamond_pickaxe") || i.name().equals("netherite_pickaxe")) && i.left() >= LEFT && !silk(i);
        }
        return new EnderChests(carried, obsidian, Math.max(0, room), pickaxe);
    }

    private static boolean silk(Item i) { return i.look().enchantments().stream().anyMatch(e -> e.name().equals("silk_touch")); }

    /** Those it may use, or 0 when it can't mine them. */
    public int usable() { return wrong() == null ? Math.max(0, carried - KEPT) : 0; }

    /** How many it takes to get to {@link #GOAL}. */
    public int needed() { return (Math.max(0, GOAL - obsidian) + EACH - 1) / EACH; }

    /** Whether those it may use are enough for that. */
    public boolean enough() { return usable() >= needed(); }

    /** Why it can't mine them, or null. */
    public String wrong() {
        if (!pickaxe) return "that takes a diamond or netherite pickaxe without Silk Touch and with at least " + LEFT + " durability left";
        if (room < needed() * EACH) return "there is no room in its bag for " + needed() * EACH + " more obsidian";
        return null;
    }
}
