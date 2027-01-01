package dev.chxis.zenithpilot.ground;

/** What the work on the ground needs in the hand. */
public enum Stuff {
    OBSIDIAN("obsidian"),
    /** Any full block that doesn't fall, for corners and steps, and obsidian no portal needs when there is nothing else. */
    FILLER("blocks to build with"),
    /** The same, but only what a fireball doesn't break. */
    HARD("blocks that withstand a fireball"),
    LIGHTER("flint and steel"), PICKAXE("diamond or netherite pickaxe"),
    /** Mined for obsidian, and {@link #PLAIN_PICKAXE} does that: with Silk Touch the chest itself would come out. */
    CHEST("ender chests"), PLAIN_PICKAXE("diamond or netherite pickaxe without Silk Touch"),
    /** Only for hitting back. */
    SWORD("sword");

    public final String name;

    Stuff(String name) { this.name = name; }
}
