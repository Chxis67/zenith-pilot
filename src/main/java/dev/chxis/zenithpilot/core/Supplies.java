package dev.chxis.zenithpilot.core;

import java.util.List;

/** When what it carries in the overworld is only enough for finding a place and landing. It only counts. */
public final class Supplies {
    /** A landing takes none, but a place that turns out bad takes up to 6 to get away from. Twice that. */
    private static final int ROCKETS = 12;
    /**
     * Elytra durability with Unbreaking III. With the elytra worn all the time it is 15 minutes, as it may have to wait for the day
     * first. While a chestplate saves it, it is 5 minutes of wearing it, for the way down, and hours of waiting.
     */
    private static final double WORN = Way.WORN / 4, SAVED = Way.WORN / 12;
    /** So much has to be there before it goes on after it landed because of that. */
    private static final int ROCKETS_AGAIN = 30;
    private static final double WEAR_AGAIN = 60;

    private Supplies() { }

    /**
     * @param limit  percent of its durability at which an elytra isn't good any more
     * @param fewest good elytras with fewer of which it logs out, so the last ones of those don't count
     * @param saves  whether a chestplate saves the elytra
     * @param again  whether it landed because of this and wants to go on
     * @return what has nearly run out, or null
     */
    public static String low(List<Item> items, double limit, int fewest, boolean saves, boolean again) {
        int rockets = items.stream().filter(NetherTrip::rocket).mapToInt(Item::count).sum();
        if (rockets < (again ? ROCKETS_AGAIN : ROCKETS + 1)) return "only " + rockets + (rockets == 1 ? " rocket" : " rockets") + " left";
        boolean plate = saves && items.stream().anyMatch(i -> i.name().endsWith("_chestplate"));
        double[] each = items.stream().filter(i -> i.name().equals("elytra") && i.most() > 0).mapToDouble(i -> Math.max(0, i.left() - i.most() * limit / 100) * (1 + NetherTrip.unbreaking(i)) / 4).filter(d -> d > 0).sorted().toArray();
        double wear = 0;
        for (int i = 0; i <= each.length - Math.max(1, fewest); i++) wear += each[i];
        if (wear >= (plate ? SAVED : WORN) + (again ? WEAR_AGAIN : 0)) return null;
        return each.length == 0 ? "no good elytra left" : each.length < fewest ? "only " + each.length + " good " + (each.length == 1 ? "elytra" : "elytras") + " left"
            : (each.length == 1 ? "only the last elytra left, good" : "only " + each.length + " good elytras left, good") + " for about " + Math.max(1, Math.round(wear / Way.WORN * 60)) + " minutes of wearing " + (each.length == 1 ? "it" : "them");
    }
}
