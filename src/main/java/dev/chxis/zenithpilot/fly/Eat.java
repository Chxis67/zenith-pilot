package dev.chxis.zenithpilot.fly;

import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.ground.Care;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;

import java.util.function.Predicate;

import static com.zenith.Globals.BOT;

/** Eats or drinks one thing on the ground. Always with the main hand, because the other one is for the totem. */
final class Eat {
    private static final int LONGEST = 80, START_WAIT = 15, REST = 10;
    /** An apple that is eaten less than this much is worth stopping for a better one. */
    private static final int HARDLY_BEGUN = 16;
    /** Numbers the game gives fire resistance, normal and long. */
    private static final int FIRE = 11, LONG_FIRE = 12;

    private Care.Do what = Care.Do.NOTHING;
    private int ticks, rest, before, failed;
    private boolean begun;

    boolean eating() { return what != Care.Do.NOTHING; }
    /** An apple is worth finishing, whatever comes. */
    boolean heals() { return what == Care.Do.APPLE || what == Care.Do.ENCHANTED; }
    /** Meals in a row that didn't work. */
    int failed() { return failed; }

    /** The short time after a meal in which it can't start the next. */
    boolean rests() { return rest > 0; }

    void reset() {
        what = Care.Do.NOTHING;
        rest = failed = 0;
    }

    static Care.Carried carried() {
        return new Care.Carried(Bag.count(Eat::plain), Bag.count(Eat::apple), Bag.count(Eat::enchanted), Bag.count(Eat::firePotion));
    }

    /** Whether starting on it takes no click in the inventory. */
    static boolean atHand(Care.Do what) { return Bag.atHand(kind(what)); }

    static void fetch(Care.Do what) { Bag.fetchHand(kind(what)); }

    /** @return whether to hold right-click this tick */
    boolean tick(Care.Do wanted) {
        if (rest > 0) rest--;
        if (!eating()) {
            if (wanted == Care.Do.NOTHING || wanted == Care.Do.OUT || rest > 0) return false;
            int slot = Bag.fetchHand(kind(wanted));
            if (slot < 0) return false;
            Bag.select(slot);
            what = wanted;
            before = Bag.count(kind(what));
            ticks = 0;
            begun = false;
            return false; // the hand first, then the click
        }
        ticks++;
        if (makesWay(what, ticks, wanted)) {
            what = Care.Do.NOTHING;
            return false; // the key has to be let go in between
        }
        begun |= BOT.isUsingItem();
        boolean gone = Bag.count(kind(what)) < before;
        if (gone || begun && !BOT.isUsingItem() || !begun && ticks > START_WAIT || ticks > LONGEST) {
            failed = gone ? 0 : failed + 1;
            what = Care.Do.NOTHING;
            rest = REST;
            return false;
        }
        return true;
    }

    /** For what saves it, everything else is dropped at once. */
    static boolean makesWay(Care.Do what, int ticks, Care.Do wanted) {
        return (wanted == Care.Do.ENCHANTED || wanted == Care.Do.FIRE_POTION) && (what == Care.Do.FOOD || what == Care.Do.APPLE && ticks < HARDLY_BEGUN);
    }

    private static Predicate<ItemStack> kind(Care.Do what) {
        return switch (what) {
            case APPLE -> Eat::apple;
            case ENCHANTED -> Eat::enchanted;
            case FIRE_POTION -> Eat::firePotion;
            default -> Eat::plain;
        };
    }

    private static boolean plain(ItemStack s) {
        var f = Bag.food(s);
        return f != null && f.isSafeFood() && !f.canAlwaysEat();
    }
    private static boolean apple(ItemStack s) { return s != null && s.getId() == ItemRegistry.GOLDEN_APPLE.id(); }
    private static boolean enchanted(ItemStack s) { return s != null && s.getId() == ItemRegistry.ENCHANTED_GOLDEN_APPLE.id(); }
    private static boolean firePotion(ItemStack s) {
        if (s == null || s.getId() != ItemRegistry.POTION.id()) return false;
        var p = Bag.component(s, DataComponentTypes.POTION_CONTENTS);
        return p != null && (p.getPotionId() == FIRE || p.getPotionId() == LONG_FIRE);
    }
}
