package dev.chxis.zenithpilot.task;

import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.NetherTrip;
import dev.chxis.zenithpilot.core.Way;

import java.util.List;
import java.util.Locale;

/** One short line about what a way takes, the same on the website and in Discord. */
public final class Takes {
    private Takes() { }

    /**
     * Empty when it isn't known what the account has.
     * @param saves see {@link dev.chxis.zenithpilot.core.Pilot#savesElytra}
     */
    public static String line(Way w, List<Item> items, boolean saves) {
        if (w.needs().isEmpty()) return "";
        return String.format(Locale.ROOT, "%s about %,d of its %,d elytra durability, and %s.", w.plate() ? "It glides, so that takes" : !saves ? "Saving the elytra is turned off, so that takes" : "It has no chestplate to save the elytra with, so that takes",
            Math.max(1, Math.round(w.wear())), (int) w.durability(), w.climb() > 0 ? "about " + w.climb() + " rockets to get up" : "almost no rockets") + after(items, w.wear(), saves);
    }

    public static String line(NetherTrip t, List<Item> items, boolean saves) {
        return String.format(Locale.ROOT, "Usually about %s and %,d rockets. To be safe it counts with %s and %,d rockets.", Times.text(t.usualSeconds()), t.usualRockets(), Times.text(t.seconds()), NetherTrip.rockets(t.blocks()))
            + after(items, t.usualWear(), saves);
    }

    /** What it does there has no end, so there is no total for it. */
    private static String after(List<Item> items, double used, boolean saves) {
        double left = Way.lasts(items, used, saves);
        return left < 60 ? "" : " After that its elytras last about " + (left < 2 * 3600 || left >= 48 * 3600 ? Times.text(left) : Math.round(left / 3600) + " hours") + " in the overworld.";
    }
}
