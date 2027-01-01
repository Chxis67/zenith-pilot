package dev.chxis.zenithpilot.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WayTest {
    private static Item elytra(int left, int unbreaking) {
        return new Item(9, "elytra", 1, left, 432, new Item.Look(null, true, 0, List.of(new Item.Enchantment("unbreaking", unbreaking)), null, -1, null, 0, List.of()));
    }
    private static final Item PLATE = new Item(6, "netherite_chestplate", 1, 500, 592);
    private static Item rockets(int count) { return new Item(12, "firework_rocket", count, 0, 0); }
    private static PilotState at(String dimension, double y, boolean gliding) {
        return new PilotState("Some_One", true, false, 0, false, gliding, false, dimension, 1000, y, 0, 0, 30, 20, 20, 2, 400, 64, 1, "", "");
    }
    private static final PilotState UP = at("minecraft:overworld", 500, true);

    @Test void glidingTakesLittle() {
        Way w = Way.from(UP, List.of(elytra(432, 3), elytra(118, 3), PLATE, rockets(20)), 109_000, 0, 30, true);
        assertEquals(108_000, w.blocks(), 1e-6);
        assertEquals(3600, w.seconds(), 1e-6);
        assertEquals(Way.SAVED, w.wear(), 1e-6, "an hour");
        assertEquals(414 + 100, w.durability(), 1e-6, "an elytra is changed before it breaks");
        assertEquals(0, w.climb());
        assertTrue(w.enough());
        assertNull(w.missing());
    }

    @Test void withoutAChestplateTheElytraWearsOut() {
        Way w = Way.from(UP, List.of(elytra(432, 3), rockets(20)), 109_000, 0, 30, true);
        assertEquals(Way.WORN, w.wear(), 1e-6);
        assertFalse(w.enough());
        assertEquals("666 more elytra durability", w.missing());
    }

    /** 18 durability a minute, as measured, however many chestplates it has. */
    @Test void withTheSavingOffTheElytraWearsOut() {
        var items = List.of(elytra(432, 3), elytra(118, 3), PLATE, rockets(20));
        Way w = Way.from(UP, items, 1000 + 30 * 600, 0, 30, false);
        assertFalse(w.plate());
        assertEquals(180, w.wear(), 1e-6, "ten minutes");
        assertEquals("566 more elytra durability", Way.from(UP, items, 109_000, 0, 30, false).missing());
        assertEquals(514 / 18.0 * 60, Way.lasts(items, 0, false), 1e-6);
        assertEquals(514 / Way.SAVED * 3600, Way.lasts(items, 0, true), 1e-6);
    }

    @Test void unbreakingCounts() { assertEquals(414 / 4.0, Way.from(UP, List.of(elytra(432, 0), PLATE), 0, 0, 30, true).durability(), 1e-6); }

    @Test void fromTheGroundItNeedsRockets() {
        var items = new ArrayList<>(List.of(elytra(432, 3), PLATE, rockets(20)));
        Way w = Way.from(at("overworld", 64, false), items, 5000, 0, 30, true);
        assertEquals(14, w.climb());
        assertEquals("10 more rockets", w.missing());
        items.add(new Item(13, "red_shulker_box", 1, 0, 0, new Item.Look(null, false, 0, List.of(), null, -1, null, 0, List.of(rockets(64)))));
        assertEquals(64, Way.from(at("overworld", 64, false), items, 5000, 0, 30, true).needs().getFirst().boxed());
        assertEquals(0, Way.from(at("overworld", 210, true), items, 5000, 0, 30, true).climb(), "in the air it was told to fly that low");
    }

    @Test void onlyWhenItIsKnown() {
        assertNull(Way.from(at("the_nether", 90, true), List.of(), 0, 0, 30, true));
        assertNull(Way.of(UP, List.of(), Double.NaN, 30, true), "something without an end");
        Way w = Way.from(UP, List.of(), 0, 0, 30, true);
        assertTrue(w.enough() && w.needs().isEmpty(), "the inventory isn't here yet");
    }

    /** Close to the four trips on 2b2t, and never more than what it counts with. */
    @Test void usualTripsThroughTheNether() {
        double[][] real = {{13_100, 3.5 * 60, 33}, {22_500, 3.5 * 60, 32}, {55_000, 7 * 60, 90}, {105_000, 822, 180}};
        for (double[] r : real) {
            NetherTrip t = NetherTrip.of(0, 0, r[0], 0, List.of());
            assertEquals(r[1], t.usualSeconds(), 45);
            assertEquals(r[2], t.usualRockets(), 12);
        }
        for (double far : new double[]{1000, 30_000, 300_000, 3_000_000}) {
            NetherTrip t = NetherTrip.of(0, 0, far, 0, List.of());
            assertTrue(t.usualSeconds() < t.seconds() && t.usualRockets() < NetherTrip.rockets(far));
        }
        assertEquals(390, NetherTrip.rockets(80_000), "what it needs stays as it was");
    }
}
