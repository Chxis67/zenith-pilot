package dev.chxis.zenithpilot.core;

import java.util.List;
import java.util.Locale;
import java.util.function.DoubleFunction;

/**
 * Whether to go to a place through the nether or the overworld, for who only gives the place. It decides nothing by speed alone: the
 * nether takes two portals, about 20 obsidian and two enchanted apples, and is more dangerous, so a few minutes aren't worth it.
 *
 * @param why one sentence for people, or empty when there was nothing to choose
 */
public record Choice(boolean nether, String why) {
    /** Blocks from which on it takes the nether, until someone changes it. */
    public static final int USUAL = 15_000;
    /** As it always was: from the nether, in the End, or when it isn't known where the account is. */
    public static final Choice NONE = new Choice(false, "");

    /**
     * @param way     through the overworld, or null when the account isn't there
     * @param trip    through the nether, or null
     * @param refused why it can't go through the nether, or null
     * @param from    blocks from which on it is worth it
     * @param time    seconds as text
     */
    public static Choice of(Way way, NetherTrip trip, String refused, int from, DoubleFunction<String> time) {
        if (way == null || trip == null) return NONE;
        String over = "Through the overworld, about " + time.apply(way.seconds()) + ". ";
        if (way.blocks() < from) return new Choice(false, over + String.format(Locale.ROOT, "It takes the nether from %,d blocks on.", from));
        List<NetherTrip.Need> missing = trip.needs().stream().filter(n -> !n.enough()).toList();
        if (!missing.isEmpty()) {
            var n = missing.getFirst();
            return new Choice(false, over + String.format(Locale.ROOT, "It is short of %s for the nether: it has %,d and needs %,d%s.", n.name().split(",")[0].toLowerCase(Locale.ROOT), n.have(), n.need(),
                missing.size() == 1 ? "" : ", and " + (missing.size() - 1) + " more " + (missing.size() == 2 ? "thing is" : "things are") + " missing"));
        }
        if (refused != null) return new Choice(false, over + "Not the nether: " + refused);
        return new Choice(true, "Through the nether, usually about " + time.apply(trip.usualSeconds()) + " instead of " + time.apply(way.seconds()) + ".");
    }
}
