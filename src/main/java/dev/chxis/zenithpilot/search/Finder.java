package dev.chxis.zenithpilot.search;

import dev.chxis.zenithpilot.search.Squares.Place;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Looks at one square after the other. Needs about 15 MB, so it is only kept while there is work. */
final class Finder {
    private final Around around;
    private final Width width = new Width();
    private final TrailEnds ends;
    private final Patches patches;

    Finder(Squares from, String dimension) {
        around = new Around(from, dimension);
        ends = new TrailEnds(around.land, width);
        patches = new Patches(around.land, width);
    }

    /** @param known the squares there are, so nothing is read in vain */
    List<Spot> look(Place at, Map<Place, String> known) {
        List<Spot> found = new ArrayList<>();
        if (!around.look(at, known)) return found;
        width.measure(around.land);
        ends.find(found);
        patches.find(found);
        return found;
    }
}
