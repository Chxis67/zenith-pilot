package dev.chxis.zenithpilot.core;

import dev.chxis.zenithpilot.core.NetherTrip.Need;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * What flying somewhere through the overworld takes, next to what the account has. It only counts, nothing flies.
 *
 * <p>Up there it glides in waves without rockets, and wears the chestplate almost all the time, so it uses very little.
 *
 * @param blocks     overworld blocks to go
 * @param wear       elytra durability it may take
 * @param durability what its elytras have until the last one is used up, as if all had Unbreaking III
 * @param climb      rockets to get up there
 * @param plate      whether it saves the elytra with a chestplate: it has one, and that isn't turned off
 * @param needs      empty when it isn't known what the account has
 */
public record Way(double blocks, double seconds, double wear, double durability, int climb, boolean plate, List<Need> needs) {
    /**
     * Durability an hour with the chestplate on. A bad evening on 2b2t cost 70 in a little less than three hours, before most of the
     * reasons for it were mended. Since then it is probably about 10, but that is only worked out from logs, so this counts with the bad evening.
     */
    public static final double SAVED = 25;
    /** An hour with the elytra worn all the time, with Unbreaking III. Measured as 18 a minute. */
    public static final double WORN = 18 * 60;
    /** The usual settings: it flies at 460 and up, and a rocket takes it at least 30 up. */
    private static final int TOP = 464, UP = 30;
    /** Kept for emergencies. How many of them a flight really uses was never counted. */
    private static final int KEPT = 16;
    /** An elytra is changed at 4 %, which is 17 of 432. */
    private static final int WORN_OUT = 18;
    private static final int UNBREAKING = 3;

    /**
     * From where the account is, or null when it isn't in the overworld.
     * @param saves see {@link Pilot#savesElytra}
     */
    public static Way from(PilotState s, List<Item> items, double x, double z, double pace, boolean saves) {
        return in(s) ? of(s, items, Math.hypot(x - s.x(), z - s.z()), pace, saves) : null;
    }

    /** For so many blocks from here on, or null when it isn't in the overworld. */
    public static Way of(PilotState s, List<Item> items, double blocks, double pace, boolean saves) {
        if (!in(s) || !Double.isFinite(blocks)) return null;
        double seconds = blocks / Math.max(1, pace);
        boolean plate = saves && plate(items);
        double wear = seconds / 3600 * (plate ? SAVED : WORN), durability = durability(items);
        double low = TOP - (Double.isFinite(s.y()) ? s.y() : 64);
        // In the air it is up already, or it was told to fly lower.
        int climb = low > 0 && !s.gliding() ? (int) Math.ceil(low / UP) : 0;
        var needs = new ArrayList<Need>();
        // Nothing at all only means that the inventory isn't here yet.
        if (!items.isEmpty()) {
            needs.add(new Need("Rockets", climb + KEPT, rockets(items), boxed(items).mapToInt(b -> rockets(b)).sum()));
            needs.add(new Need("Elytra durability", (int) Math.ceil(wear), (int) durability, (int) boxed(items).mapToDouble(Way::durability).sum()));
        }
        return new Way(blocks, seconds, wear, durability, climb, plate, List.copyOf(needs));
    }

    public boolean enough() { return needs.stream().allMatch(Need::enough); }

    /** For telling someone, or null. */
    public String missing() {
        return enough() ? null : needs.stream().filter(n -> !n.enough()).map(n -> String.format(Locale.ROOT, "%,d more %s", n.missing(), n.name().toLowerCase(Locale.ROOT))).collect(Collectors.joining(" and "));
    }

    /** Seconds the elytras last in the overworld after so much durability is used. */
    public static double lasts(List<Item> items, double used, boolean saves) { return Math.max(0, durability(items) - used) / (saves && plate(items) ? SAVED : WORN) * 3600; }

    private static boolean in(PilotState s) { return s != null && s.online() && !s.inQueue() && s.dimension() != null && s.dimension().endsWith("overworld"); }

    private static boolean plate(List<Item> items) { return items.stream().anyMatch(i -> i.name().endsWith("_chestplate")); }

    private static double durability(List<Item> items) {
        return items.stream().filter(i -> i.name().equals("elytra")).mapToDouble(i -> Math.max(0, i.left() - WORN_OUT) * (1.0 + NetherTrip.unbreaking(i)) / (1 + UNBREAKING)).sum();
    }

    private static int rockets(List<Item> items) { return items.stream().filter(NetherTrip::rocket).mapToInt(Item::count).sum(); }
    private static java.util.stream.Stream<List<Item>> boxed(List<Item> items) { return items.stream().map(i -> i.look().inside()); }
}
