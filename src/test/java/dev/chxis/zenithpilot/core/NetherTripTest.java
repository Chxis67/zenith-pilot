package dev.chxis.zenithpilot.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NetherTripTest {
    private static Item elytra(int left, int unbreaking) {
        var e = unbreaking == 0 ? List.<Item.Enchantment>of() : List.of(new Item.Enchantment("unbreaking", unbreaking));
        return new Item(9, "elytra", 1, left, 432, new Item.Look(null, true, 0, e, null, -1, null, 0, List.of()));
    }

    private static NetherTrip.Need need(NetherTrip t, String name) { return t.needs().stream().filter(n -> n.name().startsWith(name)).findFirst().orElseThrow(); }

    private static List<Item> kit(int rockets) {
        return new ArrayList<>(List.of(elytra(432, 3), elytra(432, 3), new Item(12, "firework_rocket", rockets, 0, 0), new Item(13, "obsidian", 30, 0, 0), new Item(14, "netherrack", 6, 0, 0),
                new Item(15, "cobblestone", 6, 0, 0), new Item(16, "flint_and_steel", 1, 64, 64), new Item(17, "netherite_pickaxe", 1, 2000, 2031), new Item(45, "totem_of_undying", 1, 0, 0)));
    }

    private static List<Item> all(int rockets) {
        var l = kit(rockets);
        l.addAll(List.of(new Item(18, "totem_of_undying", 1, 0, 0), new Item(21, "totem_of_undying", 1, 0, 0), new Item(19, "golden_apple", 8, 0, 0), new Item(20, "enchanted_golden_apple", 2, 0, 0), new Item(22, "cooked_beef", 16, 0, 0)));
        return l;
    }

    @Test void enoughForTheTripAndWhatIsMissing() {
        NetherTrip t = NetherTrip.of(0, 0, 80_000, 0, all(390));
        assertTrue(t.enough(), t.toString());
        assertEquals(390, need(t, "Rockets").need());
        assertEquals(80_000, t.reach(), 1);
        assertTrue(t.seconds() < t.overworldSeconds());
        t = NetherTrip.of(0, 0, 80_000, 0, kit(389));
        assertFalse(t.enough());
        assertEquals(1, need(t, "Rockets").missing());
        assertEquals(2, need(t, "Totems").missing(), "one goes off, and two have to be left");
        assertEquals(5, need(NetherTrip.of(0, 0, 80_000, 0, kit(389), 5), "Totems").need());
        assertEquals(8, need(t, "Golden apples").missing());
        assertFalse(NetherTrip.of(0, 0, 10_000, 0, all(390)).worth());
    }

    /** What it says it can reach has to agree with what it asks for. */
    @Test void reachFitsTheNeeds() {
        for (int rockets : new int[]{0, 64, 100, 390, 1000, 2000, 4000}) {
            double reach = NetherTrip.of(0, 0, 1, 0, all(rockets)).reach();
            if (reach > 100) assertTrue(NetherTrip.of(0, 0, reach - 50, 0, all(rockets)).enough(), rockets + " rockets, " + reach);
            assertFalse(NetherTrip.of(0, 0, reach + 400, 0, all(rockets)).enough(), rockets + " rockets, " + reach);
        }
    }

    /** One more than needed is only advice. */
    /** Spare obsidian does as well for building, but when it is lost there is nothing left for the way back. */
    @Test void saysThatItHasNoPlainBlocks() {
        var items = new java.util.ArrayList<>(all(700));
        items.removeIf(i -> Filler.is(i.name()));
        assertTrue(NetherTrip.of(0, 0, 40_000, 0, items).noBlocks());
        items.add(some("cobblestone", 15));
        assertTrue(NetherTrip.of(0, 0, 40_000, 0, items).noBlocks());
        items.add(some("blackstone", 1));
        assertFalse(NetherTrip.of(0, 0, 40_000, 0, items).noBlocks());
    }

    @Test void betterWithOneMoreElytra() {
        var trip = NetherTrip.of(0, 0, 40_000, 0, all(700));
        assertTrue(trip.enough());
        assertEquals(5, trip.better().need());
        assertEquals(7, NetherTrip.of(0, 0, 250_000, 0, all(700)).better().need());
        assertEquals(2, trip.better().have());
    }

    @Test void countsWhatElytrasAreWorth() {
        // Without Unbreaking an elytra is used up four times as fast, and one that is nearly worn out is no good at all.
        assertEquals(4, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(432, 3), elytra(432, 3), elytra(432, 3), elytra(432, 3))), "Elytras, counted").have());
        assertEquals(1, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(432, 0), elytra(432, 0), elytra(432, 0), elytra(432, 0))), "Elytras, counted").have());
        assertEquals(0, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(30, 3), elytra(40, 3))), "Elytras, counted").have());
        assertEquals(1, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(432, 3), elytra(99, 3))), "Good elytras").have());
    }

    private static int blocks(Item... items) { return need(NetherTrip.of(0, 0, 1, 0, List.of(items)), "Blocks").have(); }
    private static Item some(String name, int count) { return new Item(10, name, count, 0, 0); }

    @Test void anyFullBlockWillDo() {
        assertEquals(20, blocks(some("oak_planks", 20)));
        assertEquals(20, blocks(some("red_wool", 20)));
        assertEquals(15, blocks(some("end_stone", 5), some("glass", 5), some("white_terracotta", 5), some("sand", 64), some("ender_chest", 9), some("diamond_block", 9)));
        assertEquals(34, blocks(some("ender_chest", 9), some("obsidian", 64)));
        assertEquals(44, blocks(some("oak_log", 10), some("obsidian", 64)));
        assertEquals(0, blocks(some("obsidian", 30)));
        assertEquals(0, blocks());
        assertEquals(12, need(NetherTrip.of(0, 0, 1, 0, List.of(some("obsidian", 30))), "Blocks").missing(), "42 obsidian are enough for everything");
    }

    /** What the owner packed for the first one. */
    @Test void aBagWithoutBlocksAndNormalApples() {
        var bag = new ArrayList<>(List.of(elytra(432, 3), elytra(432, 3), elytra(432, 3), elytra(432, 3), some("firework_rocket", 774), some("obsidian", 64), some("enchanted_golden_apple", 64), some("golden_carrot", 64),
            some("totem_of_undying", 4), new Item(16, "flint_and_steel", 1, 64, 64), new Item(17, "netherite_pickaxe", 1, 2000, 2031), new Item(18, "netherite_chestplate", 1, 500, 592), some("ender_chest", 8), new Item(19, "netherite_sword", 1, 2000, 2031)));
        NetherTrip t = NetherTrip.of(0, 0, 50_000, 0, bag);
        assertTrue(t.enough(), t.toString());
        assertEquals(62, need(t, "Golden apples").have(), "two are for lava");
        assertEquals(34, need(t, "Blocks").have());
        bag.removeIf(i -> i.name().equals("enchanted_golden_apple"));
        bag.add(some("enchanted_golden_apple", 9));
        assertEquals(1, need(NetherTrip.of(0, 0, 50_000, 0, bag), "Golden apples").missing());
    }

    /** Only when it mines them, and only when it has to. */
    @Test void enderChestsCountAsObsidian() {
        var bag = all(300);
        bag.replaceAll(i -> i.name().equals("obsidian") ? new Item(13, "obsidian", 24, 0, 0) : i.name().equals("netherrack") ? new Item(14, "netherrack", 12, 0, 0) : i);
        bag.add(new Item(23, "ender_chest", 60, 0, 0));
        var off = NetherTrip.of(0, 0, 50_000, 0, bag, 3);
        assertEquals("6 x obsidian", off.missing());
        assertEquals("", need(off, "Obsidian").more());
        var on = NetherTrip.of(0, 0, 50_000, 0, bag, 3, true);
        assertNull(on.missing());
        assertEquals(24, need(on, "Obsidian").have(), "what is in the bag is told as it is");
        assertEquals(", and 58 ender chests for 464 more", need(on, "Obsidian").more());
        assertEquals(need(off, "Rockets").need() + 6, need(on, "Rockets").need(), "one more take-off");
        bag.replaceAll(i -> i.name().equals("obsidian") ? new Item(13, "obsidian", 30, 0, 0) : i);
        assertEquals(NetherTrip.of(0, 0, 50_000, 0, bag, 3), NetherTrip.of(0, 0, 50_000, 0, bag, 3, true), "enough, so nothing is different");
        bag.removeIf(i -> i.name().equals("netherite_pickaxe") || i.name().equals("obsidian"));
        assertTrue(NetherTrip.of(0, 0, 50_000, 0, bag, 3, true).missing().contains("30 x obsidian"), "no pickaxe for it");
    }

    @Test void ordinaryFoodIsNeededToo() {
        var bag = all(390);
        bag.removeIf(i -> i.name().equals("cooked_beef"));
        assertEquals("16 x food", NetherTrip.of(0, 0, 80_000, 0, bag).missing(), "apples are for emergencies");
        bag.add(some("rotten_flesh", 64));
        assertEquals(16, need(NetherTrip.of(0, 0, 80_000, 0, bag), "Food").missing());
        bag.add(some("golden_carrot", 16));
        assertNull(NetherTrip.of(0, 0, 80_000, 0, bag).missing());
    }

    /** Whoever had just enough at the start has enough after the first portal, but not after much more than that. */
    @Test void atTheFirstPortalLessIsEnough() {
        var bag = List.of(elytra(420, 3), elytra(415, 3), some("firework_rocket", 375), some("obsidian", 20), some("netherrack", 8), new Item(16, "flint_and_steel", 1, 63, 64), new Item(17, "netherite_pickaxe", 1, 1900, 2031),
            some("totem_of_undying", 3), some("enchanted_golden_apple", 8), some("cooked_beef", 9));
        assertNotNull(NetherTrip.of(0, 0, 80_000, 0, bag).missing());
        assertNull(NetherTrip.missingAtPortal(0, 0, 80_000, 0, bag, 3));
        assertTrue(NetherTrip.missingAtPortal(0, 0, 90_000, 0, bag, 3).contains("rockets"));
        assertEquals("1 x totems", NetherTrip.missingAtPortal(0, 0, 80_000, 0, bag, 4));
    }

    @Test void boxesAreCountedApart() {
        var box = new Item(20, "shulker_box", 1, 0, 0, new Item.Look(null, false, 0, List.of(), null, -1, null, 0, List.of(new Item(0, "firework_rocket", 64, 0, 0), new Item(1, "firework_rocket", 64, 0, 0))));
        var need = need(NetherTrip.of(0, 0, 80_000, 0, List.of(box, new Item(12, "firework_rocket", 10, 0, 0))), "Rockets");
        assertEquals(10, need.have());
        assertEquals(128, need.boxed());
        var potion = new Item(21, "potion", 1, 0, 0, new Item.Look(null, false, 0, List.of(), "long_fire_resistance", -1, null, 0, List.of()));
        assertEquals(1, need(NetherTrip.of(0, 0, 1, 0, List.of(potion, new Item(22, "potion", 1, 0, 0))), "Enchanted").have());
    }

    @Test void rocketsWithStarsDontCount() {
        var stars = new Item(12, "firework_rocket", 640, 0, 0, new Item.Look(null, false, 0, List.of(), null, -1, null, 3, List.of(), true));
        assertEquals(10, need(NetherTrip.of(0, 0, 80_000, 0, List.of(stars, new Item(13, "firework_rocket", 10, 0, 0))), "Rockets").have());
    }

    @Test void onlyFromWhereItCanStart() {
        assertNull(NetherTrip.from(null, List.of(), 0, 0));
        assertNull(NetherTrip.from(at("minecraft:the_end", true), List.of(), 0, 0));
        assertNull(NetherTrip.from(at("minecraft:overworld", false), List.of(), 0, 0));
        assertEquals(1000, NetherTrip.from(at("minecraft:overworld", true), List.of(), 0, 0).blocks(), 1e-6);
        assertEquals(8000, NetherTrip.from(at("minecraft:the_nether", true), List.of(), 0, 0).blocks(), 1e-6);
    }

    private static PilotState at(String dimension, boolean online) {
        return new PilotState("Some_One", online, false, 0, false, true, false, dimension, 1000, 210, 0, 0, 31, 18, 20, 6, 390, 640, 1, "", "");
    }
}
