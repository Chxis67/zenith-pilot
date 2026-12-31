package dev.chxis.zenithpilot.ground;

import java.util.List;

/** Whether two places are in the same cave: free blocks all the way, round any corner. */
public final class Room {
    /** Blocks to each side, and free blocks after which it is one large cave, whatever else there is. */
    private static final int R = 32, N = 2 * R + 1, LARGE = 40_000;

    private Room() { }

    public static boolean shares(Blocks b, Cell from, List<Cell> others) {
        var in = others.stream().filter(c -> Math.abs(c.x() - from.x()) <= R && Math.abs(c.y() - from.y()) <= R && Math.abs(c.z() - from.z()) <= R).toList();
        if (in.isEmpty()) return false;
        var seen = new java.util.BitSet(N * N * N);
        var open = new java.util.ArrayDeque<Cell>();
        seen.set(at(from, from));
        open.add(from);
        for (int n = 0; !open.isEmpty(); n++) {
            Cell c = open.remove();
            if (n > LARGE || in.contains(c)) return true;
            for (Side s : Side.values()) {
                Cell to = c.to(s);
                if (Math.abs(to.x() - from.x()) > R || Math.abs(to.y() - from.y()) > R || Math.abs(to.z() - from.z()) > R || seen.get(at(from, to))) continue;
                seen.set(at(from, to));
                Kind k = b.at(to);
                if (k.free() || k == Kind.PORTAL) open.add(to);
            }
        }
        return false;
    }

    private static int at(Cell from, Cell c) { return ((c.x() - from.x() + R) * N + c.y() - from.y() + R) * N + c.z() - from.z() + R; }
}
