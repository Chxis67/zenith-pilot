package dev.chxis.zenithpilot.search;

import dev.chxis.zenithpilot.search.Squares.Place;

import java.util.LinkedHashMap;
import java.util.Map;

/** Reads a square and the eight around it, one after the other. Needs about 2 MB, so it is only kept while there is work. */
final class Around {
    /** Squares side by side are looked at one after the other, so most of the nine are here already. */
    private static final int KEPT = 24;

    final Land land = new Land();
    private final Squares from;
    private final String dimension;
    private final Map<Place, byte[]> squares = new LinkedHashMap<>(KEPT * 2, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Place, byte[]> eldest) { return size() > KEPT; }
    };

    Around(Squares from, String dimension) {
        this.from = from;
        this.dimension = dimension;
    }

    /** @param known the squares there are, so nothing is read in vain. @return false when nothing in it is old, and then the land isn't there */
    boolean look(Place at, Map<Place, String> known) {
        if (!hasOld(square(at, known))) return false;
        land.around(at.x(), at.z());
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) {
            land.put(column, row, square(new Place(at.x() + column - 1, at.z() + row - 1), known));
        }
        return true;
    }

    /** Changes when a square or one around it does. */
    static int stamp(Place at, Map<Place, String> stamps) {
        int all = 1;
        for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            String stamp = stamps.get(new Place(at.x() + x, at.z() + z));
            all = all * 31 + (stamp == null ? 0 : stamp.hashCode());
        }
        return all;
    }

    private byte[] square(Place at, Map<Place, String> known) {
        if (!known.containsKey(at)) return null;
        byte[] square = squares.get(at);
        if (square == null && (square = from.square(dimension, at)) != null) squares.put(at, square);
        return square;
    }

    private static boolean hasOld(byte[] square) {
        if (square != null) for (byte cell : square) if (cell >= Squares.OLD) return true;
        return false;
    }
}
