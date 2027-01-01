package dev.chxis.zenithpilot.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChoiceTest {
    private static final PilotState HERE = new PilotState("Some_One", true, false, 0, false, true, false, "overworld", 0, 500, 0, 0, 30, 20, 20, 5, 400, 640, 5, "", "");

    private static List<Item> kit(int obsidian) {
        var l = new ArrayList<Item>();
        var wings = new Item.Look(null, true, 0, List.of(new Item.Enchantment("unbreaking", 3)), null, -1, null, 0, List.of());
        for (int i = 9; i < 14; i++) l.add(new Item(i, "elytra", 1, 432, 432, wings));
        l.addAll(List.of(new Item(14, "firework_rocket", 640, 0, 0), new Item(15, "cobblestone", 64, 0, 0), new Item(16, "flint_and_steel", 1, 64, 64), new Item(17, "netherite_pickaxe", 1, 2000, 2031),
            new Item(18, "totem_of_undying", 5, 0, 0), new Item(19, "golden_apple", 64, 0, 0), new Item(20, "enchanted_golden_apple", 9, 0, 0), new Item(21, "cooked_beef", 64, 0, 0), new Item(6, "netherite_chestplate", 1, 9, 9)));
        if (obsidian > 0) l.add(new Item(22, "obsidian", obsidian, 0, 0));
        return l;
    }

    private static Choice choose(double blocks, List<Item> items, String refused, int from) {
        return Choice.of(Way.from(HERE, items, blocks, 0, 30, true), NetherTrip.from(HERE, items, blocks, 0), refused, from, s -> Math.round(s / 60) + " min");
    }

    @Test void nearByItStaysInTheOverworld() {
        Choice c = choose(14_999, kit(64), null, 15_000);
        assertFalse(c.nether());
        assertEquals("Through the overworld, about 8 min. It takes the nether from 15,000 blocks on.", c.why());
    }

    @Test void farAwayItTakesTheNether() {
        assertTrue(choose(15_000, kit(64), null, 15_000).nether());
        assertEquals(new Choice(true, "Through the nether, usually about 8 min instead of 31 min."), choose(55_000, kit(64), null, 15_000));
    }

    @Test void saysWhatIsMissing() {
        // The real refusal says the same in its own words.
        Choice c = choose(55_000, kit(24), "Something is missing: 6 x obsidian.", 15_000);
        assertEquals(new Choice(false, "Through the overworld, about 31 min. It is short of obsidian for the nether: it has 24 and needs 30."), c);
        var less = kit(0);
        less.removeIf(i -> i.name().equals("flint_and_steel") || i.name().equals("cobblestone"));
        c = choose(55_000, less, null, 15_000);
        assertFalse(c.nether());
        assertTrue(c.why().endsWith("short of obsidian for the nether: it has 0 and needs 30, and 2 more things are missing."), c.why());
        less.add(new Item(22, "obsidian", 64, 0, 0));
        assertTrue(choose(55_000, less, null, 15_000).why().endsWith("short of flint and steel for the nether: it has 0 and needs 1."));
    }

    @Test void saysWhyItIsRefused() {
        String off = "It has to land and build for this, and work on the ground is turned off. Turn it on with: pilot ground on";
        assertEquals(new Choice(false, "Through the overworld, about 31 min. Not the nether: " + off), choose(55_000, kit(64), off, 15_000));
    }

    @Test void theLimitCanBeChanged() {
        assertFalse(choose(55_000, kit(64), null, 60_000).nether());
        assertTrue(choose(5_000, kit(64), null, 4_000).nether());
    }

    @Test void nothingToChoose() {
        assertEquals(Choice.NONE, Choice.of(null, NetherTrip.of(0, 0, 9e5, 0, kit(64)), null, 15_000, s -> ""), "from the nether, in the End or offline");
    }
}
