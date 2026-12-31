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
    /** Falls. It walks on it where that can't happen, on beaches, but doesn't click on it. */
    GRAVEL,
    /** Any other full block: leaves, and everything people build with. */
    BLOCK,
    OBSIDIAN, PORTAL, FIRE, LAVA, WATER,
    /** Hurts or traps, such as cactus, magma and powder snow. */
    HARM,
    /** Almost a full block, such as soul sand, mud and farmland. It walks on those, but doesn't click on them or build there. */
    LOW,
    /** Walked on too, and slid on. Nothing is built there, and digging it away can leave water. */
    ICE,
    /** Not a full block, but nothing anybody misses, and quickly gone: slabs, carpets, fences, walls, vines. */
    SCRAP,
    /** Any other thing that isn't a full block, such as chests, doors and bedrock. */
    PART;

    /** Can be stood on and clicked on, and stays where it is. */
    public boolean firm() { return this == GROUND || this == SAND || this == BLOCK || this == OBSIDIAN; }
    /** Can be stood on. */
    public boolean floor() { return firm() || this == LOW || this == ICE || this == GRAVEL; }
    /** Fills its whole place. */
    public boolean full() { return firm() || this == GRAVEL || this == ICE; }
    /** Someone can stand in it without harm. */
    public boolean free() { return this == AIR || this == PLANT || this == PORTAL; }
}
