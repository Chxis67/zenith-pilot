package dev.chxis.stashfinder.flight;

import dev.chxis.stashfinder.core.Vec2;

/** An area to search, in chunks. All four edges are part of it. Its lanes go along the longer side, so there are few turns. */
public record Box(int left, int top, int right, int bottom) {
    private static final int EDGE = 30_000_000 / 16;
    /** Lanes stop this many blocks later than half a gap before the edge, because turning starts before the corner. */
    private static final int TURN = 64;

    /** Any two opposite corners, cut off at the world border. */
    public static Box of(int x1, int z1, int x2, int z2) {
        return new Box(limit(Math.min(x1, x2)), limit(Math.min(z1, z2)), limit(Math.max(x1, x2)), limit(Math.max(z1, z2)));
    }

    private static int limit(int v) { return Math.max(-EDGE, Math.min(EDGE - 1, v)); }

    public int width() { return right - left + 1; }
    public int depth() { return bottom - top + 1; }

    boolean valid() { return left <= right && top <= bottom && equals(of(left, top, right, bottom)); }

    private boolean alongX() { return width() >= depth(); }

    long lanes(int gap) { return (Math.min(width(), depth()) + gap - 1L) / gap; }

    /** Lanes and the short ways between them. */
    long legs(int gap) { return 2 * lanes(gap) - 1; }

    /** From the edge to the first lane, in blocks. Never more than half a gap. */
    private double margin(int gap) { return (Math.min(width(), depth()) - (lanes(gap) - 1) * gap) * 8.0; }

    /** Lanes over the whole box, starting in the corner closest to the player. */
    Pattern pattern(Vec2 player, int gap) {
        double length = Math.max(width(), depth()) * 16.0;
        double inset = Math.max(0, Math.min(length, gap * 16.0) / 2 - TURN);
        double margin = margin(gap);
        double x1 = left * 16.0, x2 = (right + 1) * 16.0, z1 = top * 16.0, z2 = (bottom + 1) * 16.0;
        boolean west = player.x() < (x1 + x2) / 2, north = player.z() < (z1 + z2) / 2;
        double fromX = alongX() ? inset : margin, fromZ = alongX() ? margin : inset;
        Vec2 start = new Vec2(west ? x1 + fromX : x2 - fromX, north ? z1 + fromZ : z2 - fromZ);
        Heading inX = west ? Heading.EAST : Heading.WEST, inZ = north ? Heading.SOUTH : Heading.NORTH;
        Heading first = alongX() ? inX : inZ, side = alongX() ? inZ : inX;
        return new Pattern(Pattern.Kind.BOX, start, gap, Math.max(16, Math.round(length - 2 * inset)), first, first.turned(1) == side);
    }

    /** Blocks to fly for the whole box. */
    double total(Pattern p) { return lanes(p.gapChunks()) * (double) p.laneLength() + (lanes(p.gapChunks()) - 1) * p.gap(); }

    /** Blocks to fly for the whole box, from any corner. */
    double blocks(int gap) { return total(pattern(new Vec2(left * 16.0, top * 16.0), gap)); }

    /** From 0 to 1. */
    double share(Pattern p, long leg, Vec2 spot) {
        return leg >= legs(p.gapChunks()) ? 1 : Math.min(1, p.done(leg, spot) / total(p));
    }

    /** What is left to search, with the lane being flown. Null when nothing is. */
    Box rest(Pattern p, long leg) {
        long lane = (leg + 1) / 2;
        if (lane == 0) return this;
        if (lane >= lanes(p.gapChunks())) return null;
        int seen = (int) Math.floor((margin(p.gapChunks()) + (lane - 0.5) * p.gap()) / 16);
        return switch (p.first().turned(p.right() ? 1 : -1)) {
            case EAST -> new Box(left + seen, top, right, bottom);
            case WEST -> new Box(left, top, right - seen, bottom);
            case SOUTH -> new Box(left, top + seen, right, bottom);
            case NORTH -> new Box(left, top, right, bottom - seen);
        };
    }
}
