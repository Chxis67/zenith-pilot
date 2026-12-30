package dev.chxis.zenithpilot.ground;

/** What the work on the ground needs in the hand. */
public enum Stuff {
    OBSIDIAN("obsidian"),
    /** Any cheap full block that doesn't fall, for corners and steps. */
    FILLER("blocks to throw away, such as cobblestone or netherrack"),
    LIGHTER("flint and steel"), PICKAXE("diamond or netherite pickaxe");

    public final String name;

    Stuff(String name) { this.name = name; }
}
