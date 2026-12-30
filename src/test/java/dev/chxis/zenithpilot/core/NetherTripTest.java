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
        return new ArrayList<>(List.of(elytra(432, 3), elytra(432, 3), new Item(12, "firework_rocket", rockets, 0, 0), new Item(13, "obsidian", 30, 0, 0), new Item(14, "netherrack", 20, 0, 0),
                new Item(15, "cobblestone", 12, 0, 0), new Item(16, "flint_and_steel", 1, 64, 64), new Item(17, "netherite_pickaxe", 1, 2000, 2031), new Item(45, "totem_of_undying", 1, 0, 0)));
    }

    private static List<Item> all(int rockets) {
        var l = kit(rockets);
        l.addAll(List.of(new Item(18, "totem_of_undying", 1, 0, 0), new Item(21, "totem_of_undying", 1, 0, 0), new Item(19, "golden_apple", 8, 0, 0), new Item(20, "enchanted_golden_apple", 2, 0, 0)));
        return l;
    }

    @Test void enoughForTheTripAndWhatIsMissing() {
        NetherTrip t = NetherTrip.of(0, 0, 80_000, 0, all(334));
        assertTrue(t.enough(), t.toString());
        assertEquals(334, need(t, "Rockets").need());
        assertEquals(80_000, t.reach(), 1);
        assertTrue(t.seconds() < t.overworldSeconds());
        t = NetherTrip.of(0, 0, 80_000, 0, kit(333));
        assertFalse(t.enough());
        assertEquals(1, need(t, "Rockets").missing());
        assertEquals(2, need(t, "Totems").missing(), "one goes off, and two have to be left");
        assertEquals(5, need(NetherTrip.of(0, 0, 80_000, 0, kit(333), 5), "Totems").need());
        assertEquals(8, need(t, "Golden apples").missing());
        assertFalse(NetherTrip.of(0, 0, 10_000, 0, all(334)).worth());
    }

    /** What it says it can reach has to agree with what it asks for. */
    @Test void reachFitsTheNeeds() {
        for (int rockets : new int[]{0, 64, 100, 334, 1000, 2000, 4000}) {
            double reach = NetherTrip.of(0, 0, 1, 0, all(rockets)).reach();
            if (reach > 100) assertTrue(NetherTrip.of(0, 0, reach - 50, 0, all(rockets)).enough(), rockets + " rockets, " + reach);
            assertFalse(NetherTrip.of(0, 0, reach + 400, 0, all(rockets)).enough(), rockets + " rockets, " + reach);
        }
    }

    @Test void countsWhatElytrasAreWorth() {
        // Without Unbreaking an elytra is used up four times as fast, and one that is nearly worn out is no good at all.
        assertEquals(4, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(432, 3), elytra(432, 3), elytra(432, 3), elytra(432, 3))), "Elytras, counted").have());
        assertEquals(1, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(432, 0), elytra(432, 0), elytra(432, 0), elytra(432, 0))), "Elytras, counted").have());
        assertEquals(0, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(30, 3), elytra(40, 3))), "Elytras, counted").have());
        assertEquals(1, need(NetherTrip.of(0, 0, 1, 0, List.of(elytra(432, 3), elytra(99, 3))), "Good elytras").have());
    }

    @Test void boxesAreCountedApart() {
        var box = new Item(20, "shulker_box", 1, 0, 0, new Item.Look(null, false, 0, List.of(), null, -1, null, 0, List.of(new Item(0, "firework_rocket", 64, 0, 0), new Item(1, "firework_rocket", 64, 0, 0))));
        var need = need(NetherTrip.of(0, 0, 80_000, 0, List.of(box, new Item(12, "firework_rocket", 10, 0, 0))), "Rockets");
        assertEquals(10, need.have());
        assertEquals(128, need.boxed());
        var potion = new Item(21, "potion", 1, 0, 0, new Item.Look(null, false, 0, List.of(), "long_fire_resistance", -1, null, 0, List.of()));
        assertEquals(1, need(NetherTrip.of(0, 0, 1, 0, List.of(potion, new Item(22, "potion", 1, 0, 0))), "Enchanted").have());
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
