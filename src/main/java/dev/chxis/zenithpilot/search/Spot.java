package dev.chxis.zenithpilot.search;

/**
 * A place where something old goes on into land we have never seen. All in chunks.
 * @param dx       with dz the direction it goes out in, one long, or 0 and 0 for a patch that is open all around
 * @param width    of the trail, or of the widest part of a patch
 * @param straight how far back from here it runs in one line, also across land we haven't seen
 * @param length   how far back it could be followed, at most {@link TrailEnds#FAR}
 * @param direct   the way back as the crow flies, as a part of the length. Low for a zigzag
 * @param gap      the unseen land ahead, when there is land without it behind that. Else 0
 * @param area     old chunks in a patch, or 0 for a trail
 * @param busy     how much of what we saw around the end is old. High where many went, and then single trails can't be told apart
 * @param ancient  from 1.12
 */
record Spot(int x, int z, double dx, double dz, int width, int straight, int length, double direct, int gap, int area, double busy, boolean ancient) {
    boolean isPatch() { return area > 0; }
    double far(Spot other) { return Math.hypot(x - other.x, z - other.z); }
    /** The cosine of the angle between the two headings. */
    double along(Spot other) { return dx * other.dx + dz * other.dz; }
}
