package dev.chxis.zenithpilot.core;

import com.zenith.mc.food.FoodRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * What a trip through the nether takes, next to what the account has. It only counts, nothing flies.
 *
 * <p>It always counts with land that nobody has loaded yet, because it can't know, and running out there is worse than having some left.
 *
 * @param blocks           overworld blocks to go
 * @param seconds          through the nether, with portals, landing and taking off
 * @param overworldSeconds the usual way
 * @param reach            overworld blocks that the rockets and elytras it has are enough for
 * @param better           what it does better with, but starts without
 * @param plain            full blocks within reach that aren't obsidian
 */
public record NetherTrip(double blocks, double seconds, double overworldSeconds, double reach, List<Need> needs, Need better, int plain) {
    /**
     * @param have  within reach
     * @param boxed more of it in shulker boxes, which it can't take out by itself
     * @param chests ender chests that it may mine for more of it
     */
    public record Need(String name, int need, int have, int boxed, int chests) {
        public Need(String name, int need, int have, int boxed) { this(name, need, have, boxed, 0); }
        public boolean enough() { return have + mined() >= need; }
        public int missing() { return Math.max(0, need - have - mined()); }
        /** What those give. */
        public int mined() { return chests * EnderChests.EACH; }
        /** What to say after "has 24", or nothing. */
        public String more() { return chests == 0 ? "" : String.format(Locale.ROOT, ", and %,d ender chests for %,d more", chests, mined()); }
    }

    /** Below this the portals take longer than the way. */
    public static final double WORTH = 30_000;
    private static final int SCALE = 8;
    private static final int TOTEMS = 3;
    /** Ordinary food. In the nether it eats whenever it isn't full. */
    private static final int FOOD = 16;
    /** For three portals, so that one can go wrong. Each takes 10 obsidian, and up to 4 other blocks for corners and a step. */
    public static final int OBSIDIAN = 30;
    private static final int FILL = 12;
    /** Enchanted apples or fire potions that are kept for lava. */
    private static final int EMERGENCY = 2;
    /**
     * For each nether block. 40 whole trips on a local server that had to make the land first, 39 of them about 12,000 blocks,
     * used 2 to 77 rockets with both take-offs, and every fifth more than 54. One of 84,000 blocks used 187. This asks for
     * 1.5 times what that fifth used, and for twice as many on the long one, as there was only one.
     */
    private static final double ROCKETS = 35 / 1000.0, WAITING = 0.12;
    /** Two take-offs, and as many spare ones. */
    private static final int ROCKETS_KEPT = 40;
    /** What one take-off uses at most before it glides on. */
    private static final int UP_AGAIN = 6;
    /** For each nether block. */
    private static final double SECONDS = 1 / 20.0 + WAITING;
    private static final double OVERWORLD_SPEED = 30, PORTALS = 8 * 60;
    /** Seconds one point of durability lasts without Unbreaking. Each level of it adds as much again. */
    private static final double POINT = 60 / 18.0 / 4;
    private static final int UNBREAKING = 3, NEW = 432, WORN = 40, SPARE = 100;
    /** With one less, three to four times as many flights ran out in the tests, where everything that can go wrong did. */
    private static final int ELYTRAS = 5;
    /** Landing twice, and something for a way that isn't straight. */
    private static final double LANDINGS = 120, DETOURS = 1.25;
    /**
     * What it really took on 2b2t: 13,100 blocks in 3.5 minutes with 33 rockets, 22,500 in about 3.5 with 32, 55,000 in about 7 with
     * about 90 and 105 durability, and 105,000 in 13.7 with about 180, 3.5 of them to find a way round something. That last time is only
     * the nether, without the portals. A line through four trips, none longer, so this is for telling and never for what it needs.
     */
    private static final double USUAL_START = 80, USUAL_SECONDS = 6.9 / 1000, USUAL_ROCKETS = 1.7 / 1000, USUAL_WEAR = 105 / 55_000.0;
    private static final int USUAL_TAKE_OFF = 2;
    /** The longest of them, in blocks. */
    public static final int LONGEST_TRIED = 105_000;
    /** What a new elytra with Unbreaking III lasts. */
    private static final double ELYTRA = (NEW - WORN) * (1 + UNBREAKING) * POINT;

    /** @param from,to in overworld blocks */
    public static NetherTrip of(double fromX, double fromZ, double toX, double toZ, List<Item> items) { return of(fromX, fromZ, toX, toZ, items, TOTEMS); }

    /** @param totems one more than it has to have left after the first one goes off */
    public static NetherTrip of(double fromX, double fromZ, double toX, double toZ, List<Item> items, int totems) { return of(fromX, fromZ, toX, toZ, items, totems, false); }
    /** @param mines whether it makes obsidian out of ender chests before it starts */
    public static NetherTrip of(double fromX, double fromZ, double toX, double toZ, List<Item> items, int totems, boolean mines) { return of(fromX, fromZ, toX, toZ, items, totems, false, mines); }

    /** Rockets for so many overworld blocks, before the first portal. */
    public static int rockets(double blocks) { return (int) Math.ceil(blocks / SCALE * ROCKETS - 1e-9) + ROCKETS_KEPT; }

    /** What is missing right before it goes into the nether, or null. */
    public static String missingAtPortal(double fromX, double fromZ, double toX, double toZ, List<Item> items, int totems) { return of(fromX, fromZ, toX, toZ, items, totems, true, false).missing(); }

    /** Whether it is enough for so many nether blocks back to the first portal, which still stands there. If it went out, it has to light it again. */
    public static boolean back(double nether, List<Item> items) {
        return count(items, NetherTrip::rocket) >= nether * ROCKETS + 20 && items.stream().mapToDouble(NetherTrip::life).sum() >= (nether * SECONDS + LANDINGS) * DETOURS
            && count(items, named("flint_and_steel")) > 0;
    }

    /** @param built the first portal stands. What landing and building it took is gone by then, so less is enough */
    private static NetherTrip of(double fromX, double fromZ, double toX, double toZ, List<Item> items, int totems, boolean built, boolean mines) {
        double blocks = Math.hypot(toX - fromX, toZ - fromZ), nether = blocks / SCALE;
        int rockets = count(items, NetherTrip::rocket);
        // In elytras that are new and have Unbreaking III, because that is what people count in.
        double wings = items.stream().mapToDouble(NetherTrip::life).sum() / ELYTRA;
        var needs = new ArrayList<Need>();
        Need obsidian = need("Obsidian", built ? OBSIDIAN - 10 : OBSIDIAN, items, named("obsidian"));
        if (mines && !obsidian.enough()) obsidian = new Need(obsidian.name(), obsidian.need(), obsidian.have(), obsidian.boxed(), EnderChests.of(items).usable());
        // It comes down once more for that.
        needs.add(need("Rockets", rockets(blocks) - (built ? 20 : 0) + (obsidian.chests() > 0 ? UP_AGAIN : 0), items, NetherTrip::rocket));
        boolean last = built && wings * ELYTRA >= (nether * SECONDS + LANDINGS) * DETOURS; // a bit worn by then, so not whole ones
        needs.add(new Need("Elytras, counted as new ones", elytras(nether), last ? elytras(nether) : (int) (wings + 1e-9), boxed(items, NetherTrip::good)));
        needs.add(new Need("Good elytras, with a spare", 2, count(items, NetherTrip::good), boxed(items, NetherTrip::good)));
        needs.add(obsidian);
        needs.add(together("Blocks to build with", built ? FILL - 4 : FILL, items, i -> Filler.is(i.name()), named("obsidian"), built ? OBSIDIAN - 10 : OBSIDIAN));
        needs.add(need("Flint and steel", 1, items, i -> i.name().equals("flint_and_steel") && i.left() >= (built ? 5 : 10)));
        needs.add(need("Diamond or netherite pickaxe", 1, items, i -> (i.name().equals("diamond_pickaxe") || i.name().equals("netherite_pickaxe")) && i.left() >= (built ? 100 : 200)));
        needs.add(need("Totems", totems, items, named("totem_of_undying")));
        needs.add(together("Golden apples", built ? 4 : 8, items, named("golden_apple"), named("enchanted_golden_apple"), EMERGENCY));
        needs.add(need("Enchanted golden apples or fire resistance", EMERGENCY, items, i -> i.name().equals("enchanted_golden_apple") || i.name().equals("potion") && String.valueOf(i.look().potion()).contains("fire_resistance")));
        needs.add(need("Food", built ? FOOD / 2 : FOOD, items, NetherTrip::food));
        double byRockets = Math.max(0, rockets - ROCKETS_KEPT) / ROCKETS, byWings = Math.max(0, wings * ELYTRA / DETOURS - LANDINGS) / SECONDS;
        return new NetherTrip(blocks, nether * SECONDS + PORTALS, blocks / OVERWORLD_SPEED, Math.min(byRockets, byWings) * SCALE, List.copyOf(needs),
                new Need("Good elytras", Math.max(Math.max(elytras(nether), 2) + 1, ELYTRAS), count(items, NetherTrip::good), boxed(items, NetherTrip::good)), count(items, i -> Filler.is(i.name())));
    }

    /** From where the account is, or null if it can't go from there. */
    public static NetherTrip from(PilotState s, List<Item> items, double x, double z) { return from(s, items, x, z, TOTEMS); }

    public static NetherTrip from(PilotState s, List<Item> items, double x, double z, int totems) { return from(s, items, x, z, totems, false); }

    /** @param mines see {@link #of(double, double, double, double, List, int, boolean)} */
    public static NetherTrip from(PilotState s, List<Item> items, double x, double z, int totems, boolean mines) {
        if (s == null || !s.online() || s.inQueue() || s.dimension() == null || s.dimension().endsWith("the_end")) return null;
        int scale = s.dimension().endsWith("the_nether") ? SCALE : 1;
        return of(s.x() * scale, s.z() * scale, x, z, items, totems, mines && scale == 1);
    }

    /** How long it probably takes. {@link #seconds} is for land that nobody has loaded. */
    public double usualSeconds() { return usualSeconds(blocks, false); }
    /** @param inside it is in the nether already, so the first portal is behind it */
    public static double usualSeconds(double blocks, boolean inside) { return (inside ? 0 : USUAL_START) + blocks * USUAL_SECONDS; }
    public int usualRockets() { return (int) Math.round(USUAL_TAKE_OFF + blocks * USUAL_ROCKETS); }
    /** Elytra durability with Unbreaking III. */
    public double usualWear() { return blocks * USUAL_WEAR; }

    /** For telling someone, or null. */
    public String missing() {
        return enough() ? null : needs.stream().filter(n -> !n.enough()).map(n -> n.missing() + " x " + n.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "));
    }

    public boolean enough() { return needs.stream().allMatch(Need::enough); }
    /** Enough obsidian stands in for other blocks, but when that is lost nothing does. */
    public boolean noBlocks() { return plain < BACK_BLOCKS; }
    /** A platform, and a bridge to the end of a tunnel. */
    private static final int BACK_BLOCKS = 16;
    public boolean worth() { return blocks >= WORTH; }

    private static int elytras(double nether) { return (int) Math.ceil((nether * SECONDS + LANDINGS) * DETOURS / ELYTRA); }

    /** Seconds in the air until it has to be changed. */
    private static double life(Item i) { return i.name().equals("elytra") ? Math.max(0, i.left() - WORN) * (1 + unbreaking(i)) * POINT : 0; }

    static int unbreaking(Item i) {
        return i.look().enchantments().stream().filter(e -> e.name().equals("unbreaking")).mapToInt(Item.Enchantment::level).map(l -> Math.clamp(l, 0, UNBREAKING)).findFirst().orElse(0);
    }

    /** @param instead does as well, as far as there are more than the kept ones */
    private static Need together(String name, int need, List<Item> items, Predicate<Item> what, Predicate<Item> instead, int kept) {
        int here = count(items, instead);
        return new Need(name, need, count(items, what) + Math.max(0, here - kept), boxed(items, what) + Math.max(0, boxed(items, instead) - Math.max(0, kept - here)));
    }

    /** Golden apples aren't meant for that, and what makes sick isn't either. */
    private static boolean food(Item i) {
        var f = FoodRegistry.REGISTRY.get(i.name());
        return f != null && f.isSafeFood() && !f.canAlwaysEat();
    }

    /** Those with stars are never used. */
    static boolean rocket(Item i) { return i.name().equals("firework_rocket") && !i.look().stars(); }
    private static boolean good(Item i) { return i.name().equals("elytra") && i.left() >= SPARE; }
    private static Predicate<Item> named(String name) { return i -> i.name().equals(name); }
    private static Need need(String name, int need, List<Item> items, Predicate<Item> what) { return new Need(name, need, count(items, what), boxed(items, what)); }
    private static int count(List<Item> items, Predicate<Item> what) { return items.stream().filter(what).mapToInt(Item::count).sum(); }
    private static int boxed(List<Item> items, Predicate<Item> what) { return items.stream().mapToInt(i -> count(i.look().inside(), what)).sum(); }
}
