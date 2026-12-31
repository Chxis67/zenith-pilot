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
    /** Almost a full block, such as soul sand, mud and farmland. It walks on those, but doesn't click on them or build there. */
    LOW,
    /** Not a full block, but nothing anybody misses, and quickly gone: slabs, carpets, fences, walls, vines. */
    SCRAP,
    /** Any other thing that isn't a full block, such as chests, doors and bedrock. */
    PART;

    /** Can be stood on and clicked on, and stays where it is. */
    public boolean firm() { return this == GROUND || this == SAND || this == BLOCK || this == OBSIDIAN; }
    /** Can be stood on. */
    public boolean floor() { return firm() || this == LOW; }
    /** Fills its whole place. */
    public boolean full() { return firm() || this == GRAVEL; }
    /** Someone can stand in it without harm. */
    public boolean free() { return this == AIR || this == PLANT || this == PORTAL; }
}
