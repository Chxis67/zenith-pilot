package dev.chxis.zenithpilot.core;

/**
 * Something the account has with it.
 * @param slot  5-8 armor, 9-35 backpack, 36-44 hotbar, 45 offhand
 * @param name  Minecraft's own, such as diamond_pickaxe
 * @param left  durability left, or 0 for what doesn't wear
 * @param most  durability of a new one, or 0
 */
public record Item(int slot, String name, int count, int left, int most) {}
