package dev.chxis.zenithpilot.search;

import dev.chxis.zenithpilot.search.Squares.Place;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Looks at one square after the other. Needs about 15 MB, so it is only kept while there is work. */
final class Finder {
    /** Squares side by side are looked at one after the other, so most of the nine are here already. */
    private static final int KEPT = 24;

    private final Squares from;
    private final String dimension;
    private final Land land = new Land();
    private final Width width = new Width();
    private final TrailEnds ends = new TrailEnds(land, width);
    private final Patches patches = new Patches(land, width);
    private final Map<Place, byte[]> squares = new LinkedHashMap<>(KEPT * 2, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Place, byte[]> eldest) { return size() > KEPT; }
    };

    Finder(Squares from, String dimension) {
        this.from = from;
        this.dimension = dimension;
    }

    /** @param known the squares there are, so nothing is read in vain */
    List<Spot> look(Place at, Map<Place, String> known) {
        List<Spot> found = new ArrayList<>();
        byte[] middle = square(at, known);
        if (!hasOld(middle)) return found;
        land.around(at.x(), at.z());
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) {
            land.put(column, row, square(new Place(at.x() + column - 1, at.z() + row - 1), known));
        }
        width.measure(land);
        ends.find(found);
        patches.find(found);
        return found;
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
