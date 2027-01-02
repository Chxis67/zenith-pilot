package dev.chxis.zenithpilot.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SuppliesTest {
    private static Item elytra(int left, int unbreaking) { return new Item(9, "elytra", 1, left, 432, new Item.Look(null, false, 0, List.of(new Item.Enchantment("unbreaking", unbreaking)), null, -1, null, 0, List.of())); }
    private static List<Item> bag(int rockets, boolean plate, Item... elytras) {
        var all = new ArrayList<>(List.of(elytras));
        if (rockets > 0) all.add(new Item(13, "firework_rocket", rockets, 0, 0));
        if (plate) all.add(new Item(14, "netherite_chestplate", 1, 500, 592));
        return all;
    }
    private static String low(List<Item> items, int fewest) { return Supplies.low(items, 4, fewest, true, false); }

    @Test void countsRockets() {
        assertNull(low(bag(13, true, elytra(432, 3)), 1));
        assertEquals("only 12 rockets left", low(bag(12, true, elytra(432, 3)), 1));
        assertEquals("only 1 rocket left", low(bag(1, true, elytra(432, 3)), 1));
        assertEquals("only 0 rockets left", low(bag(0, true, elytra(432, 3)), 1));
    }

    @Test void countsWhatIsLeftOfTheElytras() {
        assertNull(low(bag(64, true, elytra(108, 3)), 1));
        assertEquals("only the last elytra left, good for about 5 minutes of wearing it", low(bag(64, true, elytra(106, 3)), 1));
        // Worn all the time it goes sooner.
        assertNull(low(bag(64, false, elytra(290, 3)), 1));
        assertNotNull(low(bag(64, false, elytra(280, 3)), 1));
        assertNotNull(low(bag(64, false, elytra(432, 0)), 1), "without Unbreaking it lasts a quarter of that");
        assertNull(low(bag(64, false, elytra(200, 3), elytra(200, 3)), 1));
        assertEquals("no good elytra left", low(bag(64, true, elytra(17, 3)), 1));
    }

    /** It logs out with fewer than those, so they don't help. */
    @Test void keepsThoseItLeavesWith() {
        assertNotNull(low(bag(64, true, elytra(60, 3), elytra(432, 3)), 2));
        assertNull(low(bag(64, true, elytra(432, 3), elytra(432, 3)), 2));
        assertEquals("only 1 good elytra left", low(bag(64, true, elytra(432, 3)), 2));
    }

    @Test void takesMoreToGoOn() {
        assertNotNull(Supplies.low(bag(29, true, elytra(432, 3)), 4, 1, true, true));
        assertNull(Supplies.low(bag(30, true, elytra(432, 3)), 4, 1, true, true));
        assertNotNull(Supplies.low(bag(64, true, elytra(120, 3)), 4, 1, true, true));
    }
}
