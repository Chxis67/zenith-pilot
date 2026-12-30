package dev.chxis.zenithpilot.ground;

import java.util.HashMap;
import java.util.Map;

/** Flat ground at Y 63, with what is put on it. Known only near the middle. */
class Flat implements Blocks {
    final Map<Cell, Kind> set = new HashMap<>();

    void set(int x, int y, int z, Kind k) { set.put(new Cell(x, y, z), k); }

    @Override public Kind at(int x, int y, int z) {
        Kind k = set.get(new Cell(x, y, z));
        return k != null ? k : y < 64 ? Kind.GROUND : Kind.AIR;
    }

    @Override public int top(int x, int z) {
        if (Math.max(Math.abs(x), Math.abs(z)) > 80) return Integer.MIN_VALUE;
        int top = 64;
        for (int y = 64; y < 90; y++) if (at(x, y, z) != Kind.AIR) top = y + 1;
        return top;
    }
}
