package dev.chxis.zenithpilot.ground;

/** What a block means to someone on foot. */
public enum Kind {
    /** Its chunk hasn't arrived. */
    UNKNOWN,
    AIR,
    /** In the way of nothing, does no harm, and is gone with one hit. */
    PLANT,
    /** Full blocks as the world makes them. */
    GROUND,
    /** The same, but it falls when nothing is below. */
    SAND,
    /** Falls, and isn't for standing on. */
    GRAVEL,
    /** Any other full block: leaves, and everything people build with. */
    BLOCK,
    OBSIDIAN, PORTAL, FIRE, LAVA, WATER,
    /** Hurts, traps or slides, such as cactus, magma, powder snow and ice. */
    HARM,
    /** Not a full block, such as slabs, fences and chests. */
    PART;

    /** Can be stood on and clicked on, and stays where it is. */
    public boolean firm() { return this == GROUND || this == SAND || this == BLOCK || this == OBSIDIAN; }
    /** Fills its whole place. */
    public boolean full() { return firm() || this == GRAVEL; }
    /** Someone can stand in it without harm. */
    public boolean free() { return this == AIR || this == PLANT || this == PORTAL; }
}
